package com.ghostassist.app.companion.input

import com.ghostassist.app.companion.Box
import com.ghostassist.app.companion.overlaps
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Pure Kotlin point emitted by the Circle or Search lasso gesture. */
data class LassoPoint(
    val x: Float,
    val y: Float
)

/** Normalized crop rectangle in `[0f, 1f]` screen coordinates. */
data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = max(0f, right - left)
    val height: Float get() = max(0f, bottom - top)
}

/** Accessibility text node snapshot paired with its screen-space bounding [Box]. */
data class AccessibleTextNode(
    val text: String,
    val bounds: Box
)

/**
 * Pure Kotlin geometry helpers for Circle or Search.
 * ZERO `android.*` imports so unit tests run directly on the JVM.
 */
object CircleSearchGeometry {

    const val DEFAULT_PADDING_PX = 16f
    const val DEFAULT_MIN_SIZE_PX = 24f
    const val ROW_SNAP_TOLERANCE_PX = 12f

    /**
     * Computes a padded bounding [Box] covering all [points], clamped strictly inside
     * `[0f, screenWidth] x [0f, screenHeight]`. Returns `null` for empty input or
     * non-positive screen dimensions.
     */
    fun computeLassoBounds(
        points: List<LassoPoint>,
        screenWidth: Float,
        screenHeight: Float,
        paddingPx: Float = DEFAULT_PADDING_PX,
        minSizePx: Float = DEFAULT_MIN_SIZE_PX
    ): Box? {
        if (points.isEmpty() || screenWidth <= 0f || screenHeight <= 0f) return null

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        for (pt in points) {
            if (!pt.x.isFinite() || !pt.y.isFinite()) continue
            if (pt.x < minX) minX = pt.x
            if (pt.y < minY) minY = pt.y
            if (pt.x > maxX) maxX = pt.x
            if (pt.y > maxY) maxY = pt.y
        }

        if (!minX.isFinite() || !minY.isFinite()) return null

        val pad = paddingPx.coerceAtLeast(0f)
        var left = minX - pad
        var top = minY - pad
        var right = maxX + pad
        var bottom = maxY + pad

        val minSize = minSizePx.coerceAtLeast(1f)
        if (right - left < minSize) {
            val cx = (left + right) * 0.5f
            val half = min(minSize * 0.5f, screenWidth * 0.5f)
            left = cx - half
            right = cx + half
        }
        if (bottom - top < minSize) {
            val cy = (top + bottom) * 0.5f
            val half = min(minSize * 0.5f, screenHeight * 0.5f)
            top = cy - half
            bottom = cy + half
        }

        left = left.coerceIn(0f, screenWidth)
        right = right.coerceIn(0f, screenWidth)
        top = top.coerceIn(0f, screenHeight)
        bottom = bottom.coerceIn(0f, screenHeight)

        if (right <= left || bottom <= top) return null
        return Box(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * Converts a pixel-space [Box] into a safe `[0f, 1f]` [NormalizedCropRect].
     * Returns `null` if the viewport is invalid or the clipped crop area is empty.
     */
    fun toNormalizedCropRect(
        rect: Box,
        screenWidth: Float,
        screenHeight: Float
    ): NormalizedCropRect? {
        if (screenWidth <= 0f || screenHeight <= 0f) return null
        val left = (rect.left / screenWidth).coerceIn(0f, 1f)
        val top = (rect.top / screenHeight).coerceIn(0f, 1f)
        val right = (rect.right / screenWidth).coerceIn(0f, 1f)
        val bottom = (rect.bottom / screenHeight).coerceIn(0f, 1f)
        if (right <= left || bottom <= top) return null
        return NormalizedCropRect(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * Extracts trimmed, deduplicated Accessibility node texts overlapping [lassoRect],
     * sorted top-to-bottom (and left-to-right within the same visual row).
     */
    fun findIntersectingTexts(
        nodes: List<AccessibleTextNode>,
        lassoRect: Box
    ): List<String> {
        if (nodes.isEmpty() || lassoRect.width <= 0f || lassoRect.height <= 0f) {
            return emptyList()
        }

        val hits = nodes
            .filter { node ->
                node.text.isNotBlank() &&
                    node.bounds.width > 0f &&
                    node.bounds.height > 0f &&
                    overlaps(node.bounds, lassoRect)
            }
            .sortedWith { a, b ->
                val dy = a.bounds.top - b.bounds.top
                if (abs(dy) <= ROW_SNAP_TOLERANCE_PX) {
                    a.bounds.left.compareTo(b.bounds.left)
                } else {
                    dy.compareTo(0f)
                }
            }

        val seen = LinkedHashSet<String>()
        for (hit in hits) {
            val trimmed = hit.text.trim()
            if (trimmed.isNotEmpty()) {
                seen.add(trimmed)
            }
        }
        return seen.toList()
    }

    fun joinIntersectingText(nodes: List<AccessibleTextNode>, lassoRect: Box): String =
        findIntersectingTexts(nodes, lassoRect).joinToString(separator = "\n")
}
