package com.ghostassist.app.icm.runtime

import com.ghostassist.app.domain.ArchivedRunEntry
import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.icm.IcmMarkdownCodec
import com.ghostassist.app.icm.IcmWorkspaceStore
import com.ghostassist.app.icm.RunArchiver
import com.ghostassist.app.icm.logIcmError
import com.ghostassist.app.icm.logIcmInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight snapshot emitted by [ThinOrchestrator] for Run Inspector and Ghost Companion.
 * Holds NO raw multi-slice chat transcripts.
 */
data class OrchestratorState(
    val activeRun: IcmRun? = null,
    val totalStages: Int = 0,
    val currentStageTitle: String = "",
    val auditRecords: List<SubagentAuditRecord> = emptyList(),
    val lastArchivedEntry: ArchivedRunEntry? = null,
    val lastError: String? = null
)

/**
 * Thin ICM pipeline orchestrator.
 *
 * Reads ONLY [IcmRun] state, `master-plan.md` slice checkboxes, and returned `SubagentVerdict`s.
 * Executes `SLICE_FANOUT` sequentially (one fresh subagent per unchecked slice), halts
 * immediately on `fail` without auto-retry, supports `HUMAN_APPROVAL` gates and `AUTO_PROCEED`,
 * and archives completed runs on final stage `pass`.
 */
class ThinOrchestrator(
    private val workspaceStore: IcmWorkspaceStore,
    private val runArchiver: RunArchiver,
    private val runtime: SubagentIsolationRuntime,
    private val leaseStore: SubagentLeaseStore? = null,
    private val checkEvaluator: StageCheckEvaluator? = null
) {
    private val _state = MutableStateFlow(OrchestratorState())
    val state: StateFlow<OrchestratorState> = _state.asStateFlow()

    suspend fun startAndRun(
        factory: IcmFactory,
        requestText: String,
        gatePolicy: GatePolicy = GatePolicy.HUMAN_APPROVAL,
        runSlug: String? = null,
        runId: String? = null
    ): Result<IcmRun> {
        leaseStore?.sweepExpiredLeases()
        val sortedStages = factory.stages.sortedBy { it.order }
        if (sortedStages.isEmpty()) {
            return Result.failure(IllegalStateException("Factory '${factory.safeSlug}' has no stages"))
        }

        val started = runArchiver.startRun(
            factory = factory,
            requestText = requestText,
            gatePolicy = gatePolicy,
            runSlug = runSlug,
            runId = runId
        )
        val initialRun = started.getOrElse { return Result.failure(it) }

        val requestWritten = workspaceStore.writeFile(factory.safeSlug, REQUEST_FILE_NAME, requestText)
        if (!requestWritten) {
            logIcmError(TAG, "Failed writing request.md for run '${initialRun.runId}'")
        }

        publishState(factory, initialRun, sortedStages)
        return advanceRun(factory, initialRun, sortedStages)
    }

    suspend fun resumeRun(factory: IcmFactory): Result<IcmRun> {
        leaseStore?.sweepExpiredLeases()
        val active = runArchiver.getActiveRun(factory.safeSlug)
            ?: return Result.failure(NoSuchElementException("No active run for factory '${factory.safeSlug}'"))
        if (active.status == RunStatus.AWAITING_GATE) {
            return Result.failure(IllegalStateException("Run '${active.runSlug}' is awaiting gate approval"))
        }
        val sortedStages = factory.stages.sortedBy { it.order }
        return advanceRun(factory, active, sortedStages)
    }

    suspend fun approveGate(factory: IcmFactory): Result<IcmRun> {
        val active = runArchiver.getActiveRun(factory.safeSlug)
            ?: return Result.failure(NoSuchElementException("No active run for factory '${factory.safeSlug}'"))
        if (active.status != RunStatus.AWAITING_GATE) {
            return Result.failure(
                IllegalStateException("Cannot approve gate while run status is ${active.status}")
            )
        }

        val sortedStages = factory.stages.sortedBy { it.order }
        val stage = sortedStages.getOrNull(active.currentStageIndex)
            ?: return Result.failure(IllegalStateException("Invalid stage index ${active.currentStageIndex}"))

        recordGateCheck(factory.safeSlug, stage, passed = true, reason = null)
        logIcmInfo(TAG, "Gate approved for run=${active.runId} stage=${stage.folderName}")

        val nextIndex = active.currentStageIndex + 1
        if (nextIndex >= sortedStages.size) {
            return finalizeAndArchive(factory, active, sortedStages)
        }

        val resumed = active.copy(
            status = RunStatus.RUNNING,
            currentStageIndex = nextIndex,
            currentSliceIndex = null,
            totalSlices = 0,
            statusMessage = "Gate approved; starting ${sortedStages[nextIndex].folderName}"
        )
        runArchiver.updateRun(resumed)
        publishState(factory, resumed, sortedStages)
        return advanceRun(factory, resumed, sortedStages)
    }

    suspend fun rejectGate(factory: IcmFactory, reason: String): Result<IcmRun> {
        val active = runArchiver.getActiveRun(factory.safeSlug)
            ?: return Result.failure(NoSuchElementException("No active run for factory '${factory.safeSlug}'"))
        if (active.status != RunStatus.AWAITING_GATE && active.status != RunStatus.RUNNING) {
            return Result.failure(
                IllegalStateException("Cannot reject gate while run status is ${active.status}")
            )
        }

        val cleanReason = reason.trim().ifBlank { "rejected by user" }
        val sortedStages = factory.stages.sortedBy { it.order }
        sortedStages.getOrNull(active.currentStageIndex)?.let { stage ->
            recordGateCheck(factory.safeSlug, stage, passed = false, reason = cleanReason)
        }

        val failed = active.copy(
            status = RunStatus.FAILED,
            statusMessage = "Gate rejected: $cleanReason"
        )
        runArchiver.updateRun(failed)
        publishState(factory, failed, sortedStages, lastError = failed.statusMessage)
        return Result.success(failed)
    }

    suspend fun cancelRun(factory: IcmFactory, reason: String = "Cancelled by user"): Result<IcmRun> {
        val active = runArchiver.getActiveRun(factory.safeSlug)
            ?: return Result.failure(NoSuchElementException("No active run for factory '${factory.safeSlug}'"))
        val sortedStages = factory.stages.sortedBy { it.order }
        val cancelled = active.copy(status = RunStatus.CANCELLED, statusMessage = reason)
        runArchiver.updateRun(cancelled)
        publishState(factory, cancelled, sortedStages)
        return Result.success(cancelled)
    }

    private suspend fun advanceRun(
        factory: IcmFactory,
        initialRun: IcmRun,
        sortedStages: List<IcmStage>
    ): Result<IcmRun> {
        var run = initialRun
        var stageIndex = run.currentStageIndex.coerceAtLeast(0)

        while (stageIndex < sortedStages.size) {
            val stage = sortedStages[stageIndex]
            run = run.copy(
                status = RunStatus.RUNNING,
                currentStageIndex = stageIndex,
                currentSliceIndex = null,
                statusMessage = "Running ${stage.folderName} — ${stage.title}"
            )
            runArchiver.updateRun(run)
            publishState(factory, run, sortedStages)

            val stageOutcome = if (stage.executionMode == StageExecutionMode.SLICE_FANOUT) {
                executeSliceFanout(factory, run, stage, sortedStages)
            } else {
                executeSinglePass(factory, run, stage, sortedStages)
            }

            run = stageOutcome.run
            if (!stageOutcome.passed) {
                runArchiver.updateRun(run)
                publishState(factory, run, sortedStages, lastError = run.statusMessage)
                return Result.success(run)
            }

            val needsGate = stageOutcome.awaitingHumanCheck ||
                (run.gatePolicy == GatePolicy.HUMAN_APPROVAL && stage.gatePolicy == GatePolicy.HUMAN_APPROVAL)

            if (needsGate) {
                run = run.copy(
                    status = RunStatus.AWAITING_GATE,
                    currentStageIndex = stageIndex,
                    currentSliceIndex = null,
                    statusMessage = "Awaiting approval after ${stage.folderName}"
                )
                runArchiver.updateRun(run)
                publishState(factory, run, sortedStages)
                return Result.success(run)
            }

            stageIndex++
        }

        return finalizeAndArchive(factory, run, sortedStages)
    }

    private data class StageAdvanceOutcome(
        val run: IcmRun,
        val passed: Boolean,
        val awaitingHumanCheck: Boolean = false
    )

    private suspend fun executeSinglePass(
        factory: IcmFactory,
        run: IcmRun,
        stage: IcmStage,
        @Suppress("UNUSED_PARAMETER") sortedStages: List<IcmStage>
    ): StageAdvanceOutcome {
        val (declaredInputs, ruleContents) = loadStageInputs(factory.safeSlug, stage, planPath = null, sliceIndex = null)
        val result = runtime.executeSingleTask(
            factory = factory,
            run = run,
            stage = stage,
            slice = null,
            declaredInputs = declaredInputs,
            ruleContents = ruleContents
        )
        if (!result.passed) {
            val reason = result.verdict.reason?.ifBlank { "stage failed" } ?: "stage failed"
            return StageAdvanceOutcome(
                run = run.copy(status = RunStatus.FAILED, statusMessage = "${stage.folderName} failed: $reason"),
                passed = false
            )
        }
        return StageAdvanceOutcome(
            run = run.copy(statusMessage = "${stage.folderName} passed"),
            passed = true,
            awaitingHumanCheck = result.awaitingHumanCheck
        )
    }

    private suspend fun executeSliceFanout(
        factory: IcmFactory,
        initialRun: IcmRun,
        stage: IcmStage,
        sortedStages: List<IcmStage>
    ): StageAdvanceOutcome {
        var run = initialRun
        val planPath = findPlanInputPath(factory.safeSlug, stage)
            ?: return StageAdvanceOutcome(
                run = run.copy(
                    status = RunStatus.FAILED,
                    statusMessage = "No master-plan checklist found for ${stage.folderName}"
                ),
                passed = false
            )

        val initialPlanMarkdown = workspaceStore.readFileOrNull(factory.safeSlug, planPath).orEmpty()
        val slices = IcmMarkdownCodec.parseSliceSpecs(initialPlanMarkdown)
        if (slices.isEmpty()) {
            return StageAdvanceOutcome(
                run = run.copy(
                    status = RunStatus.FAILED,
                    statusMessage = "Plan '$planPath' contains zero slices for ${stage.folderName}"
                ),
                passed = false
            )
        }

        val totalSlices = slices.size
        var awaitingHuman = false

        for (slice in slices) {
            if (slice.completed) continue

            run = run.copy(
                status = RunStatus.RUNNING,
                currentSliceIndex = slice.index,
                totalSlices = totalSlices,
                statusMessage = "Running slice ${slice.index}/$totalSlices — ${slice.title}"
            )
            runArchiver.updateRun(run)
            publishState(factory, run, sortedStages)

            val (declaredInputs, ruleContents) = loadStageInputs(
                factorySlug = factory.safeSlug,
                stage = stage,
                planPath = planPath,
                sliceIndex = slice.index
            )
            val result = runtime.executeSingleTask(
                factory = factory,
                run = run,
                stage = stage,
                slice = slice,
                declaredInputs = declaredInputs,
                ruleContents = ruleContents
            )

            // Stop immediately on failure without auto-retry.
            if (!result.passed) {
                val reason = result.verdict.reason?.ifBlank { "slice failed" } ?: "slice failed"
                return StageAdvanceOutcome(
                    run = run.copy(
                        status = RunStatus.FAILED,
                        currentSliceIndex = slice.index,
                        totalSlices = totalSlices,
                        statusMessage = "Slice ${slice.index} failed: $reason"
                    ),
                    passed = false
                )
            }

            if (result.awaitingHumanCheck) {
                awaitingHuman = true
            }

            // Tick ONLY the completed checkbox on disk.
            val currentPlan = workspaceStore.readFileOrNull(factory.safeSlug, planPath).orEmpty()
            val updatedPlan = IcmMarkdownCodec.tickSlice(currentPlan, slice.index)
            workspaceStore.writeFile(factory.safeSlug, planPath, updatedPlan)
        }

        return StageAdvanceOutcome(
            run = run.copy(
                currentSliceIndex = null,
                totalSlices = totalSlices,
                statusMessage = "${stage.folderName} completed ($totalSlices slices)"
            ),
            passed = true,
            awaitingHumanCheck = awaitingHuman
        )
    }

    private suspend fun finalizeAndArchive(
        factory: IcmFactory,
        run: IcmRun,
        sortedStages: List<IcmStage>
    ): Result<IcmRun> {
        val preArchiveAudits = runtime.readAuditRecords(factory.safeSlug)
        val passedRun = run.copy(
            status = RunStatus.PASSED,
            currentSliceIndex = null,
            statusMessage = "All ${sortedStages.size} stages passed"
        )
        runArchiver.updateRun(passedRun)
        val archiveResult = runArchiver.archiveCompletedRun(
            factory = factory,
            run = passedRun,
            summary = passedRun.statusMessage
        )
        val entry = archiveResult.getOrElse { error ->
            publishState(factory, passedRun, sortedStages, lastError = error.message, auditRecordsOverride = preArchiveAudits)
            return Result.failure(error)
        }
        val archivedRun = passedRun.copy(
            status = RunStatus.ARCHIVED,
            archivedPath = entry.relativeArchiveDir
        )
        publishState(factory, archivedRun, sortedStages, archivedEntry = entry, auditRecordsOverride = preArchiveAudits)
        return Result.success(archivedRun)
    }

    private suspend fun loadStageInputs(
        factorySlug: String,
        stage: IcmStage,
        planPath: String?,
        sliceIndex: Int?
    ): Pair<Map<String, String>, Map<String, String>> {
        val inputs = linkedMapOf<String, String>()
        val rules = linkedMapOf<String, String>()

        for (relPath in stage.declaredInputs) {
            val content = workspaceStore.readFileOrNull(factorySlug, relPath) ?: continue
            val normalized = relPath.replace('\\', '/').trimStart('/')
            when {
                normalized.startsWith("${IcmWorkspaceStore.RULES_DIR_NAME}/") -> {
                    rules[normalized] = content
                }
                planPath != null && sliceIndex != null && normalized == planPath.replace('\\', '/').trimStart('/') -> {
                    inputs[normalized] = extractPlanHeaderOnly(content, sliceIndex)
                }
                else -> {
                    inputs[normalized] = content
                }
            }
        }
        return inputs to rules
    }

    private suspend fun findPlanInputPath(factorySlug: String, stage: IcmStage): String? {
        val candidates = stage.declaredInputs
        candidates.firstOrNull { it.endsWith("master-plan.md", ignoreCase = true) }?.let { path ->
            if (workspaceStore.readFileOrNull(factorySlug, path) != null) return path
        }
        for (path in candidates) {
            val text = workspaceStore.readFileOrNull(factorySlug, path) ?: continue
            if (IcmMarkdownCodec.parseSliceSpecs(text).isNotEmpty()) return path
        }
        return null
    }

    /**
     * Strips all sibling `## Slice` sections and sibling checklist lines so a fanout
     * worker sees only the plan header and its own assigned checkbox line.
     */
    private fun extractPlanHeaderOnly(planMarkdown: String, sliceIndex: Int): String {
        val out = mutableListOf<String>()
        for (line in planMarkdown.replace("\r\n", "\n").lines()) {
            if (line.trimStart().startsWith("## Slice ")) break
            val isChecklistLine = Regex("""^\s*-\s*\[[ xX]]\s*Slice\s+(\d+)\b""").find(line)
            if (isChecklistLine != null) {
                val idx = isChecklistLine.groupValues[1].toIntOrNull()
                if (idx == sliceIndex) out.add(line)
            } else {
                out.add(line)
            }
        }
        return out.joinToString("\n").trim()
    }

    private suspend fun recordGateCheck(
        factorySlug: String,
        stage: IcmStage,
        passed: Boolean,
        reason: String?
    ) {
        if (checkEvaluator != null) {
            checkEvaluator.recordCheckResult(factorySlug, stage, passed, reason, listOf("mode: ${CheckMode.HUMAN_CHECK}"))
            return
        }
        val outDir = workspaceStore.stageOutputDir(factorySlug, stage)
        workspaceStore.ensureDir(outDir)
        val content = IcmMarkdownCodec.formatCheckMarkdown(passed = passed, reason = reason, details = listOf("gate decision"))
        workspaceStore.writeAbsoluteAtomic(java.io.File(outDir, StageCheckEvaluator.CHECK_FILE_NAME), content)
    }

    private suspend fun publishState(
        factory: IcmFactory,
        run: IcmRun,
        sortedStages: List<IcmStage>,
        archivedEntry: ArchivedRunEntry? = null,
        lastError: String? = null,
        auditRecordsOverride: List<SubagentAuditRecord>? = null
    ) {
        val audits = auditRecordsOverride ?: runtime.readAuditRecords(factory.safeSlug)
        val stageTitle = sortedStages.getOrNull(run.currentStageIndex)?.title.orEmpty()
        _state.value = OrchestratorState(
            activeRun = run,
            totalStages = sortedStages.size,
            currentStageTitle = stageTitle,
            auditRecords = audits,
            lastArchivedEntry = archivedEntry ?: _state.value.lastArchivedEntry,
            lastError = lastError
        )
    }

    companion object {
        private const val TAG = "ThinOrchestrator"
        const val REQUEST_FILE_NAME = "request.md"
    }
}
