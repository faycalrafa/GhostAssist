package com.ghostassist.app.companion

import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin geometry helpers ported from the portfolio `space.ts` module.
 * All coordinates are viewport pixels (or density-independent units, as long as consistent).
 *
 * ZERO `android.*` imports allowed in this file.
 */
data class Box(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = max(0f, right - left)
    val height: Float get() = max(0f, bottom - top)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

data class Spot(
    val x: Float,
    val y: Float
)

data class ReadableLine(
    val x: Float,
    val y: Float,
    val width: Float
)

data class ReadableTextBox(
    val id: String,
    val box: Box,
    val lines: List<ReadableLine>,
    val section: String? = null,
    val isRtl: Boolean = false
)

data class BubblePlacement(
    val x: Float,
    val y: Float,
    val maxWidth: Float,
    val seatIndex: Int
)

/** Axis-aligned box centered on [spot] with half-dimensions [halfW] and [halfH]. */
fun around(spot: Spot, halfW: Float, halfH: Float = halfW): Box = Box(
    left = spot.x - halfW,
    top = spot.y - halfH,
    right = spot.x + halfW,
    bottom = spot.y + halfH
)

/** Strict axis-aligned overlap check (touching edges do not overlap). */
fun overlaps(a: Box, b: Box): Boolean =
    a.left < b.right && a.right > b.left && a.top < b.bottom && a.bottom > b.top

/** First spot whose square surroundings of radius [half] intersect no obstacle, or null. */
fun firstFree(spots: List<Spot>, obstacles: List<Box>, half: Float): Spot? =
    spots.firstOrNull { spot ->
        val area = around(spot, half)
        obstacles.none { obstacle -> overlaps(area, obstacle) }
    }

/**
 * Computes a non-overlapping screen placement for the Ghost speech bubble,
 * faithfully porting `GhostBrain.placeBubble` from `brain.ts`.
 */
fun computeBubblePlacement(
    ghostX: Float,
    ghostY: Float,
    bubbleWidth: Float,
    bubbleHeight: Float,
    viewportWidth: Float,
    viewportHeight: Float,
    solid: List<Box> = emptyList(),
    busy: List<Box> = emptyList(),
    readingBox: Box? = null,
    headroom: Float = 0f,
    lastSeat: Int = 0,
    topMargin: Float = 72f,
    bottomMargin: Float = 8f,
    sideMargin: Float = 12f,
    isCompact: Boolean = viewportWidth < 768f
): BubblePlacement {
    var lo = sideMargin
    var hi = max(sideMargin + 40f, viewportWidth - sideMargin)

    if (readingBox != null) {
        if (ghostX < readingBox.left && readingBox.left > 160f) {
            hi = readingBox.left - 18f
        }
        if (ghostX > readingBox.right && viewportWidth - readingBox.right > 160f) {
            lo = readingBox.right + 18f
        }
    }

    val availableSpan = max(40f, hi - lo)
    val maxWidth = min(250f, availableSpan)
    val effectiveW = min(bubbleWidth, maxWidth)
    val maxX = max(lo, hi - effectiveW)
    val x = (ghostX - effectiveW * 0.5f).coerceIn(lo, maxX)

    val above = ghostY - 44f - bubbleHeight - headroom
    val below = ghostY + 42f
    val bottomFallback = viewportHeight - bubbleHeight - 12f

    val candidates = if (isCompact) {
        listOf(above, below, above - 56f, below + 56f, above - 112f, bottomFallback)
    } else {
        listOf(above, below, bottomFallback)
    }

    fun fits(y: Float, keep: List<Box>): Boolean {
        if (y < topMargin || y + bubbleHeight >= viewportHeight - bottomMargin) return false
        val rect = Box(x, y, x + effectiveW, y + bubbleHeight)
        return keep.none { overlaps(rect, it) }
    }

    fun pick(keep: List<Box>): Int {
        if (lastSeat in candidates.indices && fits(candidates[lastSeat], keep)) {
            return lastSeat
        }
        return candidates.indexOfFirst { fits(it, keep) }
    }

    var seat = if (isCompact) pick(busy) else pick(solid)
    if (seat < 0) seat = pick(solid)
    val resolvedSeat = if (seat < 0) candidates.lastIndex else seat
    val minY = min(topMargin, max(0f, viewportHeight - bubbleHeight))
    val maxY = max(minY, viewportHeight - bottomMargin - bubbleHeight)
    val y = candidates[resolvedSeat].coerceIn(minY, maxY)

    return BubblePlacement(
        x = x,
        y = y,
        maxWidth = maxWidth,
        seatIndex = resolvedSeat
    )
}
