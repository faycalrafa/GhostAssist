package com.ghostassist.app.companion

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val SkyTopProp = Color(0xFF38BDF8)
private val PuffMist = Color(0xFF93C5FD)
private val UmbrellaCanopy = Color(0xFFF4F4F5)
private val UmbrellaStick = Color(0xFFE4E4E7)
private val UmbrellaRib = Color(0xFF111113)
private val PropObsidian = Color(0xFF14151A)
private val PropRim = Color(0xFF3A3D4A)
private val PropKeyIdle = Color(0xFF282B36)

internal fun propLerp(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction

internal fun propEaseOutBack(x: Float, overshoot: Float = 1.70158f): Float {
    val c3 = overshoot + 1f
    val t = x - 1f
    return 1f + c3 * t * t * t + overshoot * t * t
}

internal fun DrawScope.drawUmbrella(elapsed: Float) {
    val s = propLerp(0.1f, 1.0f, propEaseOutBack((elapsed / 0.45f).coerceIn(0f, 1f), overshoot = 1.8f))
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

internal fun DrawScope.drawPoofPuffs(elapsed: Float) {
    val p = (elapsed / 0.42f).coerceIn(0f, 1f)
    val eased = 1f - (1f - p) * (1f - p)
    val dist = 34f * eased
    val radius = 4f * propLerp(1f, 0.1f, eased)
    val alpha = (1f - eased).coerceIn(0f, 1f)
    for (angleDeg in intArrayOf(0, 60, 120, 180, 240, 300)) {
        val rad = angleDeg * (PI.toFloat() / 180f)
        val cx = 32f + cos(rad) * dist
        val cy = 32f + sin(rad) * dist
        drawCircle(PuffMist.copy(alpha = alpha), radius = radius, center = Offset(cx, cy))
    }
}

internal fun DrawScope.drawSleepZzz(timeSec: Float) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#E4E4E7")
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
    }
    fun drawGlyph(x: Float, baseY: Float, size: Float, delay: Float) {
        val p = ((timeSec + delay) % 2.4f) / 2.4f
        val dy = propLerp(6f, -6f, p)
        val alpha = if (p < 0.5f) p * 2f else (1f - p) * 2f
        paint.textSize = size
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        drawContext.canvas.nativeCanvas.drawText("z", x, baseY + dy, paint)
    }
    drawGlyph(50f, 8f, 11f, delay = 0f)
    drawGlyph(58f, -2f, 9f, delay = 1.8f)
}

internal fun DrawScope.drawOrbitRing(timeSec: Float, progress: Float, brush: Brush) {
    val inset = -4f
    val arcSize = Size(72f, 72f)
    val topLeft = Offset(inset, inset)
    drawArc(
        color = SkyTopProp.copy(alpha = 0.16f),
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

internal fun DrawScope.drawListeningHalo(timeSec: Float) {
    val p = (timeSec * 0.85f) % 1f
    val r = propLerp(28f, 44f, p)
    val alpha = (1f - p) * 0.45f
    drawCircle(
        color = SkyTopProp.copy(alpha = alpha),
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

internal fun DrawScope.drawMiniKeyboard(timeSec: Float, isActivelyTyping: Boolean) {
    val bodyTopLeft = Offset(10f, 46f)
    val bodySize = Size(44f, 14f)
    val corner = CornerRadius(3f, 3f)
    drawRoundRect(PropObsidian, bodyTopLeft, bodySize, corner)
    drawRoundRect(PropRim, bodyTopLeft, bodySize, corner, style = Stroke(width = 1f))

    val cols = 8
    val keyW = 3.8f
    val keyH = 2.4f
    val gapX = 1.0f
    val startX = 13.3f
    val totalKeys = cols * 2 + 1
    val stepIdx = (timeSec * 14f).toInt().let { if (it < 0) -it else it }
    val activeA = stepIdx % totalKeys
    val activeB = (stepIdx * 3 + 5) % totalKeys

    var keyIdx = 0
    for (row in 0..1) {
        val y = 48.6f + row * 3.6f
        for (col in 0 until cols) {
            val x = startX + col * (keyW + gapX)
            val color = if (isActivelyTyping && (keyIdx == activeA || keyIdx == activeB)) {
                SkyTopProp
            } else {
                PropKeyIdle
            }
            drawRoundRect(color, Offset(x, y), Size(keyW, keyH), CornerRadius(0.6f, 0.6f))
            keyIdx++
        }
    }
    val spaceColor = if (isActivelyTyping && (keyIdx == activeA || keyIdx == activeB)) {
        SkyTopProp
    } else {
        PropKeyIdle
    }
    drawRoundRect(spaceColor, Offset(21f, 55.8f), Size(22f, 2.3f), CornerRadius(0.7f, 0.7f))
}

internal fun DrawScope.drawPhoneHandset(timeSec: Float) {
    val phoneTopLeft = Offset(48f, 20f)
    val phoneSize = Size(12f, 22f)
    val pivot = Offset(54f, 31f)
    rotate(degrees = -14f, pivot = pivot) {
        drawRoundRect(PropObsidian, phoneTopLeft, phoneSize, CornerRadius(2.6f, 2.6f))
        drawRoundRect(PropRim, phoneTopLeft, phoneSize, CornerRadius(2.6f, 2.6f), style = Stroke(width = 1f))
        drawRoundRect(
            SkyTopProp.copy(alpha = 0.85f),
            Offset(50.2f, 22.8f),
            Size(7.6f, 2.6f),
            CornerRadius(1f, 1f)
        )
        drawRoundRect(
            SkyTopProp.copy(alpha = 0.25f),
            Offset(50.2f, 26.8f),
            Size(7.6f, 10.6f),
            CornerRadius(1.2f, 1.2f)
        )
    }

    val pulse1 = (timeSec * 1.4f) % 1f
    val pulse2 = (timeSec * 1.4f + 0.5f) % 1f
    for (p in floatArrayOf(pulse1, pulse2)) {
        val radius = propLerp(6f, 14f, p)
        val alpha = (1f - p) * 0.7f
        drawArc(
            color = SkyTopProp.copy(alpha = alpha),
            startAngle = -50f,
            sweepAngle = 72f,
            useCenter = false,
            topLeft = Offset(58f - radius, 25f - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = 1.6f, cap = StrokeCap.Round)
        )
    }
}
