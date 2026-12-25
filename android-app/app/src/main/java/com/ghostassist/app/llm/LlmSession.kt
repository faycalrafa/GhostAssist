package com.ghostassist.app.llm

import kotlinx.coroutines.flow.Flow

/**
 * Isolated single-task inference session with zero carryover state.
 * Once [dispose] is called, any further call to [generate] or [generateStream]
 * throws [IllegalStateException].
 */
interface LlmSession {
    val sessionId: String
    val isDisposed: Boolean

    suspend fun generate(
        prompt: String,
        systemInstruction: String,
        imageBytes: ByteArray? = null,
        temperature: Float? = null
    ): String

    fun generateStream(
        prompt: String,
        systemInstruction: String,
        imageBytes: ByteArray? = null,
        temperature: Float? = null
    ): Flow<String>

    fun dispose()
}
