package com.ghostassist.app.companion

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ghostassist.app.domain.GhostBubbleState
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.domain.GhostPetSettings
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val TAG = "InAppGhostLayer"
private const val QUIET_INTERVAL_MS = 11_000L

/**
 * Living in-app Ghost layer hosting drag, double-tap tricks, single-tap mini menu,
 * reading highlight bar, speech bubble, thunder effect, and live ICM progress sync.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InAppGhostLayer(
    settings: GhostPetSettings,
    modifier: Modifier = Modifier,
    overrideMood: GhostMood? = null,
    workProgress: Float = 0f,
    activeSection: String? = null,
    readableTargets: List<ReadableTextBox> = emptyList(),
    obstacles: List<Box> = emptyList(),
    onSingleTap: (() -> Unit)? = null,
    onToggleQuiet: (() -> Unit)? = null,
    onTuck: (() -> Unit)? = null
) {
    if (settings.tucked) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tokens = LocalAppTokens.current
    val scope = rememberCoroutineScope()
    val dialogue = remember(context) { GhostDialogueBank(context) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewportH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val bodyDp = (52f * settings.sizeScale.coerceIn(0.6f, 1.8f)).dp
        val bodyPx = with(density) { bodyDp.toPx() }
        val renderSizeDp = bodyDp * 1.45f
        val renderPx = with(density) { renderSizeDp.toPx() }

        val brain = remember {
            GhostCompanionBrain(
                viewportWidth = viewportW,
                viewportHeight = viewportH,
                isRtl = isRtl,
                reducedMotion = settings.reducedMotion
            )
        }
        var snapshot by remember { mutableStateOf(brain.step(0f)) }
        var bubble by remember { mutableStateOf(GhostBubbleState()) }
        var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
        var showQuickMenu by remember { mutableStateOf(false) }
        var lastSaidMs by remember { mutableStateOf(0L) }
        var bubbleDismissJob by remember { mutableStateOf<Job?>(null) }
        val spokenSections = remember { mutableSetOf<String>() }

        fun say(text: String, autoDismissMs: Long? = null, primary: String? = null, secondary: String? = null) {
            if (text.isBlank()) return
            val now = System.currentTimeMillis()
            lastSaidMs = now
            val id = now.toString()
            bubble = GhostBubbleState(
                id = id,
                text = text,
                isVisible = true,
                primaryActionLabel = primary,
                secondaryActionLabel = secondary,
                autoDismissMs = autoDismissMs ?: (2600L + text.length * 45L)
            )
            bubbleDismissJob?.cancel()
            val delayMs = bubble.autoDismissMs ?: return
            bubbleDismissJob = scope.launch {
                delay(delayMs)
                if (bubble.id == id) bubble = bubble.copy(isVisible = false)
            }
        }

        LaunchedEffect(viewportW, viewportH, isRtl) {
            brain.updateViewport(viewportW, viewportH, isRtl)
        }
        LaunchedEffect(settings, bodyPx) {
            brain.updateSettings(
                reducedMotion = settings.reducedMotion,
                freeRoaming = settings.freeRoaming,
                keyboardPeekEnabled = settings.keyboardPeekEnabled,
                tucked = settings.tucked,
                ghostHalfHeight = bodyPx * 0.5f
            )
        }
        LaunchedEffect(obstacles, readableTargets) {
            brain.updateObstacles(solid = emptyList(), busy = obstacles, readable = readableTargets)
        }
        LaunchedEffect(overrideMood, workProgress) {
            brain.setAssistantMood(overrideMood, workProgress)
        }
        LaunchedEffect(activeSection, settings.quietMode) {
            val key = activeSection ?: return@LaunchedEffect
            if (settings.quietMode || spokenSections.contains(key)) return@LaunchedEffect
            val now = System.currentTimeMillis()
            if (now - lastSaidMs < QUIET_INTERVAL_MS) return@LaunchedEffect
            dialogue.forSection(key)?.let { line ->
                spokenSections.add(key)
                say(line)
            }
        }

        LaunchedEffect(Unit) {
            delay(2200L)
            if (!settings.quietMode) say(dialogue.greet())
        }

        LaunchedEffect(settings.reducedMotion) {
            try {
                if (settings.reducedMotion) {
                    while (true) {
                        snapshot = brain.step(0f)
                        delay(400L)
                    }
                } else {
                    var lastNanos = 0L
                    while (true) {
                        withFrameNanos { nanos ->
                            val dt = if (lastNanos == 0L) 0.016f else (nanos - lastNanos) / 1_000_000_000f
                            lastNanos = nanos
                            snapshot = brain.step(dt)
                            val events = brain.drainEvents()
                            for (event in events) {
                                when (event) {
                                    is GhostBrainEvent.SpeakKey -> {
                                        if (!settings.quietMode || event.key in setOf("boo", "umbrella", "poof")) {
                                            say(dialogue.forEventKey(event.key))
                                        }
                                    }
                                    is GhostBrainEvent.ReadingSection -> {
                                        val sec = event.section
                                        if (!settings.quietMode && sec != null && !spokenSections.contains(sec) &&
                                            System.currentTimeMillis() - lastSaidMs >= QUIET_INTERVAL_MS
                                        ) {
                                            dialogue.forSection(sec)?.let {
                                                spokenSections.add(sec)
                                                say(it)
                                            }
                                        }
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "In-app ghost animation loop stopped: ${t.message}", t)
            }
        }

        snapshot.readingHighlightBox?.let { rect ->
            Box(
                modifier = Modifier
                    .offset { IntOffset((rect.left - 12f).roundToInt(), (rect.top - 5f).roundToInt()) }
                    .size(
                        with(density) { (rect.width + 24f).toDp() },
                        with(density) { (rect.height + 10f).toDp() }
                    )
                    .clip(RoundedCornerShape(8.dp))
                    .background(tokens.readerHighlight)
                    .drawBehind {
                        val barW = 3.dp.toPx()
                        val barX = if (snapshot.readingIsRtl) size.width - barW else 0f
                        drawRect(tokens.readerHighlightBar, Offset(barX, 0f), Size(barW, size.height))
                    }
            )
        }

        GhostThunderEffect(
            pulseId = snapshot.thunderPulseId,
            originX = snapshot.thunderOriginX,
            reducedMotion = settings.reducedMotion
        )

        val ghostOffsetX = (snapshot.x - renderPx * 0.5f).roundToInt()
        val ghostOffsetY = (snapshot.y + snapshot.bob - renderPx * 0.5f).roundToInt()
        val label = remember(dialogue) { dialogue.accessibilityLabel() }

        Box(
            modifier = Modifier
                .offset { IntOffset(ghostOffsetX, ghostOffsetY) }
                .size(renderSizeDp)
                .graphicsLayer {
                    clip = false
                    rotationZ = snapshot.tiltDeg
                }
                .semantics { contentDescription = label }
                .pointerInput(brain) {
                    detectDragGestures(
                        onDragStart = { start ->
                            showQuickMenu = false
                            brain.onDragStart(
                                snapshot.x - renderPx * 0.5f + start.x,
                                snapshot.y - renderPx * 0.5f + start.y
                            )
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            brain.onDragMove(brain.x + dragAmount.x, brain.y + dragAmount.y)
                            snapshot = brain.step(0f)
                        },
                        onDragEnd = {
                            brain.onDragEnd(brain.x, brain.y)
                            snapshot = brain.step(0f)
                        },
                        onDragCancel = {
                            brain.onDragEnd(brain.x, brain.y)
                            snapshot = brain.step(0f)
                        }
                    )
                }
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {
                        if (onSingleTap != null) {
                            onSingleTap()
                        } else {
                            showQuickMenu = !showQuickMenu
                            if (showQuickMenu) {
                                say(
                                    text = dialogue.nudge(),
                                    autoDismissMs = 8000L,
                                    primary = if (onToggleQuiet != null) dialogue.nudgeYes() else null,
                                    secondary = if (onTuck != null) dialogue.nudgeNo() else null
                                )
                            } else {
                                bubble = bubble.copy(isVisible = false)
                            }
                        }
                    },
                    onDoubleClick = {
                        showQuickMenu = false
                        val trick = brain.triggerNextTrick()
                        if (trick == GhostMood.POOF) {
                            bubble = bubble.copy(isVisible = false)
                        }
                        snapshot = brain.step(0f)
                    }
                )
        ) {
            GhostVectorCanvas(
                mood = snapshot.mood,
                timeSec = snapshot.timeSec,
                moodElapsedSec = snapshot.moodElapsedSec,
                waveAmp = snapshot.waveAmp,
                gazeX = snapshot.gazeX,
                gazeY = snapshot.gazeY,
                workProgress = snapshot.workProgress,
                modifier = Modifier.fillMaxSize()
            )
        }

        val placement = brain.computeBubble(
            bubbleWidth = if (bubbleSize.width > 0) bubbleSize.width.toFloat() else with(density) { 220.dp.toPx() },
            bubbleHeight = if (bubbleSize.height > 0) bubbleSize.height.toFloat() else with(density) { 56.dp.toPx() }
        )

        GhostSpeechBubble(
            state = bubble,
            maxWidth = with(density) { placement.maxWidth.toDp() },
            onPrimaryAction = {
                bubble = bubble.copy(isVisible = false)
                showQuickMenu = false
                onToggleQuiet?.invoke()
            },
            onSecondaryAction = {
                bubble = bubble.copy(isVisible = false)
                showQuickMenu = false
                onTuck?.invoke()
            },
            modifier = Modifier
                .offset { IntOffset(placement.x.roundToInt(), placement.y.roundToInt()) }
                .onSizeChanged { bubbleSize = it }
        )
    }
}
