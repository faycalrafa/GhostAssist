package com.ghostassist.app.icm.runtime

import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.SliceSpec
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.util.TokenEstimator

/**
 * Self-contained single-task prompt package produced by [ContextAssembler].
 * Contains zero conversation history and zero sibling slice transcripts.
 */
data class IsolatedSubagentRequest(
    val factorySlug: String,
    val stageId: String,
    val sliceIndex: Int?,
    val systemInstruction: String,
    val prompt: String,
    val loadedInputs: List<String>,
    val estimatedTokens: Int,
    val maxContextTokens: Int,
    val forceNoThinking: Boolean
)

/**
 * Result of pre-flight context assembly and token budget enforcement.
 */
sealed interface AssemblyResult {
    data class Ready(val request: IsolatedSubagentRequest) : AssemblyResult

    data class BudgetExceeded(
        val actualTokens: Int,
        val capTokens: Int,
        val loadedInputs: List<String>
    ) : AssemblyResult
}

/**
 * Builds isolated single-task prompts for ICM subagents.
 *
 * By construction, [assemble] accepts NO conversation history, NO message list,
 * and NO sibling slice transcripts. Every call produces a fresh prompt strictly
 * bounded by [IcmStage.maxContextTokens].
 */
object ContextAssembler {

    fun assemble(
        factory: IcmFactory,
        stage: IcmStage,
        slice: SliceSpec?,
        declaredInputs: Map<String, String>,
        ruleContents: Map<String, String>
    ): AssemblyResult {
        val loadedInputs = buildList {
            ruleContents.keys.sorted().forEach { add(it) }
            declaredInputs.keys.sorted().forEach { add(it) }
            if (slice != null) {
                add("slice:${slice.index}")
            }
        }

        val systemInstruction = buildSystemInstruction(factory, stage, slice)
        val prompt = buildUserPrompt(stage, slice, declaredInputs, ruleContents)
        val estimatedTokens = TokenEstimator.estimateTotalTokens(systemInstruction, prompt)
        val cap = stage.maxContextTokens.coerceAtLeast(1)

        if (estimatedTokens > cap) {
            return AssemblyResult.BudgetExceeded(
                actualTokens = estimatedTokens,
                capTokens = cap,
                loadedInputs = loadedInputs
            )
        }

        return AssemblyResult.Ready(
            IsolatedSubagentRequest(
                factorySlug = factory.safeSlug,
                stageId = stage.id,
                sliceIndex = slice?.index,
                systemInstruction = systemInstruction,
                prompt = prompt,
                loadedInputs = loadedInputs,
                estimatedTokens = estimatedTokens,
                maxContextTokens = cap,
                forceNoThinking = stage.forceNoThinking
            )
        )
    }

    private fun buildSystemInstruction(
        factory: IcmFactory,
        stage: IcmStage,
        slice: SliceSpec?
    ): String = buildString {
        appendLine("You are an isolated single-task ICM subagent running inside GhostAssist.")
        appendLine("Factory: ${factory.name} (${factory.safeSlug})")
        appendLine("Stage: ${stage.folderName} — ${stage.title}")
        if (slice != null) {
            appendLine("Assigned slice: Slice ${slice.index} — ${slice.title}")
        }
        appendLine()
        appendLine("Strict rules:")
        appendLine("- You have ZERO prior conversation history and must not assume any hidden context.")
        appendLine("- Execute ONLY the single task described in this prompt using the declared inputs.")
        if (stage.forceNoThinking) {
            appendLine("- Output the final response directly without <think> blocks.")
        }
        if (stage.executionMode == StageExecutionMode.SLICE_FANOUT || slice != null) {
            appendLine("- Respond with a strict 3-5 line verdict:")
            appendLine("  pass | fail: <reason>")
            appendLine("  slice: ${slice?.index ?: "N"} — ${slice?.title ?: stage.title}")
            appendLine("  files: <comma-separated paths or none>")
            append("  verify: <verification summary>")
        } else {
            append("- Produce the complete artifact for `output/${stage.outputFileName}` cleanly.")
        }
    }

    private fun buildUserPrompt(
        stage: IcmStage,
        slice: SliceSpec?,
        declaredInputs: Map<String, String>,
        ruleContents: Map<String, String>
    ): String = buildString {
        appendLine("## Stage Instructions")
        appendLine(stage.instructions.trim().ifBlank { "Complete this stage accurately." })

        if (slice != null) {
            appendLine()
            appendLine("## Assigned Slice")
            appendLine("Slice ${slice.index} — ${slice.title.trim()}")
            if (slice.files.isNotEmpty()) {
                appendLine()
                appendLine("### Declared Files")
                slice.files.forEach { appendLine("- `$it`") }
            }
            if (slice.instructions.isNotBlank()) {
                appendLine()
                appendLine("### Slice Instructions")
                appendLine(slice.instructions.trim())
            }
            if (slice.verification.isNotBlank()) {
                appendLine()
                appendLine("### Verification")
                appendLine(slice.verification.trim())
            }
        }

        if (ruleContents.isNotEmpty()) {
            appendLine()
            appendLine("## Rules")
            for (path in ruleContents.keys.sorted()) {
                appendLine()
                appendLine("### $path")
                appendLine(ruleContents[path].orEmpty().trim())
            }
        }

        if (declaredInputs.isNotEmpty()) {
            appendLine()
            appendLine("## Declared Inputs")
            for (path in declaredInputs.keys.sorted()) {
                appendLine()
                appendLine("### $path")
                appendLine(declaredInputs[path].orEmpty().trim())
            }
        }
    }.trimEnd()
}
