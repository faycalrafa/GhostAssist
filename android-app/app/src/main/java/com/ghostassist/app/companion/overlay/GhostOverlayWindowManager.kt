package com.ghostassist.app.companion.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import com.ghostassist.app.companion.Box as ScreenBox
import com.ghostassist.app.companion.GhostBrainEvent
import com.ghostassist.app.companion.GhostCompanionBrain
import com.ghostassist.app.companion.GhostSnapshot
import com.ghostassist.app.companion.GhostSoundEffects
import com.ghostassist.app.companion.GhostVectorCanvas
import com.ghostassist.app.companion.ReadableTextBox
import com.ghostassist.app.companion.input.AccessibleTextNode
import com.ghostassist.app.domain.CircleSearchAction
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.domain.GhostPetSettings
import com.ghostassist.app.domain.ThemeMode
import com.ghostassist.app.theme.GhostAssistTheme
import com.ghostassist.app.util.AppLogger
import kotlin.math.roundToInt

/**
 * Manages the system-wide Accessibility overlay window for the living Ghost Companion
 * (`FLAG_NOT_FOCUSABLE`) with padded canvas headroom, delegating secondary popup windows
 * to [GhostSecondaryWindows].
 */
class GhostOverlayWindowManager(
    private val service: AccessibilityService,
    private val brain: GhostCompanionBrain,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onSummarizeScreen()
        fun onCircleSearch()
        fun onAskGhostSubmit(question: String)
        fun onRunIcmFactory()
        fun onKeyboardExecute()
        fun onKeyboardQuickCommand(trigger: String)
        fun onKeyboardUndo()
        fun onCopyText(text: String)
        fun onTuckChanged(tucked: Boolean)
        fun onTypingPositionChanged(xFraction: Float, yFraction: Float)
        fun onCircleSearchAction(action: CircleSearchAction, selection: CircleSearchSelection)
        fun isSpeakingOrListening(): Boolean
        fun onStopSpeakingOrListening()
        fun onGhostLongPressVoice()
    }

    private var lifecycleOwner: ServiceLifecycleOwner? = null
    private val layout = OverlayWindowLayoutHelper(service) { lifecycleOwner }
    private val secondary = GhostSecondaryWindows(
        service = service,
        layout = layout,
        callbacks = callbacks,
        onTriggerTrick = { brain.triggerNextTrick() },
        getThemeMode = { themeMode },
        getReducedMotion = { petSettings.reducedMotion }
    )
    private var wasTucked = false
    private var soundEffects: GhostSoundEffects? = null
    private var lastThunderPulseId = 0L

    private var themeMode by mutableStateOf(ThemeMode.DARK)
    private var petSettings by mutableStateOf(GhostPetSettings())
    private var snapshot by mutableStateOf(brain.step(0f))
    private var isVisible = false
    private var isHiddenForScreenshot = false

    private var ghostView: ComposeView? = null
    private var ghostParams: WindowManager.LayoutParams? = null

    fun attach() {
        if (isVisible) return
        try {
            val owner = ServiceLifecycleOwner().also { lifecycleOwner = it }
            owner.onCreate(); owner.onStart(); owner.onResume()
            soundEffects = GhostSoundEffects(service)
            updateViewportMetrics()
            createGhostWindow()
            isVisible = true
            if (wasTucked) { wasTucked = false; brain.triggerMood(GhostMood.POP) }
            AppLogger.i(TAG, "Ghost overlay attached")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed attaching Ghost overlay: ${t.message}", t)
        }
    }

    fun detach() {
        secondary.dismissAll()
        layout.safeRemove(ghostView)
        ghostView = null; ghostParams = null; isVisible = false
        soundEffects?.release(); soundEffects = null
        val owner = lifecycleOwner; lifecycleOwner = null
        owner?.onPause(); owner?.onStop(); owner?.onDestroy()
        AppLogger.i(TAG, "Ghost overlay detached")
    }

    fun applySettings(settings: GhostPetSettings, theme: ThemeMode) {
        petSettings = settings; themeMode = theme
        brain.updateSettings(
            reducedMotion = settings.reducedMotion,
            freeRoaming = settings.freeRoaming,
            keyboardPeekEnabled = settings.keyboardPeekEnabled,
            tucked = settings.tucked,
            ghostHalfHeight = bodySizePx() * 0.5f,
            typingPosXFraction = settings.typingPosXFraction,
            typingPosYFraction = settings.typingPosYFraction,
            typingClearancePx = 110f * layout.density
        )
        when {
            !shouldAttachOverlay(settings.overlayEnabled, settings.tucked) -> {
                wasTucked = settings.overlayEnabled && settings.tucked; detach()
            }
            !isVisible -> attach()
            else -> resizeGhostWindow()
        }
    }

    fun updateObstacles(solid: List<ScreenBox>, busy: List<ScreenBox>, readable: List<ReadableTextBox>) {
        brain.updateObstacles(solid, busy, readable)
    }

    fun updateKeyboardState(visible: Boolean, keyboardTopY: Float, badge: String?, undoAvailable: Boolean) {
        brain.setKeyboardState(visible, keyboardTopY)
        val allowPeek = visible && petSettings.keyboardPeekEnabled && isVisible && !isHiddenForScreenshot
        if (allowPeek) {
            secondary.dismissMenu()
        } else {
            secondary.dismissQuickStrip()
        }
        secondary.updatePeekChip(allowPeek, badge, undoAvailable)
    }

    fun setBusy(busy: Boolean, moodOverride: GhostMood? = null) {
        secondary.setBusy(busy)
        brain.setAssistantMood(if (busy) (moodOverride ?: GhostMood.THINKING) else null)
    }

    fun hideForScreenshot() {
        isHiddenForScreenshot = true
        ghostView?.alpha = 0f
        secondary.setOverlayAlpha(0f)
    }

    fun restoreAfterScreenshot() {
        isHiddenForScreenshot = false
        ghostView?.alpha = 1f
        secondary.setOverlayAlpha(1f)
    }

    fun showAskCard(
        title: String,
        showInput: Boolean,
        loading: Boolean,
        result: String? = null,
        error: String? = null
    ) = secondary.showAskCard(title, showInput, loading, result, error)

    fun updateAskCard(
        loading: Boolean,
        result: String? = null,
        error: String? = null,
        showInput: Boolean = false
    ) = secondary.updateAskCard(loading, result, error, showInput)

    fun dismissAskCard() = secondary.dismissAskCard()

    fun showCircleSearch(bitmap: Bitmap?, nodes: List<AccessibleTextNode>) =
        secondary.showCircleSearch(bitmap, nodes)

    fun updateCircleSearchResult(busy: Boolean, answer: String? = null, error: String? = null) =
        secondary.updateCircleSearchResult(busy, answer, error)

    fun dismissCircleSearch() = secondary.dismissCircleSearch()

    fun updateViewportMetrics() {
        val dm = service.resources.displayMetrics
        val isRtl = service.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        brain.updateViewport(dm.widthPixels.toFloat(), dm.heightPixels.toFloat(), isRtl)
    }

    private fun createGhostWindow() {
        val winPx = ghostWindowPx()
        val params = layout.nonFocusableParams(winPx, winPx).apply {
            x = (snapshot.x - winPx * 0.5f).roundToInt()
            y = (snapshot.y - winPx * 0.5f).roundToInt()
        }
        val view = layout.makeComposeView {
            LaunchedEffect(Unit) {
                var lastNanos = 0L
                while (true) {
                    withFrameNanos { nanos ->
                        val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f)
                        lastNanos = nanos
                        val next = brain.step(dt)
                        snapshot = next
                        drainBrainEvents()
                        positionGhostWindow(next)
                        if (next.mood == GhostMood.BOO && next.moodElapsedSec < 0.08f) {
                            secondary.showThunderPulse(next.thunderPulseId, next.thunderOriginX)
                        }
                    }
                }
            }
            GhostAssistTheme(themeMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (callbacks.isSpeakingOrListening()) callbacks.onStopSpeakingOrListening()
                                    else if (snapshot.keyboardDocked) callbacks.onKeyboardExecute()
                                    else if (secondary.menuVisible) secondary.dismissMenu()
                                    else secondary.showMenu()
                                },
                                onDoubleTap = { brain.triggerNextTrick() },
                                onLongPress = {
                                    if (snapshot.keyboardDocked) {
                                        if (secondary.quickStripVisible) secondary.dismissQuickStrip()
                                        else secondary.showQuickStrip(snapshot.y)
                                    } else {
                                        callbacks.onGhostLongPressVoice()
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    secondary.dismissMenu()
                                    secondary.showTuckZone()
                                    brain.onDragStart(snapshot.x, snapshot.y)
                                },
                                onDrag = { change, drag ->
                                    change.consume()
                                    brain.onDragMove(snapshot.x + drag.x, snapshot.y + drag.y)
                                },
                                onDragEnd = {
                                    val tuck = layout.isInsideTuckZone(snapshot.x, snapshot.y)
                                    secondary.hideTuckZone()
                                    brain.onDragEnd(snapshot.x, snapshot.y)
                                    drainBrainEvents()
                                    if (tuck) callbacks.onTuckChanged(true)
                                },
                                onDragCancel = {
                                    secondary.hideTuckZone()
                                    brain.onDragEnd(snapshot.x, snapshot.y)
                                    drainBrainEvents()
                                }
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
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            rotationZ = snapshot.tiltDeg
                            translationY = snapshot.bob
                        }
                    )
                }
            }
        }
        ghostParams = params
        if (layout.safeAdd(view, params)) ghostView = view
    }

    private fun drainBrainEvents() {
        for (event in brain.drainEvents()) {
            when (event) {
                is GhostBrainEvent.TypingPositionSaved ->
                    callbacks.onTypingPositionChanged(event.xFraction, event.yFraction)
                is GhostBrainEvent.Thunder -> if (snapshot.thunderPulseId > 0L && snapshot.thunderPulseId != lastThunderPulseId) {
                    lastThunderPulseId = snapshot.thunderPulseId
                    soundEffects?.playThunder(petSettings.soundEffectsEnabled)
                }
                else -> Unit
            }
        }
    }

    private fun positionGhostWindow(next: GhostSnapshot) {
        val gView = ghostView ?: return
        val gParams = ghostParams ?: return
        val winPx = ghostWindowPx()
        val tx = (next.x - winPx * 0.5f).roundToInt()
        val ty = (next.y + next.bob - winPx * 0.5f).roundToInt()
        if (gParams.x != tx || gParams.y != ty) {
            gParams.x = tx; gParams.y = ty
            layout.safeUpdate(gView, gParams)
        }
        secondary.positionPeekChip(next.x, next.y, bodySizePx() * 0.5f)
    }

    private fun resizeGhostWindow() {
        val gView = ghostView ?: return
        val gParams = ghostParams ?: return
        val winPx = ghostWindowPx()
        if (gParams.width != winPx || gParams.height != winPx) {
            gParams.width = winPx; gParams.height = winPx
            layout.safeUpdate(gView, gParams)
        }
    }

    private fun bodySizePx(): Float =
        BASE_GHOST_DP * petSettings.sizeScale.coerceIn(0.6f, 1.8f) * layout.density

    private fun ghostWindowPx(): Int =
        (bodySizePx() * WINDOW_CANVAS_SCALE).roundToInt()

    companion object {
        private const val TAG = "GhostOverlayWinMgr"
        private const val BASE_GHOST_DP = 56f
        private const val WINDOW_CANVAS_SCALE = 2.35f

        fun shouldAttachOverlay(overlayEnabled: Boolean, tucked: Boolean): Boolean =
            overlayEnabled && !tucked
    }
}
