package com.ghostassist.app.domain

import kotlinx.serialization.Serializable

@Serializable
enum class StageExecutionMode {
    SINGLE_PASS,
    SLICE_FANOUT
}

@Serializable
enum class GatePolicy {
    HUMAN_APPROVAL,
    AUTO_PROCEED
}

@Serializable
enum class CheckMode {
    HUMAN_CHECK,
    SCHEMA_REGEX,
    MODEL_JUDGE
}

@Serializable
enum class RunStatus {
    PENDING,
    RUNNING,
    AWAITING_GATE,
    PASSED,
    FAILED,
    CANCELLED,
    ARCHIVED
}

@Serializable
data class IcmRule(
    val id: String,
    val title: String,
    val content: String,
    val order: Int = 0
)

@Serializable
data class IcmTemplate(
    val id: String,
    val name: String,
    val relativePath: String,
    val content: String
)

@Serializable
data class IcmStage(
    val id: String,
    val order: Int,
    val title: String,
    val instructions: String,
    val declaredInputs: List<String> = emptyList(),
    val outputFileName: String = "output.md",
    val executionMode: StageExecutionMode = StageExecutionMode.SINGLE_PASS,
    val gatePolicy: GatePolicy = GatePolicy.HUMAN_APPROVAL,
    val checkMode: CheckMode = CheckMode.SCHEMA_REGEX,
    val checkPattern: String? = null,
    val maxContextTokens: Int = 8000,
    val forceNoThinking: Boolean = true
) {
    val folderName: String
        get() = "%02d-%s".format(order.coerceAtLeast(1), sanitizeSlug(id))
}

@Serializable
data class IcmFactory(
    val slug: String,
    val name: String,
    val description: String = "",
    val triggerCommand: String = "",
    val stages: List<IcmStage> = emptyList(),
    val rules: List<IcmRule> = emptyList(),
    val templates: List<IcmTemplate> = emptyList(),
    val builtIn: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val safeSlug: String
        get() = sanitizeSlug(slug)

    val effectiveTrigger: String
        get() = if (triggerCommand.isNotBlank()) {
            triggerCommand.trim().lowercase()
        } else {
            ":icm:$safeSlug"
        }
}

@Serializable
data class SliceSpec(
    val index: Int,
    val title: String,
    val instructions: String = "",
    val files: List<String> = emptyList(),
    val verification: String = "",
    val completed: Boolean = false
)

@Serializable
data class SubagentVerdict(
    val passed: Boolean,
    val reason: String? = null,
    val sliceLabel: String = "",
    val filesChanged: List<String> = emptyList(),
    val verifySummary: String = ""
)

@Serializable
data class SubagentAuditRecord(
    val runId: String,
    val stageId: String,
    val sliceIndex: Int? = null,
    val sessionId: String,
    val loadedInputs: List<String> = emptyList(),
    val estimatedTokens: Int = 0,
    val maxContextTokens: Int = 8000,
    val durationMs: Long = 0L,
    val passed: Boolean = false,
    val verdictSummary: String = "",
    val recordedAtMs: Long = System.currentTimeMillis()
)

@Serializable
data class IcmRun(
    val runId: String,
    val runSlug: String,
    val factorySlug: String,
    val requestText: String,
    val gatePolicy: GatePolicy = GatePolicy.HUMAN_APPROVAL,
    val status: RunStatus = RunStatus.PENDING,
    val currentStageIndex: Int = 0,
    val currentSliceIndex: Int? = null,
    val totalSlices: Int = 0,
    val statusMessage: String = "",
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val archivedPath: String? = null
)

@Serializable
data class ArchivedRunEntry(
    val date: String,
    val runSlug: String,
    val factorySlug: String,
    val summary: String,
    val relativeArchiveDir: String
)

/**
 * Sanitizes an arbitrary string into a safe lowercase kebab-case slug suitable for
 * filesystem directories and `:icm:<slug>` triggers.
 */
fun sanitizeSlug(raw: String, fallback: String = "factory"): String {
    val cleaned = raw
        .trim()
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(64)
        .trim('-')
    return if (cleaned.isNotEmpty()) cleaned else fallback
}
