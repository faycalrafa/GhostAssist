package com.ghostassist.app.domain

import kotlinx.serialization.Serializable

@Serializable
enum class GhostMood {
    CALM,
    READ,
    HAPPY,
    SLEEP,
    BOO,
    UMBRELLA,
    POOF,
    POP,
    HELD,
    PEEK_KEYBOARD,
    THINKING,
    WORKING,
    LISTENING
}

@Serializable
data class GhostPetSettings(
    val overlayEnabled: Boolean = false,
    val freeRoaming: Boolean = true,
    val quietMode: Boolean = false,
    val keyboardPeekEnabled: Boolean = true,
    val reducedMotion: Boolean = false,
    val sizeScale: Float = 1.0f,
    val tucked: Boolean = false
)

@Serializable
data class GhostBubbleState(
    val id: String = "",
    val text: String = "",
    val isVisible: Boolean = false,
    val primaryActionLabel: String? = null,
    val secondaryActionLabel: String? = null,
    val autoDismissMs: Long? = 4500L
)

@Serializable
enum class CircleSearchAction {
    ASK_GHOST,
    WEB_SEARCH,
    TRANSLATE,
    COPY,
    CANCEL
}
