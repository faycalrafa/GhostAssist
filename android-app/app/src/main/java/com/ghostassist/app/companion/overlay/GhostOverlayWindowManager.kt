package com.ghostassist.app.companion.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostassist.app.R
import com.ghostassist.app.companion.Box as ScreenBox
import com.ghostassist.app.companion.GhostCompanionBrain
import com.ghostassist.app.companion.GhostSnapshot
import com.ghostassist.app.companion.GhostThunderEffect
import com.ghostassist.app.companion.GhostVectorCanvas
import com.ghostassist.app.companion.ReadableTextBox
import com.ghostassist.app.companion.input.AccessibleTextNode
import com.ghostassist.app.domain.CircleSearchAction
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.domain.GhostPetSettings
import com.ghostassist.app.domain.ThemeMode
import com.ghostassist.app.theme.GhostAssistTheme
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Manages the system-wide Accessibility overlay windows for the living Ghost Companion:
 * snug draggable Ghost (`FLAG_NOT_FOCUSABLE`), Keyboard Peek chip & quick `:cmd` strip,
 * Exploring Mode menu card, tuck zone pill, Thunder flash, Ask card, and Circle or Search.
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
        fun onCircleSearchAction(action: CircleSearchAction, selection: CircleSearchSelection)
    }

    private val lifecycleOwner = ServiceLifecycleOwner()
    private val layout = OverlayWindowLayoutHelper(service, lifecycleOwner)

    private var themeMode by mutableStateOf(ThemeMode.DARK)
    private var petSettings by mutableStateOf(GhostPetSettings())
    private var snapshot by mutableStateOf(brain.step(0f))
    private var isVisible = false
    private var isHiddenForScreenshot = false
    private var menuVisible = false
    private var quickStripVisible = false

    private var peekBadge by mutableStateOf<String?>(null)
    private var canUndo by mutableStateOf(false)
    private var isBusy by mutableStateOf(false)

    private var askTitle by mutableStateOf("")
    private var askResult by mutableStateOf<String?>(null)
    private var askError by mutableStateOf<String?>(null)
    private var askLoading by mutableStateOf(false)
    private var askShowInput by mutableStateOf(false)

    private var circleBitmap by mutableStateOf<Bitmap?>(null)
    private var circleNodes by mutableStateOf<List<AccessibleTextNode>>(emptyList())
    private var circleAnswer by mutableStateOf<String?>(null)
    private var circleError by mutableStateOf<String?>(null)
    private var circleBusy by mutableStateOf(false)

    private var ghostView: ComposeView? = null
    private var ghostParams: WindowManager.LayoutParams? = null
    private var peekView: ComposeView? = null
    private var peekParams: WindowManager.LayoutParams? = null
    private var menuView: ComposeView? = null
    private var tuckView: ComposeView? = null
    private var stripView: ComposeView? = null
    private var askView: ComposeView? = null
    private var thunderView: ComposeView? = null
    private var circleView: ComposeView? = null

    fun attach() {
        if (isVisible) return
        try {
            lifecycleOwner.onCreate(); lifecycleOwner.onStart(); lifecycleOwner.onResume()
            updateViewportMetrics()
            createGhostWindow()
            isVisible = true
            AppLogger.i(TAG, "Ghost overlay attached")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed attaching Ghost overlay: ${t.message}", t)
        }
    }

    fun detach() {
        dismissSecondaryWindows()
        layout.safeRemove(ghostView)
        ghostView = null; ghostParams = null; isVisible = false
        lifecycleOwner.onPause(); lifecycleOwner.onStop(); lifecycleOwner.onDestroy()
        AppLogger.i(TAG, "Ghost overlay detached")
    }

    fun applySettings(settings: GhostPetSettings, theme: ThemeMode) {
        petSettings = settings
        themeMode = theme
        val halfPx = (BASE_GHOST_DP * settings.sizeScale * layout.density) * 0.5f
        brain.updateSettings(
            reducedMotion = settings.reducedMotion,
            freeRoaming = settings.freeRoaming,
            keyboardPeekEnabled = settings.keyboardPeekEnabled,
            tucked = settings.tucked,
            ghostHalfHeight = halfPx
        )
        when {
            !settings.overlayEnabled -> detach()
            !isVisible -> attach()
            else -> resizeGhostWindow()
        }
    }

    fun updateObstacles(solid: List<ScreenBox>, busy: List<ScreenBox>, readable: List<ReadableTextBox>) {
        brain.updateObstacles(solid, busy, readable)
    }

    fun updateKeyboardState(visible: Boolean, keyboardTopY: Float, badge: String?, undoAvailable: Boolean) {
        peekBadge = badge
        canUndo = undoAvailable
        brain.setKeyboardState(visible, keyboardTopY)
        if (visible && petSettings.keyboardPeekEnabled && isVisible && !isHiddenForScreenshot) {
            dismissMenu()
            ensurePeekChipWindow()
        } else {
            removePeekChipWindow()
            dismissQuickStrip()
        }
    }

    fun setBusy(busy: Boolean, moodOverride: GhostMood? = null) {
        isBusy = busy
        brain.setAssistantMood(if (busy) (moodOverride ?: GhostMood.THINKING) else null)
    }

    fun hideForScreenshot() {
        isHiddenForScreenshot = true
        setOverlayAlpha(0f)
    }

    fun restoreAfterScreenshot() {
        isHiddenForScreenshot = false
        setOverlayAlpha(1f)
    }

    private fun setOverlayAlpha(alpha: Float) {
        listOf(ghostView, peekView, menuView, stripView, tuckView).forEach { it?.alpha = alpha }
    }

    fun showAskCard(title: String, showInput: Boolean, loading: Boolean, result: String? = null, error: String? = null) {
        dismissMenu()
        askTitle = title; askShowInput = showInput; askLoading = loading
        askResult = result; askError = error
        if (askView != null) return
        val params = layout.baseParams(
            width = WindowManager.LayoutParams.MATCH_PARENT,
            height = WindowManager.LayoutParams.WRAP_CONTENT,
            focusable = showInput
        ).apply { gravity = Gravity.CENTER }
        val view = layout.makeComposeView {
            GhostAssistTheme(themeMode) {
                GhostAskResultCard(
                    title = askTitle, resultText = askResult, errorText = askError,
                    isLoading = askLoading, showInput = askShowInput,
                    onSubmitQuestion = { callbacks.onAskGhostSubmit(it) },
                    onCopyResult = { callbacks.onCopyText(it) },
                    onDismiss = { dismissAskCard() }
                )
            }
        }
        if (layout.safeAdd(view, params)) askView = view
    }

    fun updateAskCard(loading: Boolean, result: String? = null, error: String? = null, showInput: Boolean = false) {
        askLoading = loading; askResult = result; askError = error; askShowInput = showInput
    }

    fun dismissAskCard() {
        layout.safeRemove(askView)
        askView = null
    }

    fun showCircleSearch(bitmap: Bitmap?, nodes: List<AccessibleTextNode>) {
        dismissMenu(); dismissAskCard()
        circleBitmap = bitmap; circleNodes = nodes
        circleAnswer = null; circleError = null; circleBusy = false
        if (circleView != null) return
        val params = layout.baseParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            focusable = true
        )
        val view = layout.makeComposeView {
            GhostAssistTheme(themeMode) {
                CircleSearchOverlay(
                    screenshot = circleBitmap, textNodes = circleNodes,
                    answerText = circleAnswer, errorText = circleError, isBusy = circleBusy,
                    onAction = { action, sel -> callbacks.onCircleSearchAction(action, sel) },
                    onDismiss = { dismissCircleSearch() }
                )
            }
        }
        if (layout.safeAdd(view, params)) circleView = view
    }

    fun updateCircleSearchResult(busy: Boolean, answer: String? = null, error: String? = null) {
        circleBusy = busy; circleAnswer = answer; circleError = error
    }

    fun dismissCircleSearch() {
        layout.safeRemove(circleView)
        circleView = null
        circleBitmap?.let { if (!it.isRecycled) it.recycle() }
        circleBitmap = null; circleNodes = emptyList()
    }

    fun updateViewportMetrics() {
        val dm = service.resources.displayMetrics
        val isRtl = service.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        brain.updateViewport(dm.widthPixels.toFloat(), dm.heightPixels.toFloat(), isRtl)
    }

    private fun createGhostWindow() {
        val sizePx = ghostSizePx()
        val params = layout.nonFocusableParams(sizePx, sizePx).apply {
            x = (snapshot.x - sizePx * 0.5f).roundToInt()
            y = (snapshot.y - sizePx * 0.5f).roundToInt()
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
                        positionGhostWindow(next)
                        if (next.mood == GhostMood.BOO && next.moodElapsedSec < 0.08f) {
                            showThunderPulse(next.thunderPulseId, next.thunderOriginX)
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
                                    if (snapshot.keyboardDocked) callbacks.onKeyboardExecute()
                                    else if (menuVisible) dismissMenu() else showMenu()
                                },
                                onDoubleTap = { brain.triggerNextTrick() },
                                onLongPress = {
                                    if (snapshot.keyboardDocked) {
                                        if (quickStripVisible) dismissQuickStrip() else showQuickStrip()
                                    } else {
                                        brain.triggerNextTrick()
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    dismissMenu(); showTuckZone()
                                    brain.onDragStart(snapshot.x, snapshot.y)
                                },
                                onDrag = { change, drag ->
                                    change.consume()
                                    brain.onDragMove(snapshot.x + drag.x, snapshot.y + drag.y)
                                },
                                onDragEnd = {
                                    val tuck = layout.isInsideTuckZone(snapshot.x, snapshot.y)
                                    hideTuckZone()
                                    brain.onDragEnd(snapshot.x, snapshot.y)
                                    if (tuck) callbacks.onTuckChanged(true)
                                },
                                onDragCancel = {
                                    hideTuckZone()
                                    brain.onDragEnd(snapshot.x, snapshot.y)
                                }
                            )
                        }
                ) {
                    GhostVectorCanvas(
                        mood = snapshot.mood, timeSec = snapshot.timeSec,
                        moodElapsedSec = snapshot.moodElapsedSec, waveAmp = snapshot.waveAmp,
                        gazeX = snapshot.gazeX, gazeY = snapshot.gazeY,
                        workProgress = snapshot.workProgress,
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

    private fun showMenu() {
        if (menuView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.CENTER }
        val view = layout.makeComposeView {
            GhostAssistTheme(themeMode) {
                GhostOverlayMenuCard(
                    onSummarizeScreen = { dismissMenu(); callbacks.onSummarizeScreen() },
                    onCircleSearch = { dismissMenu(); callbacks.onCircleSearch() },
                    onAskGhost = { showAskCard(service.getString(R.string.overlay_ask_ghost), true, false) },
                    onRunIcmFactory = { dismissMenu(); callbacks.onRunIcmFactory() },
                    onTrick = { dismissMenu(); brain.triggerNextTrick() },
                    onTuck = { dismissMenu(); callbacks.onTuckChanged(true) },
                    onDismiss = { dismissMenu() }
                )
            }
        }
        if (layout.safeAdd(view, params)) { menuView = view; menuVisible = true }
    }

    private fun dismissMenu() { layout.safeRemove(menuView); menuView = null; menuVisible = false }

    private fun ensurePeekChipWindow() {
        if (peekView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT
        )
        val view = layout.makeComposeView {
            GhostAssistTheme(themeMode) {
                GhostKeyboardPeekChip(
                    badgeText = peekBadge, canUndo = canUndo, isBusy = isBusy,
                    onExecute = { callbacks.onKeyboardExecute() },
                    onUndo = { callbacks.onKeyboardUndo() }
                )
            }
        }
        peekParams = params
        if (layout.safeAdd(view, params)) peekView = view
    }

    private fun removePeekChipWindow() {
        layout.safeRemove(peekView); peekView = null; peekParams = null
    }

    private fun showQuickStrip() {
        if (stripView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (snapshot.y - 72f * layout.density).roundToInt().coerceAtLeast((48f * layout.density).roundToInt())
        }
        val view = layout.makeComposeView {
            GhostAssistTheme(themeMode) {
                GhostQuickCommandStrip(
                    canUndo = canUndo,
                    onSelectCommand = { callbacks.onKeyboardQuickCommand(it) },
                    onUndo = { callbacks.onKeyboardUndo() },
                    onDismiss = { dismissQuickStrip() }
                )
            }
        }
        if (layout.safeAdd(view, params)) { stripView = view; quickStripVisible = true }
    }

    private fun dismissQuickStrip() {
        layout.safeRemove(stripView); stripView = null; quickStripVisible = false
    }

    private fun showTuckZone() {
        if (tuckView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (36f * layout.density).roundToInt() }
        val view = layout.makeComposeView {
            GhostAssistTheme(themeMode) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, LocalAppTokens.current.hairline)
                ) {
                    Text(
                        text = stringResource(R.string.overlay_tuck_zone),
                        fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
        if (layout.safeAdd(view, params)) tuckView = view
    }

    private fun hideTuckZone() { layout.safeRemove(tuckView); tuckView = null }

    private fun showThunderPulse(pulseId: Long, originX: Float) {
        if (petSettings.reducedMotion || thunderView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT
        ).apply { flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE }
        val view = layout.makeComposeView {
            GhostThunderEffect(pulseId = pulseId, originX = originX, reducedMotion = false)
            LaunchedEffect(pulseId) {
                delay(520L)
                layout.safeRemove(thunderView)
                thunderView = null
            }
        }
        if (layout.safeAdd(view, params)) thunderView = view
    }

    private fun positionGhostWindow(next: GhostSnapshot) {
        val gView = ghostView ?: return
        val gParams = ghostParams ?: return
        val sizePx = ghostSizePx()
        val tx = (next.x - sizePx * 0.5f).roundToInt()
        val ty = (next.y + next.bob - sizePx * 0.5f).roundToInt()
        if (gParams.x != tx || gParams.y != ty) {
            gParams.x = tx; gParams.y = ty
            layout.safeUpdate(gView, gParams)
        }
        val pView = peekView ?: return
        val pParams = peekParams ?: return
        val px = if (brain.isRtl) (next.x + sizePx * 0.6f).roundToInt()
        else (next.x - sizePx * 1.9f).roundToInt().coerceAtLeast(8)
        val py = (next.y - 18f * layout.density).roundToInt().coerceAtLeast(8)
        if (pParams.x != px || pParams.y != py) {
            pParams.x = px; pParams.y = py
            layout.safeUpdate(pView, pParams)
        }
    }

    private fun resizeGhostWindow() {
        val gView = ghostView ?: return
        val gParams = ghostParams ?: return
        val sizePx = ghostSizePx()
        if (gParams.width != sizePx || gParams.height != sizePx) {
            gParams.width = sizePx; gParams.height = sizePx
            layout.safeUpdate(gView, gParams)
        }
    }

    private fun ghostSizePx(): Int =
        (BASE_GHOST_DP * petSettings.sizeScale.coerceIn(0.6f, 1.8f) * layout.density).roundToInt()

    private fun dismissSecondaryWindows() {
        dismissMenu(); removePeekChipWindow(); dismissQuickStrip()
        hideTuckZone(); dismissAskCard(); dismissCircleSearch()
        layout.safeRemove(thunderView); thunderView = null
    }

    companion object {
        private const val TAG = "GhostOverlayWinMgr"
        private const val BASE_GHOST_DP = 56f
    }
}
