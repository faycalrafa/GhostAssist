package com.ghostassist.app.voice

/**
 * Represents a matched wake-word trigger phrase detected offline by Sherpa-ONNX KWS.
 */
sealed class WakeWordTrigger(val keyword: String, val displayName: String) {
    data object Ghost : WakeWordTrigger(KEYWORD_GHOST, "Hey Ghost")
    data object Computer : WakeWordTrigger(KEYWORD_COMPUTER, "Computer")
    data object HeyTamim : WakeWordTrigger(KEYWORD_HEY_TAMIM, "Hey Tamim")
    data class Custom(val rawKeyword: String) : WakeWordTrigger(rawKeyword, rawKeyword)

    companion object {
        const val KEYWORD_GHOST = "hey_ghost"
        const val KEYWORD_COMPUTER = "computer"
        const val KEYWORD_HEY_TAMIM = "hey_tamim"

        /**
         * Normalizes a raw keyword emitted by Sherpa-ONNX (e.g. `@computer`, `Hey-Ghost!`,
         * `  @hey_tamim  `) into a lowercase underscore-delimited token.
         */
        fun normalizeKeyword(raw: String): String {
            return raw
                .trim()
                .removePrefix("@")
                .lowercase()
                .replace(Regex("[\\s-]+"), "_")
                .replace(Regex("[^a-z0-9_]"), "")
                .trim('_')
        }

        /**
         * Maps a raw Sherpa-ONNX keyword string into a structured [WakeWordTrigger].
         */
        fun fromKeyword(raw: String): WakeWordTrigger {
            val normalized = normalizeKeyword(raw)
            return when {
                normalized.isEmpty() -> Custom("")
                normalized == KEYWORD_GHOST || normalized == "ghost" || normalized.contains("ghost") -> Ghost
                normalized == KEYWORD_COMPUTER || normalized.contains("computer") -> Computer
                normalized == KEYWORD_HEY_TAMIM || normalized.contains("tamim") -> HeyTamim
                else -> Custom(normalized)
            }
        }

        /**
         * Returns true when [raw] normalizes to the same trigger phrase as [expected].
         */
        fun matches(raw: String, expected: WakeWordTrigger): Boolean {
            val parsed = fromKeyword(raw)
            if (parsed.keyword.isEmpty() || expected.keyword.isEmpty()) return false
            return parsed == expected
        }
    }
}
