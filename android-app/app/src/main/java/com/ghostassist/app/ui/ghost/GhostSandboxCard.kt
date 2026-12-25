package com.ghostassist.app.ui.ghost

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.companion.GhostCompanionBrain
import com.ghostassist.app.companion.GhostSnapshot
import com.ghostassist.app.companion.GhostSoundEffects
import com.ghostassist.app.companion.GhostThunderEffect
import com.ghostassist.app.companion.GhostVectorCanvas
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianStatusChip
import kotlin.math.roundToInt

private const val SANDBOX_CANVAS_SCALE = 2.35f

@Composable
fun GhostSandboxCard(
    brain: GhostCompanionBrain,
    snapshot: GhostSnapshot,
    sizeScale: Float,
    reducedMotion: Boolean,
    soundEffectsEnabled: Boolean,
    activeLine: String?,
    onPetTap: () -> Unit,
    onDoubleTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalAppTokens.current
    val density = LocalDensity.current
    val ghostSizeDp = (64f * sizeScale.coerceIn(0.6f, 1.6f)).dp
    val canvasSizeDp = ghostSizeDp * SANDBOX_CANVAS_SCALE
    val ghostHalfPx = with(density) { (ghostSizeDp / 2f).toPx() }
    val canvasHalfPx = with(density) { (canvasSizeDp / 2f).toPx() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val soundEffects = remember(context) { GhostSoundEffects(context) }
    var lastThunderId by remember { mutableLongStateOf(snapshot.thunderPulseId) }
    DisposableEffect(soundEffects) {
        onDispose { soundEffects.release() }
    }
    LaunchedEffect(snapshot.thunderPulseId) {
        if (snapshot.thunderPulseId > 0L && snapshot.thunderPulseId != lastThunderId) {
            lastThunderId = snapshot.thunderPulseId
            soundEffects.playThunder(soundEffectsEnabled)
        }
    }

    ObsidianCard(modifier = modifier, contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ghost_sandbox_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                ObsidianStatusChip(
                    label = stringResource(R.string.ghost_mood_active_label, snapshot.mood.name),
                    accentColor = tokens.codeText,
                    isCode = true
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, tokens.hairline, MaterialTheme.shapes.small)
            ) {
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }
                LaunchedEffect(widthPx, heightPx, isRtl) {
                    if (widthPx > 1f && heightPx > 1f) {
                        brain.updateViewport(widthPx, heightPx, isRtl = isRtl)
                    }
                }

                GhostThunderEffect(
                    pulseId = snapshot.thunderPulseId,
                    originX = snapshot.thunderOriginX,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.matchParentSize()
                )

                val drawX = (snapshot.x - canvasHalfPx).roundToInt()
                val drawY = (snapshot.y + snapshot.bob - canvasHalfPx).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(drawX, drawY) }
                        .size(canvasSizeDp)
                        .graphicsLayer { rotationZ = snapshot.tiltDeg }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onPetTap() },
                                onDoubleTap = { onDoubleTap() }
                            )
                        }
                        .pointerInput(widthPx, heightPx) {
                            var dragX = snapshot.x
                            var dragY = snapshot.y
                            detectDragGestures(
                                onDragStart = {
                                    dragX = brain.x
                                    dragY = brain.y
                                    brain.onDragStart(dragX, dragY)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragX = (dragX + amount.x).coerceIn(ghostHalfPx, (widthPx - ghostHalfPx).coerceAtLeast(ghostHalfPx))
                                    dragY = (dragY + amount.y).coerceIn(ghostHalfPx, (heightPx - ghostHalfPx).coerceAtLeast(ghostHalfPx))
                                    brain.onDragMove(dragX, dragY)
                                },
                                onDragEnd = { brain.onDragEnd(dragX, dragY) },
                                onDragCancel = { brain.onDragEnd(dragX, dragY) }
                            )
                        }
                ) {
                    GhostVectorCanvas(
                        mood = snapshot.mood,
                        timeSec = snapshot.timeSec,
                        moodElapsedSec = snapshot.moodElapsedSec,
                        waveAmp = snapshot.waveAmp,
                        gazeX = snapshot.gazeX,
                        gazeY = snapshot.gazeY,
                        workProgress = snapshot.workProgress,
                        paddedCanvas = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (!activeLine.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(8.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, tokens.hairline, MaterialTheme.shapes.small)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = activeLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
