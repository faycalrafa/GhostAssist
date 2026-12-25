package com.ghostassist.app.util

import kotlin.math.ceil
import kotlin.math.max

/**
 * Pure Kotlin heuristic token estimator for on-device and cloud LLM context windows.
 * Avoids heavy JNI tokenizer overhead while enforcing ICM context budget caps.
 */
object TokenEstimator {

    private const val TOKENS_PER_IMAGE = 256
    private const val AVERAGE_CHARS_PER_TOKEN = 3.8
    private const val PUNCTUATION = ",.!?;:()[]{}\"'`~@#\$%^&*+-=<>/\\|"

    fun estimateTextTokens(text: CharSequence?): Int {
        if (text.isNullOrEmpty()) return 0
        var tokens = 0
        var inWord = false

        for (i in 0 until text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> {
                    if (inWord) inWord = false
                    if (c == '\n') tokens += 1
                }
                c in PUNCTUATION -> {
                    inWord = false
                    tokens += 1
                }
                else -> {
                    if (!inWord) {
                        inWord = true
                        tokens += 1
                    }
                }
            }
        }

        val lengthEstimate = ceil(text.length / AVERAGE_CHARS_PER_TOKEN).toInt()
        return max(tokens, lengthEstimate)
    }

    fun estimateImageTokens(imageCount: Int = 1): Int {
        return imageCount.coerceAtLeast(0) * TOKENS_PER_IMAGE
    }

    fun estimateTotalTokens(vararg parts: CharSequence?, imageCount: Int = 0): Int {
        var total = estimateImageTokens(imageCount)
        for (part in parts) {
            total += estimateTextTokens(part)
        }
        return total
    }
}
