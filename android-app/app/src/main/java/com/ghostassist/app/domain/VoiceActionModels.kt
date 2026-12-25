package com.ghostassist.app.domain

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class VoiceActionType {
    CALL_CONTACT,
    SEND_EMAIL,
    OPEN_APP,
    SEARCH_CHROME,
    OPEN_URL,
    ASK_GHOST
}

@Serializable
data class VoiceActionRule(
    val id: String,
    val keyword: String,
    val label: String,
    val actionType: VoiceActionType,
    val targetValue: String = "",
    val displayTarget: String = "",
    val extraSubject: String = "",
    val extraBody: String = "",
    val enabled: Boolean = true
)

data class VoiceActionMatch(
    val rule: VoiceActionRule,
    val spokenTail: String
)

object VoiceActionMatcher {
    private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun normalize(text: String): String = text
        .lowercase(Locale.ROOT)
        .replace(NON_WORD_REGEX, " ")
        .replace(MULTI_SPACE_REGEX, " ")
        .trim()

    fun match(spokenText: String, rules: List<VoiceActionRule>): VoiceActionMatch? {
        val normalizedSpoken = normalize(spokenText)
        if (normalizedSpoken.isEmpty()) return null

        val candidates = rules
            .asSequence()
            .filter { it.enabled }
            .map { it to normalize(it.keyword) }
            .filter { (_, kw) -> kw.isNotEmpty() }
            .sortedByDescending { (_, kw) -> kw.length }
            .toList()

        for ((rule, kw) in candidates) {
            val tail = when {
                normalizedSpoken == kw -> ""
                normalizedSpoken.startsWith("$kw ") -> normalizedSpoken.substring(kw.length).trim()
                else -> {
                    val middleIdx = normalizedSpoken.indexOf(" $kw ")
                    when {
                        middleIdx >= 0 -> normalizedSpoken.substring(middleIdx + kw.length + 2).trim()
                        normalizedSpoken.endsWith(" $kw") -> ""
                        else -> null
                    }
                }
            }
            if (tail != null) {
                return VoiceActionMatch(rule = rule, spokenTail = tail)
            }
        }
        return null
    }
}

fun defaultVoiceActions(): List<VoiceActionRule> = listOf(
    VoiceActionRule(
        id = "default-search",
        keyword = "search",
        label = "Search Chrome",
        actionType = VoiceActionType.SEARCH_CHROME,
        targetValue = "",
        displayTarget = "Chrome",
        enabled = true
    ),
    VoiceActionRule(
        id = "default-open-chrome",
        keyword = "open chrome",
        label = "Open Chrome",
        actionType = VoiceActionType.OPEN_APP,
        targetValue = "com.android.chrome",
        displayTarget = "Chrome",
        enabled = true
    ),
    VoiceActionRule(
        id = "default-ask-ghost",
        keyword = "ask ghost",
        label = "Ask Ghost",
        actionType = VoiceActionType.ASK_GHOST,
        targetValue = "",
        displayTarget = "Ghost",
        enabled = true
    )
)
