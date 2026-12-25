package com.ghostassist.app.llm

import com.ghostassist.app.domain.InferencePriority
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Factory enforcing fresh zero-history [LlmSession] instances per call.
 *
 * Guarantees:
 * - Every session receives a unique [LlmSession.sessionId].
 * - Zero shared conversation buffer or message list between sessions.
 * - Calling [LlmSession.generate] or [LlmSession.generateStream] after disposal throws [IllegalStateException].
 * - Every forward pass is serialized through [GpuInferenceGate.withLock].
 * - When `forceNoThinking = true`, `<think>...</think>` blocks and control tokens are stripped.
 */
class LlmSessionFactory(
    private val engineProvider: () -> LlmEngine
) {

    fun createFreshSession(
        purpose: String,
        ownerId: String,
        priority: InferencePriority = InferencePriority.INTERACTIVE,
        forceNoThinking: Boolean = true
    ): LlmSession {
        val seq = sessionSequence.incrementAndGet()
        val safePurpose = purpose.lowercase()
            .replace(Regex("[^a-z0-9_-]"), "-")
            .trim('-')
            .ifBlank { "session" }
            .take(24)
        val shortUuid = UUID.randomUUID().toString().substring(0, 8)
        val sessionId = "$safePurpose-$seq-$shortUuid"

        AppLogger.d(
            TAG,
            "Created fresh isolated session id=$sessionId owner=$ownerId purpose=$purpose " +
                "priority=${priority.name} forceNoThinking=$forceNoThinking"
        )

        return IsolatedLlmSession(
            sessionId = sessionId,
            purpose = purpose,
            ownerId = ownerId,
            priority = priority,
            forceNoThinking = forceNoThinking,
            engineProvider = engineProvider
        )
    }

    private class IsolatedLlmSession(
        override val sessionId: String,
        private val purpose: String,
        private val ownerId: String,
        private val priority: InferencePriority,
        private val forceNoThinking: Boolean,
        private val engineProvider: () -> LlmEngine
    ) : LlmSession {

        private val disposed = AtomicBoolean(false)

        override val isDisposed: Boolean
            get() = disposed.get()

        override suspend fun generate(
            prompt: String,
            systemInstruction: String,
            imageBytes: ByteArray?,
            temperature: Float?
        ): String {
            ensureActive()
            val callerTag = "$purpose:$ownerId:$sessionId"
            return GpuInferenceGate.withLock(callerTag = callerTag, priority = priority) {
                ensureActive()
                val engine = engineProvider()
                val raw = engine.generate(
                    prompt = prompt,
                    systemInstruction = systemInstruction,
                    imageBytes = imageBytes,
                    temperature = temperature
                )
                if (forceNoThinking) sanitizeNoThinking(raw) else raw
            }
        }

        override fun generateStream(
            prompt: String,
            systemInstruction: String,
            imageBytes: ByteArray?,
            temperature: Float?
        ): Flow<String> {
            ensureActive()
            return flow {
                ensureActive()
                val callerTag = "$purpose:$ownerId:$sessionId"
                GpuInferenceGate.withLock(callerTag = callerTag, priority = priority) {
                    ensureActive()
                    val engine = engineProvider()
                    val filter = if (forceNoThinking) StreamingThinkFilter() else null
                    engine.generateStream(
                        prompt = prompt,
                        systemInstruction = systemInstruction,
                        imageBytes = imageBytes,
                        temperature = temperature
                    ).collect { chunk ->
                        val processed = filter?.process(chunk) ?: chunk
                        if (processed.isNotEmpty()) {
                            emit(processed)
                        }
                    }
                    val tail = filter?.flush().orEmpty()
                    if (tail.isNotEmpty()) {
                        emit(tail)
                    }
                }
            }
        }

        override fun dispose() {
            if (disposed.compareAndSet(false, true)) {
                AppLogger.d(TAG, "Disposed isolated session id=$sessionId owner=$ownerId")
            }
        }

        private fun ensureActive() {
            if (disposed.get()) {
                throw IllegalStateException("LlmSession '$sessionId' is already disposed and cannot be reused.")
            }
        }
    }

    /**
     * Stateful streaming filter that removes `<think>...</think>` blocks even when tags
     * split across chunk boundaries, and strips model control tokens.
     */
    internal class StreamingThinkFilter {
        private val pending = StringBuilder()
        private var insideThink = false

        fun process(chunk: String): String {
            if (chunk.isEmpty()) return ""
            pending.append(chunk)
            val output = StringBuilder()

            while (pending.isNotEmpty()) {
                if (insideThink) {
                    val endIdx = pending.indexOf(CLOSE_THINK)
                    if (endIdx >= 0) {
                        pending.delete(0, endIdx + CLOSE_THINK.length)
                        insideThink = false
                    } else {
                        val keepLen = (CLOSE_THINK.length - 1).coerceAtMost(pending.length)
                        pending.delete(0, pending.length - keepLen)
                        break
                    }
                } else {
                    val startIdx = pending.indexOf(OPEN_THINK)
                    val orphanCloseIdx = pending.indexOf(CLOSE_THINK)
                    when {
                        startIdx >= 0 && (orphanCloseIdx < 0 || startIdx < orphanCloseIdx) -> {
                            output.append(pending.substring(0, startIdx))
                            pending.delete(0, startIdx + OPEN_THINK.length)
                            insideThink = true
                        }
                        orphanCloseIdx >= 0 -> {
                            output.append(pending.substring(0, orphanCloseIdx))
                            pending.delete(0, orphanCloseIdx + CLOSE_THINK.length)
                        }
                        else -> {
                            val partialLen = longestTagPrefixSuffix(pending)
                            val emitLen = pending.length - partialLen
                            if (emitLen > 0) {
                                output.append(pending.substring(0, emitLen))
                                pending.delete(0, emitLen)
                            }
                            break
                        }
                    }
                }
            }

            return sanitizeControlTokens(output.toString())
        }

        fun flush(): String {
            val remaining = if (insideThink) "" else pending.toString()
            pending.setLength(0)
            insideThink = false
            return sanitizeNoThinking(remaining)
        }

        private fun longestTagPrefixSuffix(buffer: StringBuilder): Int {
            val maxCheck = maxOf(OPEN_THINK.length, CLOSE_THINK.length) - 1
            val limit = minOf(maxCheck, buffer.length)
            for (len in limit downTo 1) {
                val suffix = buffer.substring(buffer.length - len)
                if (OPEN_THINK.startsWith(suffix) || CLOSE_THINK.startsWith(suffix)) {
                    return len
                }
            }
            return 0
        }
    }

    companion object {
        private const val TAG = "LlmSessionFactory"
        private const val OPEN_THINK = "<think>"
        private const val CLOSE_THINK = "</think>"
        private val THINK_BLOCK_REGEX = Regex("(?is)<think>.*?</think>")
        private val UNCLOSED_THINK_REGEX = Regex("(?is)<think>.*$")
        private val sessionSequence = AtomicLong(0L)

        private val CONTROL_TOKENS = listOf(
            "<end_of_turn>",
            "<start_of_turn>",
            "<eos>",
            "<bos>",
            "<|end_of_turn|>",
            "<|start_of_turn|>",
            "<|eot_id|>",
            "<|im_end|>",
            "<|im_start|>",
            "<|tool_call>",
            "<|tool_call_end>",
            "<tool_call>",
            "</tool_call>"
        )

        fun sanitizeControlTokens(text: String): String {
            var clean = text
            for (token in CONTROL_TOKENS) {
                if (clean.contains(token)) {
                    clean = clean.replace(token, "")
                }
            }
            return clean
        }

        fun sanitizeNoThinking(text: String): String {
            var clean = text.replace(THINK_BLOCK_REGEX, "")
            clean = clean.replace(UNCLOSED_THINK_REGEX, "")
            clean = clean.replace(OPEN_THINK, "").replace(CLOSE_THINK, "")
            return sanitizeControlTokens(clean).trim()
        }
    }
}
