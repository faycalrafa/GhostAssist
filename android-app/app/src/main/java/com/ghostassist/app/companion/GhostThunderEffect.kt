package com.ghostassist.app.companion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

private val ThunderGlow = Color(0xFFBAE6FD)
private val ThunderCore = Color(0xFFF0F9FF)

/**
 * Brief subtle sky-white lightning flash + jagged bolt fired on Ghost `BOO` trick.
 * Non-interactive overlay; skips flash animation when [reducedMotion] is enabled.
 */
@Composable
fun GhostThunderEffect(
    pulseId: Long,
    originX: Float,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
) {
    if (reducedMotion || pulseId <= 0L) return

    val progress = remember { Animatable(0f) }
    LaunchedEffect(pulseId) {
        progress.snapTo(1f)
        progress.animateTo(0f, animationSpec = tween(durationMillis = 480))
    }

    val alpha = progress.value
    if (alpha <= 0.01f) return

    val boltPath = remember { Path() }
    Canvas(modifier = modifier.fillMaxSize()) {
        val flashAlpha = alpha * alpha * 0.24f
        drawRect(color = ThunderCore.copy(alpha = flashAlpha))

        val x0 = originX.coerceIn(size.width * 0.12f, size.width * 0.88f)
        val h = size.height
        boltPath.reset()
        boltPath.moveTo(x0 + 14.dp.toPx(), 0f)
        boltPath.lineTo(x0 - 18.dp.toPx(), h * 0.14f)
        boltPath.lineTo(x0 + 8.dp.toPx(), h * 0.18f)
        boltPath.lineTo(x0 - 22.dp.toPx(), h * 0.36f)
        boltPath.lineTo(x0 + 10.dp.toPx(), h * 0.40f)
        boltPath.lineTo(x0 - 8.dp.toPx(), h * 0.56f)

        drawPath(
            path = boltPath,
            color = ThunderGlow.copy(alpha = alpha * 0.55f),
            style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = boltPath,
            color = ThunderCore.copy(alpha = alpha * 0.92f),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
