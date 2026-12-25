package com.ghostassist.app.companion

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import com.ghostassist.app.domain.GhostMood
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val SkyTop = Color(0xFF38BDF8)
private val SkyMid = Color(0xFF0284C7)
private val CobaltBottom = Color(0xFF1D4ED8)
private val FacetLight = Color(0xFF7DD3FC)
private val FacetDark = Color(0xFF2563EB)
private val ShadeNavy = Color(0xFF1E3A8A)
private val ArmLeftColor = Color(0xFF1E8FD0)
private val ArmRightColor = Color(0xFF2563EB)
private val InkEye = Color(0xFF0F1626)
private val CheekPink = Color(0xFFF9A8D4)
private val PuffMist = Color(0xFF93C5FD)
private val UmbrellaCanopy = Color(0xFFF4F4F5)
private val UmbrellaStick = Color(0xFFE4E4E7)
private val UmbrellaRib = Color(0xFF111113)
private val GlassesRim = Color(0xFFF4F4F5)

/** Builds the GhostDesk 3-scallop body outline with a live rippling hem in 64x64 viewBox space. */
fun buildGhostBodyPath(t: Float, wave: Float, target: Path = Path()): Path {
    fun y(x: Float, base: Float): Float = base + sin(t * 4.2f + x * 0.2f) * wave
    target.reset()
    target.moveTo(32f, 5f)
    target.cubicTo(18.75f, 5f, 8f, 15.75f, 8f, 29f)
    target.lineTo(8f, y(8f, 54.2f))
    target.cubicTo(8f, y(8f, 57.05f), 11.12f, y(11f, 58.8f), 13.55f, y(13.5f, 57.32f))
    target.lineTo(19.1f, y(19f, 53.92f))
    target.cubicTo(20.88f, y(21f, 52.83f), 23.12f, y(23f, 52.83f), 24.9f, y(25f, 53.92f))
    target.lineTo(29.1f, y(29f, 56.5f))
    target.cubicTo(30.88f, y(31f, 57.59f), 33.12f, y(33f, 57.59f), 34.9f, y(35f, 56.5f))
    target.lineTo(39.1f, y(39f, 53.92f))
    target.cubicTo(40.88f, y(41f, 52.83f), 43.12f, y(43f, 52.83f), 44.9f, y(45f, 53.92f))
    target.lineTo(50.45f, y(50.5f, 57.32f))
    target.cubicTo(52.88f, y(53f, 58.8f), 56f, y(56f, 57.05f), 56f, y(56f, 54.2f))
    target.lineTo(56f, 29f)
    target.cubicTo(56f, 15.75f, 45.25f, 5f, 32f, 5f)
    target.close()
    return target
}

/** Faithful Compose Canvas port of `GhostSvg.tsx` + `ghost.css`. */
@Composable
fun GhostVectorCanvas(
    mood: GhostMood,
    timeSec: Float,
    modifier: Modifier = Modifier,
    moodElapsedSec: Float = 0f,
    waveAmp: Float = 1.5f,
    gazeX: Float = 0f,
    gazeY: Float = 0f,
    workProgress: Float = 0f
) {
    val bodyPath = remember { Path() }
    val facetPath = remember {
        Path().apply {
            moveTo(12f, 0f); lineTo(64f, 0f); lineTo(64f, 52f); close()
        }
    }
    val shadePath = remember {
        Path().apply {
            moveTo(0f, 34f); lineTo(40f, 64f); lineTo(0f, 64f); close()
        }
    }
    val mainBrush = remember {
        Brush.linearGradient(
            0f to SkyTop, 0.55f to SkyMid, 1f to CobaltBottom,
            start = Offset(8f, 6f), end = Offset(54f, 58f)
        )
    }
    val facetBrush = remember {
        Brush.linearGradient(
            0f to FacetLight, 1f to FacetDark,
            start = Offset(20f, 6f), end = Offset(56f, 48f)
        )
    }
    val ringBrush = remember {
        Brush.sweepGradient(listOf(SkyTop, CobaltBottom, FacetLight, SkyTop), center = Offset(32f, 32f))
    }

    Canvas(modifier = modifier.graphicsLayer { clip = false }) {
        val unitScale = min(size.width, size.height) / 64f
        val offsetX = (size.width - 64f * unitScale) * 0.5f
        val offsetY = (size.height - 64f * unitScale) * 0.5f

        translate(left = offsetX, top = offsetY) {
            scale(scaleX = unitScale, scaleY = unitScale, pivot = Offset.Zero) {
                if (mood == GhostMood.LISTENING) drawListeningHalo(timeSec)
                if (mood == GhostMood.WORKING || mood == GhostMood.THINKING) {
                    drawOrbitRing(timeSec, workProgress, ringBrush)
                }
                if (mood == GhostMood.POOF) {
                    drawPoofPuffs(moodElapsedSec)
                    return@scale
                }

                val isHappy = mood == GhostMood.HAPPY || mood == GhostMood.HELD
                val bodyScale = computeBodyScale(mood, moodElapsedSec)
                val bodyRot = computeBodyRotation(mood, moodElapsedSec, timeSec, isHappy)
                val bodyLiftY = if (isHappy) -4f * (0.5f - 0.5f * cos(timeSec * (2f * PI.toFloat() / 0.5f))) else 0f

                translate(left = 0f, top = bodyLiftY) {
                    rotate(degrees = bodyRot, pivot = Offset(32f, 38.4f)) {
                        scale(scaleX = bodyScale.first, scaleY = bodyScale.second, pivot = Offset(32f, 38.4f)) {
                            if (mood == GhostMood.UMBRELLA) drawUmbrella(moodElapsedSec)
                            drawArms(mood, isHappy, timeSec)
                            drawBody(bodyPath, facetPath, shadePath, mainBrush, facetBrush, timeSec, waveAmp)
                            if (isHappy) drawRosyCheeks()
                            drawFace(mood, isHappy, timeSec, gazeX, gazeY)
                            if (mood == GhostMood.SLEEP) drawSleepZzz(timeSec)
                        }
                    }
                }
            }
        }
    }
}

private fun computeBodyScale(mood: GhostMood, elapsed: Float): Pair<Float, Float> = when (mood) {
    GhostMood.BOO -> {
        val p = (elapsed / 0.9f).coerceIn(0f, 1f)
        when {
            p < 0.30f -> {
                val k = easeOutBack(p / 0.30f)
                lerp(0.7f, 1.7f, k) to lerp(0.6f, 1.7f, k)
            }
            p < 0.75f -> {
                val k = (p - 0.30f) / 0.45f
                val s = lerp(1.7f, 1.6f, k)
                s to s
            }
            else -> {
                val k = (p - 0.75f) / 0.25f
                val s = lerp(1.6f, 1.0f, k)
                s to s
            }
        }
    }
    GhostMood.POP -> {
        val s = easeOutBack((elapsed / 0.5f).coerceIn(0f, 1f), overshoot = 2.0f).coerceAtLeast(0f)
        s to s
    }
    else -> 1f to 1f
}

private fun computeBodyRotation(mood: GhostMood, elapsed: Float, timeSec: Float, isHappy: Boolean): Float = when {
    isHappy -> sin(timeSec * (2f * PI.toFloat() / 0.5f)) * 5f
    mood == GhostMood.BOO -> {
        val p = (elapsed / 0.9f).coerceIn(0f, 1f)
        if (p in 0.30f..0.75f) lerp(0f, 3f, (p - 0.30f) / 0.45f)
        else if (p > 0.75f) lerp(3f, 0f, (p - 0.75f) / 0.25f)
        else 0f
    }
    else -> 0f
}

private fun DrawScope.drawArms(mood: GhostMood, isHappy: Boolean, timeSec: Float) {
    val wavePhase = 0.5f - 0.5f * cos(timeSec * (PI.toFloat() / 0.36f))
    val leftDeg = when {
        isHappy -> lerp(20f, 62f, wavePhase)
        mood == GhostMood.BOO -> 60f
        else -> 0f
    }
    val rightDeg = when {
        isHappy -> lerp(-20f, -62f, wavePhase)
        mood == GhostMood.BOO -> -60f
        mood == GhostMood.UMBRELLA -> -70f
        else -> 0f
    }
    rotate(degrees = leftDeg, pivot = Offset(11.5f, 36f)) {
        drawOval(ArmLeftColor, Offset(1.5f, 32.4f), Size(10f, 7.2f))
    }
    rotate(degrees = rightDeg, pivot = Offset(52.5f, 36f)) {
        drawOval(ArmRightColor, Offset(52.5f, 32.4f), Size(10f, 7.2f))
    }
}

private fun DrawScope.drawBody(
    bodyPath: Path,
    facetPath: Path,
    shadePath: Path,
    mainBrush: Brush,
    facetBrush: Brush,
    timeSec: Float,
    waveAmp: Float
) {
    buildGhostBodyPath(timeSec, waveAmp, bodyPath)
    clipPath(bodyPath) {
        drawRect(brush = mainBrush, topLeft = Offset.Zero, size = Size(64f, 64f))
        drawPath(path = facetPath, brush = facetBrush, alpha = 0.58f)
        drawPath(path = shadePath, color = ShadeNavy, alpha = 0.34f)
    }
}

private fun DrawScope.drawRosyCheeks() {
    drawOval(CheekPink, Offset(12.4f, 39f), Size(7.2f, 4f))
    drawOval(CheekPink, Offset(44.4f, 39f), Size(7.2f, 4f))
}

private fun DrawScope.drawFace(mood: GhostMood, isHappy: Boolean, timeSec: Float, gazeX: Float, gazeY: Float) {
    when {
        isHappy || mood == GhostMood.UMBRELLA -> {
            val happyEyes = Path().apply {
                moveTo(17.5f, 33f); cubicTo(19f, 28f, 26f, 28f, 27.5f, 33f)
                moveTo(36.5f, 33f); cubicTo(38f, 28f, 45f, 28f, 46.5f, 33f)
            }
            drawPath(happyEyes, InkEye, style = Stroke(width = 3f, cap = StrokeCap.Round))
        }
        mood == GhostMood.SLEEP -> {
            val closedEyes = Path().apply {
                moveTo(17.5f, 32f); cubicTo(20f, 35f, 25f, 35f, 27.5f, 32f)
                moveTo(36.5f, 32f); cubicTo(39f, 35f, 44f, 35f, 46.5f, 32f)
            }
            drawPath(closedEyes, InkEye, style = Stroke(width = 2.6f, cap = StrokeCap.Round))
        }
        else -> {
            val blinkPhase = (timeSec % 4.6f) / 4.6f
            val blinkScaleY = when {
                blinkPhase < 0.94f -> 1f
                blinkPhase < 0.97f -> lerp(1f, 0.08f, (blinkPhase - 0.94f) / 0.03f)
                else -> lerp(0.08f, 1f, (blinkPhase - 0.97f) / 0.03f)
            }
            scale(scaleX = 1f, scaleY = blinkScaleY, pivot = Offset(32f, 31f)) {
                drawRoundRect(InkEye, Offset(17f, 23.5f), Size(11f, 15f), CornerRadius(5.5f, 5.5f))
                drawRoundRect(InkEye, Offset(36f, 23.5f), Size(11f, 15f), CornerRadius(5.5f, 5.5f))
                val px = gazeX * 2.6f
                val py = gazeY * 4f
                drawCircle(Color.White, radius = 2.3f, center = Offset(22.5f + px, 31f + py))
                drawCircle(Color.White, radius = 2.3f, center = Offset(41.5f + px, 31f + py))
            }
        }
    }

    if (mood == GhostMood.READ) {
        drawCircle(Color.White.copy(alpha = 0.12f), radius = 9f, center = Offset(22.5f, 31f))
        drawCircle(Color.White.copy(alpha = 0.12f), radius = 9f, center = Offset(41.5f, 31f))
        drawCircle(GlassesRim, radius = 9f, center = Offset(22.5f, 31f), style = Stroke(width = 1.8f))
        drawCircle(GlassesRim, radius = 9f, center = Offset(41.5f, 31f), style = Stroke(width = 1.8f))
        val bridge = Path().apply {
            moveTo(31f, 30.5f); cubicTo(31.6f, 29.6f, 32.4f, 29.6f, 33f, 30.5f)
        }
        drawPath(bridge, GlassesRim, style = Stroke(width = 1.8f, cap = StrokeCap.Round))
    }

    if (mood == GhostMood.BOO) {
        drawOval(InkEye, Offset(27.4f, 39.4f), Size(9.2f, 11.2f))
    } else {
        val smile = Path().apply {
            moveTo(29.5f, 41.5f); cubicTo(30.5f, 43.6f, 33.5f, 43.6f, 34.5f, 41.5f)
        }
        drawPath(smile, InkEye, style = Stroke(width = 2f, cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawUmbrella(elapsed: Float) {
    val s = lerp(0.1f, 1.0f, easeOutBack((elapsed / 0.45f).coerceIn(0f, 1f), overshoot = 1.8f))
    scale(scaleX = s, scaleY = s, pivot = Offset(36f, 8f)) {
        drawLine(UmbrellaStick, Offset(36f, -20f), Offset(36f, 8f), strokeWidth = 2f, cap = StrokeCap.Round)
        val canopy = Path().apply {
            moveTo(4f, -8f)
            cubicTo(6f, -25f, 22f, -31f, 36f, -31f)
            cubicTo(50f, -31f, 66f, -25f, 68f, -8f)
            cubicTo(63f, -12f, 57f, -12f, 52f, -8f)
            cubicTo(47f, -12f, 41f, -12f, 36f, -8f)
            cubicTo(31f, -12f, 25f, -12f, 20f, -8f)
            cubicTo(15f, -12f, 9f, -12f, 4f, -8f)
            close()
        }
        drawPath(canopy, UmbrellaCanopy)
        val ribs = Path().apply {
            moveTo(20f, -8f); cubicTo(22f, -20f, 28f, -28f, 36f, -31f)
            cubicTo(44f, -28f, 50f, -20f, 52f, -8f)
        }
        drawPath(ribs, UmbrellaRib.copy(alpha = 0.25f), style = Stroke(width = 1.2f))
    }
}

private fun DrawScope.drawPoofPuffs(elapsed: Float) {
    val p = (elapsed / 0.42f).coerceIn(0f, 1f)
    val eased = 1f - (1f - p) * (1f - p)
    val dist = 34f * eased
    val radius = 4f * lerp(1f, 0.1f, eased)
    val alpha = (1f - eased).coerceIn(0f, 1f)
    for (angleDeg in intArrayOf(0, 60, 120, 180, 240, 300)) {
        val rad = angleDeg * (PI.toFloat() / 180f)
        val cx = 32f + cos(rad) * dist
        val cy = 32f + sin(rad) * dist
        drawCircle(PuffMist.copy(alpha = alpha), radius = radius, center = Offset(cx, cy))
    }
}

private fun DrawScope.drawSleepZzz(timeSec: Float) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#E4E4E7")
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }
    fun drawGlyph(x: Float, baseY: Float, size: Float, delay: Float) {
        val p = ((timeSec + delay) % 2.4f) / 2.4f
        val dy = lerp(6f, -6f, p)
        val alpha = if (p < 0.5f) p * 2f else (1f - p) * 2f
        paint.textSize = size
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        drawContext.canvas.nativeCanvas.drawText("z", x, baseY + dy, paint)
    }
    drawGlyph(50f, 8f, 11f, delay = 0f)
    drawGlyph(58f, -2f, 9f, delay = 1.8f)
}

private fun DrawScope.drawOrbitRing(timeSec: Float, progress: Float, brush: Brush) {
    val inset = -4f
    val arcSize = Size(72f, 72f)
    val topLeft = Offset(inset, inset)
    drawArc(
        color = SkyTop.copy(alpha = 0.16f),
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = 2.6f)
    )
    if (progress > 0f) {
        drawArc(
            brush = brush,
            startAngle = -90f,
            sweepAngle = 360f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = 2.8f, cap = StrokeCap.Round)
        )
    } else {
        val start = (timeSec * 190f) % 360f
        drawArc(
            brush = brush,
            startAngle = start,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = 2.8f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawListeningHalo(timeSec: Float) {
    val p = (timeSec * 0.85f) % 1f
    val r = lerp(28f, 44f, p)
    val alpha = (1f - p) * 0.45f
    drawCircle(
        color = SkyTop.copy(alpha = alpha),
        radius = r,
        center = Offset(32f, 32f),
        style = Stroke(width = 2.2f)
    )
    val innerAlpha = 0.2f + 0.12f * abs(sin(timeSec * 3.2f))
    drawCircle(
        color = PuffMist.copy(alpha = innerAlpha),
        radius = 33f,
        center = Offset(32f, 32f),
        style = Stroke(width = 1.4f)
    )
}

private fun lerp(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

private fun easeOutBack(x: Float, overshoot: Float = 1.70158f): Float {
    val c3 = overshoot + 1f
    val t = x - 1f
    return 1f + c3 * t * t * t + overshoot * t * t
}
