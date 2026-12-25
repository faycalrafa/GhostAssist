package com.ghostassist.app.icm.runtime

import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.InferencePriority
import com.ghostassist.app.domain.SliceSpec
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.domain.SubagentVerdict
import com.ghostassist.app.icm.IcmMarkdownCodec
import com.ghostassist.app.icm.IcmWorkspaceStore
import com.ghostassist.app.icm.logIcmError
import com.ghostassist.app.icm.logIcmWarn
import com.ghostassist.app.llm.LlmSessionFactory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID

/**
 * Result of executing exactly one isolated subagent task (a single stage or a single slice).
 */
data class SubagentExecutionResult(
    val passed: Boolean,
    val awaitingHumanCheck: Boolean = false,
    val budgetExceeded: Boolean = false,
    val verdict: SubagentVerdict,
    val auditRecord: SubagentAuditRecord,
    val outputText: String = "",
    val outputFile: File? = null,
    val checkFile: File? = null
)

/**
 * System-enforced single-task subagent execution boundary.
 *
 * Guarantees per invocation:
 * 1. Pre-flight context assembly & token cap check (0 LLM calls on budget overflow).
 * 2. Exclusive file-backed lease via [SubagentLeaseStore].
 * 3. Fresh zero-history session via [LlmSessionFactory] with [InferencePriority.BACKGROUND_SUBAGENT]
 *    (which serializes forward passes through `GpuInferenceGate` without double-locking).
 * 4. Output + `check.md` persistence and immutable `SubagentAuditRecord` append to `audit.json`.
 * 5. Unconditional `session.dispose()` and lease release in `finally`.
 */
class SubagentIsolationRuntime(
    private val workspaceStore: IcmWorkspaceStore,
    private val sessionFactory: LlmSessionFactory,
    private val leaseStore: SubagentLeaseStore,
    private val checkEvaluator: StageCheckEvaluator = StageCheckEvaluator(workspaceStore, sessionFactory),
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val auditMutex = Mutex()

    suspend fun executeSingleTask(
        factory: IcmFactory,
        run: IcmRun,
        stage: IcmStage,
        slice: SliceSpec?,
        declaredInputs: Map<String, String>,
        ruleContents: Map<String, String>
    ): SubagentExecutionResult {
        val startMs = clock()
        val sliceLabel = slice?.let { "Slice ${it.index} — ${it.title}" } ?: stage.folderName
        val sliceId = slice?.index?.toString() ?: "single"

        val assembly = ContextAssembler.assemble(
            factory = factory,
            stage = stage,
            slice = slice,
            declaredInputs = declaredInputs,
            ruleContents = ruleContents
        )
        if (assembly is AssemblyResult.BudgetExceeded) {
            val reason = "token budget exceeded (${assembly.actualTokens} > ${assembly.capTokens})"
            val verdict = SubagentVerdict(passed = false, reason = reason, sliceLabel = sliceLabel, verifySummary = "pre-flight rejected (0 LLM calls)")
            val checkFile = checkEvaluator.recordCheckResult(factory.safeSlug, stage, false, reason, listOf("stage: ${stage.folderName}", "actualTokens: ${assembly.actualTokens}", "capTokens: ${assembly.capTokens}"))
            val audit = SubagentAuditRecord(
                runId = run.runId,
                stageId = stage.id,
                sliceIndex = slice?.index,
                sessionId = PREFLIGHT_REJECTED_SESSION_ID,
                loadedInputs = assembly.loadedInputs,
                estimatedTokens = assembly.actualTokens,
                maxContextTokens = assembly.capTokens,
                durationMs = (clock() - startMs).coerceAtLeast(0L),
                passed = false,
                verdictSummary = "fail: $reason",
                recordedAtMs = clock()
            )
            appendAuditRecord(factory.safeSlug, audit)
            return SubagentExecutionResult(
                passed = false,
                budgetExceeded = true,
                verdict = verdict,
                auditRecord = audit,
                checkFile = checkFile
            )
        }

        val request = (assembly as AssemblyResult.Ready).request
        val subagentId = "subagent-${stage.id}-$sliceId-${UUID.randomUUID().toString().substring(0, 8)}"
        val leaseResult = leaseStore.acquire(
            runId = run.runId,
            stageId = stage.id,
            sliceId = sliceId,
            subagentId = subagentId
        )
        if (leaseResult.isFailure) {
            val reason = leaseResult.exceptionOrNull()?.message ?: "could not acquire subagent lease"
            val verdict = SubagentVerdict(passed = false, reason = reason, sliceLabel = sliceLabel, verifySummary = "lease denied")
            val checkFile = checkEvaluator.recordCheckResult(factory.safeSlug, stage, false, reason)
            val audit = buildAuditRecord(run, stage, slice, LEASE_DENIED_SESSION_ID, request, startMs, false, "fail: $reason")
            appendAuditRecord(factory.safeSlug, audit)
            return SubagentExecutionResult(
                passed = false,
                verdict = verdict,
                auditRecord = audit,
                checkFile = checkFile
            )
        }

        try {
            val session = sessionFactory.createFreshSession(
                purpose = "icm-${stage.id}",
                ownerId = "${run.runId}:$sliceId",
                priority = InferencePriority.BACKGROUND_SUBAGENT,
                forceNoThinking = request.forceNoThinking
            )
            try {
                // LlmSession.generate acquires GpuInferenceGate.withLock(priority = BACKGROUND_SUBAGENT).
                val outputText = session.generate(
                    prompt = request.prompt,
                    systemInstruction = request.systemInstruction
                )
                val outputFile = writeStageOutput(factory.safeSlug, stage, slice, outputText)
                val evaluation = evaluateOutput(factory, run, stage, slice, sliceLabel, outputText)
                val summary = if (evaluation.verdict.passed) {
                    "pass"
                } else {
                    "fail: ${evaluation.verdict.reason ?: "failed"}"
                }
                val audit = buildAuditRecord(
                    run = run,
                    stage = stage,
                    slice = slice,
                    sessionId = session.sessionId,
                    request = request,
                    startMs = startMs,
                    passed = evaluation.verdict.passed,
                    verdictSummary = summary
                )
                appendAuditRecord(factory.safeSlug, audit)
                return SubagentExecutionResult(
                    passed = evaluation.verdict.passed,
                    awaitingHumanCheck = evaluation.awaitingHuman,
                    verdict = evaluation.verdict,
                    auditRecord = audit,
                    outputText = outputText,
                    outputFile = outputFile,
                    checkFile = evaluation.checkFile
                )
            } catch (t: Throwable) {
                val reason = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                logIcmError(TAG, "Subagent execution failed for stage=${stage.id} slice=$sliceId: $reason", t)
                val checkFile = checkEvaluator.recordCheckResult(factory.safeSlug, stage, false, reason, listOf("sessionId: ${session.sessionId}"))
                val verdict = SubagentVerdict(passed = false, reason = reason, sliceLabel = sliceLabel, verifySummary = "exception")
                val audit = buildAuditRecord(run, stage, slice, session.sessionId, request, startMs, false, "fail: $reason")
                appendAuditRecord(factory.safeSlug, audit)
                return SubagentExecutionResult(passed = false, verdict = verdict, auditRecord = audit, checkFile = checkFile)
            } finally {
                try {
                    session.dispose()
                } catch (disposeError: Throwable) {
                    logIcmWarn(TAG, "Error disposing session ${session.sessionId}: ${disposeError.message}", disposeError)
                }
            }
        } finally {
            try {
                leaseStore.release(subagentId)
            } catch (releaseError: Throwable) {
                logIcmWarn(TAG, "Error releasing lease $subagentId: ${releaseError.message}", releaseError)
            }
        }
    }

    suspend fun readAuditRecords(factorySlug: String): List<SubagentAuditRecord> = auditMutex.withLock {
        val file = auditFile(factorySlug)
        if (!file.exists()) return@withLock emptyList()
        val store = AtomicJsonStore(file)
        store.readOrDefault(ListSerializer(SubagentAuditRecord.serializer())) { emptyList() }
    }

    fun auditFile(factorySlug: String): File = File(workspaceStore.specsDir(factorySlug), AUDIT_JSON_NAME)

    private data class EvaluatedOutcome(
        val verdict: SubagentVerdict,
        val awaitingHuman: Boolean,
        val checkFile: File?
    )

    private suspend fun evaluateOutput(
        factory: IcmFactory,
        run: IcmRun,
        stage: IcmStage,
        slice: SliceSpec?,
        sliceLabel: String,
        outputText: String
    ): EvaluatedOutcome {
        if (stage.executionMode == StageExecutionMode.SLICE_FANOUT || slice != null) {
            val parsed = IcmMarkdownCodec.parseSubagentVerdict(outputText)
            val normalizedVerdict = parsed.copy(sliceLabel = parsed.sliceLabel.ifBlank { sliceLabel })
            if (!normalizedVerdict.passed) {
                val checkFile = checkEvaluator.recordCheckResult(
                    factorySlug = factory.safeSlug,
                    stage = stage,
                    passed = false,
                    reason = normalizedVerdict.reason,
                    details = listOf("slice: $sliceLabel", "verify: ${normalizedVerdict.verifySummary}")
                )
                return EvaluatedOutcome(normalizedVerdict, awaitingHuman = false, checkFile = checkFile)
            }
            val checkOutcome = checkEvaluator.evaluate(factory, run, stage, outputText)
            val passed = checkOutcome.passed || checkOutcome.awaitingHuman
            val verdict = if (passed) {
                normalizedVerdict
            } else {
                normalizedVerdict.copy(passed = false, reason = checkOutcome.reason)
            }
            return EvaluatedOutcome(verdict, awaitingHuman = checkOutcome.awaitingHuman, checkFile = checkOutcome.checkFile)
        }

        val checkOutcome = checkEvaluator.evaluate(factory, run, stage, outputText)
        val passed = checkOutcome.passed || (stage.checkMode == CheckMode.HUMAN_CHECK && checkOutcome.awaitingHuman)
        val verdict = SubagentVerdict(
            passed = passed,
            reason = if (passed) null else checkOutcome.reason,
            sliceLabel = sliceLabel,
            filesChanged = listOf("specs/${stage.folderName}/output/${stage.outputFileName}"),
            verifySummary = if (checkOutcome.awaitingHuman) "awaiting human check" else if (checkOutcome.passed) "check pass" else checkOutcome.reason.orEmpty()
        )
        return EvaluatedOutcome(verdict, awaitingHuman = checkOutcome.awaitingHuman, checkFile = checkOutcome.checkFile)
    }

    private suspend fun writeStageOutput(
        factorySlug: String,
        stage: IcmStage,
        slice: SliceSpec?,
        outputText: String
    ): File {
        val outDir = workspaceStore.stageOutputDir(factorySlug, stage)
        workspaceStore.ensureDir(outDir)
        val file = File(outDir, stage.outputFileName.ifBlank { "output.md" })
        val content = if (slice != null) {
            val existing = if (file.exists()) AtomicJsonStore(file).readTextOrNull().orEmpty().trimEnd() else ""
            val section = "## Slice ${slice.index} — ${slice.title}\n\n${outputText.trim()}\n"
            if (existing.isEmpty()) section else "$existing\n\n$section"
        } else {
            outputText
        }
        val ok = workspaceStore.writeAbsoluteAtomic(file, content)
        if (!ok) {
            logIcmWarn(TAG, "Failed writing stage output at ${file.absolutePath}")
        }
        return file
    }

    private suspend fun appendAuditRecord(factorySlug: String, record: SubagentAuditRecord) =
        auditMutex.withLock {
            val file = auditFile(factorySlug)
            val store = AtomicJsonStore(file)
            val existing = store.readOrDefault(ListSerializer(SubagentAuditRecord.serializer())) { emptyList() }
            val updated = existing + record
            if (!store.write(ListSerializer(SubagentAuditRecord.serializer()), updated)) {
                logIcmError(TAG, "Failed appending audit record for run=${record.runId} session=${record.sessionId}")
            }
        }

    private fun buildAuditRecord(
        run: IcmRun,
        stage: IcmStage,
        slice: SliceSpec?,
        sessionId: String,
        request: IsolatedSubagentRequest,
        startMs: Long,
        passed: Boolean,
        verdictSummary: String
    ): SubagentAuditRecord = SubagentAuditRecord(
        runId = run.runId,
        stageId = stage.id,
        sliceIndex = slice?.index,
        sessionId = sessionId,
        loadedInputs = request.loadedInputs,
        estimatedTokens = request.estimatedTokens,
        maxContextTokens = request.maxContextTokens,
        durationMs = (clock() - startMs).coerceAtLeast(0L),
        passed = passed,
        verdictSummary = verdictSummary,
        recordedAtMs = clock()
    )

    companion object {
        private const val TAG = "SubagentIsolationRuntime"
        const val AUDIT_JSON_NAME = "audit.json"
        const val PREFLIGHT_REJECTED_SESSION_ID = "preflight-rejected"
        const val LEASE_DENIED_SESSION_ID = "lease-denied"
    }
}
