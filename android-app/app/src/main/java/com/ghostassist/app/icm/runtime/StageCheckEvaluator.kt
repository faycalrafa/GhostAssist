package com.ghostassist.app.icm.runtime

import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.InferencePriority
import com.ghostassist.app.icm.IcmMarkdownCodec
import com.ghostassist.app.icm.IcmWorkspaceStore
import com.ghostassist.app.icm.logIcmError
import com.ghostassist.app.icm.logIcmWarn
import com.ghostassist.app.llm.LlmSessionFactory
import java.io.File

/**
 * Outcome produced by [StageCheckEvaluator] and persisted to `check.md`.
 */
data class StageCheckOutcome(
    val passed: Boolean,
    val awaitingHuman: Boolean = false,
    val reason: String? = null,
    val details: List<String> = emptyList(),
    val judgeSessionId: String? = null,
    val checkFile: File? = null
)

/**
 * Evaluates a stage output against [CheckMode.HUMAN_CHECK], [CheckMode.SCHEMA_REGEX],
 * or [CheckMode.MODEL_JUDGE] and writes `check.md` with first line strictly
 * `pass` or `fail: <reason>`.
 */
class StageCheckEvaluator(
    private val workspaceStore: IcmWorkspaceStore,
    private val sessionFactory: LlmSessionFactory
) {

    suspend fun evaluate(
        factory: IcmFactory,
        run: IcmRun,
        stage: IcmStage,
        outputText: String
    ): StageCheckOutcome {
        val outcome = when (stage.checkMode) {
            CheckMode.HUMAN_CHECK -> StageCheckOutcome(
                passed = false,
                awaitingHuman = true,
                reason = "awaiting human approval",
                details = listOf(
                    "stage: ${stage.folderName}",
                    "mode: HUMAN_CHECK",
                    "run: ${run.runId}"
                )
            )
            CheckMode.SCHEMA_REGEX -> evaluateSchemaRegex(stage, outputText)
            CheckMode.MODEL_JUDGE -> evaluateModelJudge(factory, run, stage, outputText)
        }

        val checkFile = writeCheckFile(
            factorySlug = factory.safeSlug,
            stage = stage,
            passed = outcome.passed,
            reason = outcome.reason,
            details = outcome.details
        )
        return outcome.copy(checkFile = checkFile)
    }

    suspend fun recordCheckResult(
        factorySlug: String,
        stage: IcmStage,
        passed: Boolean,
        reason: String? = null,
        details: List<String> = emptyList()
    ): File = writeCheckFile(factorySlug, stage, passed, reason, details)

    private fun evaluateSchemaRegex(stage: IcmStage, outputText: String): StageCheckOutcome {
        if (outputText.isBlank()) {
            return StageCheckOutcome(
                passed = false,
                reason = "stage output is empty",
                details = listOf("stage: ${stage.folderName}", "mode: SCHEMA_REGEX")
            )
        }
        val pattern = stage.checkPattern?.trim()
        if (pattern.isNullOrEmpty()) {
            return StageCheckOutcome(
                passed = true,
                details = listOf("stage: ${stage.folderName}", "mode: SCHEMA_REGEX", "rule: non-empty")
            )
        }
        val regex = try {
            Regex(pattern, setOf(RegexOption.MULTILINE))
        } catch (t: Throwable) {
            logIcmError(TAG, "Invalid checkPattern '$pattern' on stage '${stage.id}': ${t.message}", t)
            return StageCheckOutcome(
                passed = false,
                reason = "invalid check regex pattern: ${t.message}",
                details = listOf("stage: ${stage.folderName}", "pattern: $pattern")
            )
        }
        return if (regex.containsMatchIn(outputText)) {
            StageCheckOutcome(
                passed = true,
                details = listOf("stage: ${stage.folderName}", "mode: SCHEMA_REGEX", "pattern: $pattern")
            )
        } else {
            StageCheckOutcome(
                passed = false,
                reason = "output did not match check pattern '$pattern'",
                details = listOf("stage: ${stage.folderName}", "mode: SCHEMA_REGEX", "pattern: $pattern")
            )
        }
    }

    private suspend fun evaluateModelJudge(
        factory: IcmFactory,
        run: IcmRun,
        stage: IcmStage,
        outputText: String
    ): StageCheckOutcome {
        if (outputText.isBlank()) {
            return StageCheckOutcome(
                passed = false,
                reason = "stage output is empty",
                details = listOf("stage: ${stage.folderName}", "mode: MODEL_JUDGE")
            )
        }

        val session = sessionFactory.createFreshSession(
            purpose = "stage-judge",
            ownerId = "${run.runId}:${stage.id}",
            priority = InferencePriority.BACKGROUND_SUBAGENT,
            forceNoThinking = true
        )
        return try {
            val systemInstruction = buildString {
                appendLine("You are an isolated ICM verification judge.")
                appendLine("Evaluate whether the stage output satisfies the stage instructions.")
                appendLine("Respond with first line strictly `pass` or `fail: <short reason>`.")
                append("Optionally add 1-2 short detail lines below the header.")
            }
            val prompt = buildString {
                appendLine("## Factory")
                appendLine("${factory.name} (${factory.safeSlug})")
                appendLine()
                appendLine("## Stage")
                appendLine("${stage.folderName} — ${stage.title}")
                appendLine(stage.instructions.trim())
                if (!stage.checkPattern.isNullOrBlank()) {
                    appendLine()
                    appendLine("## Required Pattern")
                    appendLine(stage.checkPattern)
                }
                appendLine()
                appendLine("## Candidate Output")
                appendLine(outputText.trim())
            }
            val rawVerdict = session.generate(
                prompt = prompt,
                systemInstruction = systemInstruction
            )
            val parsed = IcmMarkdownCodec.parseCheckMarkdown(rawVerdict)
            val details = buildList {
                add("stage: ${stage.folderName}")
                add("mode: MODEL_JUDGE")
                add("judgeSessionId: ${session.sessionId}")
                if (parsed.details.isNotBlank()) add(parsed.details)
            }
            StageCheckOutcome(
                passed = parsed.passed,
                reason = parsed.reason,
                details = details,
                judgeSessionId = session.sessionId
            )
        } catch (t: Throwable) {
            logIcmError(TAG, "Model judge failed for stage '${stage.id}': ${t.message}", t)
            StageCheckOutcome(
                passed = false,
                reason = "model judge error: ${t.message ?: t.javaClass.simpleName}",
                details = listOf("stage: ${stage.folderName}", "mode: MODEL_JUDGE", "judgeSessionId: ${session.sessionId}"),
                judgeSessionId = session.sessionId
            )
        } finally {
            try {
                session.dispose()
            } catch (disposeError: Throwable) {
                logIcmWarn(TAG, "Failed disposing judge session ${session.sessionId}: ${disposeError.message}", disposeError)
            }
        }
    }

    private suspend fun writeCheckFile(
        factorySlug: String,
        stage: IcmStage,
        passed: Boolean,
        reason: String?,
        details: List<String>
    ): File {
        val outDir = workspaceStore.stageOutputDir(factorySlug, stage)
        workspaceStore.ensureDir(outDir)
        val checkFile = File(outDir, CHECK_FILE_NAME)
        val content = IcmMarkdownCodec.formatCheckMarkdown(passed = passed, reason = reason, details = details)
        val ok = workspaceStore.writeAbsoluteAtomic(checkFile, content)
        if (!ok) {
            logIcmWarn(TAG, "Failed writing check.md at ${checkFile.absolutePath}")
        }
        return checkFile
    }

    companion object {
        private const val TAG = "StageCheckEvaluator"
        const val CHECK_FILE_NAME = "check.md"
    }
}
