package com.ghostassist.app.domain

import kotlinx.serialization.Serializable

@Serializable
data class QuickCommand(
    val id: String,
    val trigger: String,
    val label: String,
    val instruction: String,
    val isBuiltIn: Boolean = false,
    val nonExecutingSourceGuard: Boolean = false
) {
    val normalizedTrigger: String
        get() = trigger.trim().lowercase().let { if (it.startsWith(":")) it else ":$it" }
}

sealed interface InputIntent {
    data class ApplyCommand(
        val command: QuickCommand,
        val sourceText: String,
        val wrappedPrompt: String
    ) : InputIntent

    data class FixOnly(
        val trigger: String,
        val sourceText: String,
        val wrappedPrompt: String
    ) : InputIntent

    data class RunIcmFactory(
        val factorySlug: String,
        val requestText: String
    ) : InputIntent

    data class DirectPromptReply(
        val rawText: String
    ) : InputIntent
}

@Serializable
data class CommandExecutionResult(
    val success: Boolean,
    val outputText: String = "",
    val errorMessage: String? = null,
    val triggerUsed: String? = null,
    val durationMs: Long = 0L
)

@Serializable
data class UndoEntry(
    val originalText: String,
    val replacedText: String,
    val timestampMs: Long = System.currentTimeMillis()
)
