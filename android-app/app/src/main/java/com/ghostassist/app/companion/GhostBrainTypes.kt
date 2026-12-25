package com.ghostassist.app.companion

import com.ghostassist.app.domain.GhostMood

/** Pure Kotlin types emitted and consumed by [GhostCompanionBrain]. ZERO `android.*` imports. */
enum class GhostPlan { REST, READ, FOLLOW }

sealed interface GhostBrainEvent {
    data class MoodChanged(val mood: GhostMood) : GhostBrainEvent
    data class ReadingSection(val section: String?) : GhostBrainEvent
    data object Sleepy : GhostBrainEvent
    data class Thunder(val x: Float) : GhostBrainEvent
    data class SpeakKey(val key: String) : GhostBrainEvent
    data class TypingPositionSaved(val xFraction: Float, val yFraction: Float) : GhostBrainEvent
}

data class GhostSnapshot(
    val x: Float, val y: Float, val vx: Float, val vy: Float,
    val bob: Float, val tiltDeg: Float, val timeSec: Float, val waveAmp: Float,
    val gazeX: Float, val gazeY: Float, val mood: GhostMood, val moodElapsedSec: Float,
    val plan: GhostPlan, val peek: Boolean, val passThroughTaps: Boolean,
    val held: Boolean, val asleep: Boolean, val headroom: Float,
    val keyboardDocked: Boolean, val tucked: Boolean,
    val readingHighlightBox: Box?, val readingIsRtl: Boolean,
    val thunderPulseId: Long, val thunderOriginX: Float,
    val bubbleSeat: Int, val workProgress: Float
)
