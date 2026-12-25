package com.ghostassist.app.companion.overlay

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostassist.app.R
import com.ghostassist.app.companion.Box as ScreenBox
import com.ghostassist.app.companion.input.AccessibleTextNode
import com.ghostassist.app.companion.input.CircleSearchGeometry
import com.ghostassist.app.companion.input.LassoPoint
import com.ghostassist.app.domain.CircleSearchAction
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.util.AppLogger
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

private val LassoGlow = Color(0xFF38BDF8)
private val LassoCore = Color(0xFF7DD3FC)

/** Selection payload emitted when the user completes a lasso gesture. */
data class CircleSearchSelection(
    val bounds: ScreenBox,
    val extractedText: String,
    val croppedJpegBytes: ByteArray?
)

/**
 * Full-screen freeze-frame overlay for Circle or Search.
 * Draws the screenshot (if captured) + translucent scrim + glowing sky-cobalt lasso Path,
 * extracts intersecting Accessibility text, and offers the Obsidian action sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CircleSearchOverlay(
    screenshot: Bitmap?,
    textNodes: List<AccessibleTextNode>,
    answerText: String?,
    errorText: String?,
    isBusy: Boolean,
    onAction: (CircleSearchAction, CircleSearchSelection) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAppTokens.current
    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }
    val points = remember { mutableStateListOf<LassoPoint>() }
    var selection by remember { mutableStateOf<CircleSearchSelection?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { surfaceSize = it }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        selection = null
                        points.clear()
                        points.add(LassoPoint(start.x, start.y))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        points.add(LassoPoint(change.position.x, change.position.y))
                    },
                    onDragEnd = {
                        val bounds = CircleSearchGeometry.computeLassoBounds(
                            points = points.toList(),
                            screenWidth = surfaceSize.width.toFloat(),
                            screenHeight = surfaceSize.height.toFloat()
                        )
                        if (bounds != null) {
                            val text = CircleSearchGeometry.joinIntersectingText(textNodes, bounds)
                            val cropBytes = cropBitmapToJpeg(
                                bitmap = screenshot,
                                bounds = bounds,
                                viewWidth = surfaceSize.width.toFloat(),
                                viewHeight = surfaceSize.height.toFloat()
                            )
                            selection = CircleSearchSelection(bounds, text, cropBytes)
                        }
                    },
                    onDragCancel = {
                        points.clear()
                    }
                )
            }
    ) {
        if (screenshot != null && !screenshot.isRecycled) {
            Image(
                bitmap = screenshot.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )
        }

        // Translucent scrim + glowing lasso stroke + selected crop box.
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(Color.Black.copy(alpha = 0.42f))

            if (points.size >= 2) {
                val path = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = LassoGlow.copy(alpha = 0.45f),
                    style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = path,
                    color = LassoCore,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            selection?.bounds?.let { b ->
                drawRoundRect(
                    color = LassoGlow.copy(alpha = 0.14f),
                    topLeft = Offset(b.left, b.top),
                    size = Size(b.width, b.height),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                )
                drawRoundRect(
                    color = LassoCore,
                    topLeft = Offset(b.left, b.top),
                    size = Size(b.width, b.height),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        // Top instruction pill.
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp, start = 16.dp, end = 16.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, tokens.hairline)
        ) {
            Text(
                text = stringResource(R.string.circle_hint),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        // Bottom Obsidian action sheet once a region is selected (or Cancel button before).
        val activeSelection = selection
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, tokens.hairline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeSelection != null && activeSelection.extractedText.isNotBlank()) {
                    Text(
                        text = activeSelection.extractedText.take(280),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    )
                }

                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!answerText.isNullOrBlank()) {
                    Text(
                        text = answerText,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeSelection != null) {
                        Button(
                            onClick = { onAction(CircleSearchAction.ASK_GHOST, activeSelection) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
                        ) {
                            Text(stringResource(R.string.circle_action_ask), fontSize = 13.sp)
                        }
                        SheetOutlineButton(stringResource(R.string.circle_action_search), !isBusy) {
                            onAction(CircleSearchAction.WEB_SEARCH, activeSelection)
                        }
                        SheetOutlineButton(stringResource(R.string.circle_action_translate), !isBusy) {
                            onAction(CircleSearchAction.TRANSLATE, activeSelection)
                        }
                        SheetOutlineButton(stringResource(R.string.circle_action_copy), true) {
                            onAction(CircleSearchAction.COPY, activeSelection)
                        }
                    }
                    SheetOutlineButton(stringResource(R.string.circle_action_cancel), true) {
                        onDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetOutlineButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val tokens = LocalAppTokens.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        border = BorderStroke(1.dp, tokens.hairline)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

private fun cropBitmapToJpeg(
    bitmap: Bitmap?,
    bounds: ScreenBox,
    viewWidth: Float,
    viewHeight: Float
): ByteArray? {
    if (bitmap == null || bitmap.isRecycled) return null
    val normalized = CircleSearchGeometry.toNormalizedCropRect(bounds, viewWidth, viewHeight)
        ?: return null
    return try {
        val x = (normalized.left * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
        val y = (normalized.top * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
        val w = (normalized.width * bitmap.width).roundToInt().coerceIn(1, bitmap.width - x)
        val h = (normalized.height * bitmap.height).roundToInt().coerceIn(1, bitmap.height - y)
        val cropped = Bitmap.createBitmap(bitmap, x, y, w, h)
        val out = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.JPEG, 85, out)
        if (cropped !== bitmap) cropped.recycle()
        out.toByteArray()
    } catch (t: Throwable) {
        AppLogger.e("CircleSearchOverlay", "Failed cropping lasso region: ${t.message}", t)
        null
    }
}
