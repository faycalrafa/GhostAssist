package com.ghostassist.app.companion.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostassist.app.R
import com.ghostassist.app.companion.GhostThunderEffect
import com.ghostassist.app.companion.input.AccessibleTextNode
import com.ghostassist.app.domain.ThemeMode
import com.ghostassist.app.theme.GhostAssistTheme
import com.ghostassist.app.theme.LocalAppTokens
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Manages secondary overlay windows owned by [GhostOverlayWindowManager]:
 * menu card, keyboard peek chip, quick `:cmd` strip, tuck zone pill, thunder flash,
 * Ask/Summarize result card, and Circle-to-Search overlay.
 */
internal class GhostSecondaryWindows(
    private val service: AccessibilityService,
    private val layout: OverlayWindowLayoutHelper,
    private val callbacks: GhostOverlayWindowManager.Callbacks,
    private val onTriggerTrick: () -> Unit,
    private val getThemeMode: () -> ThemeMode,
    private val getReducedMotion: () -> Boolean
) {
    var menuVisible: Boolean = false
        private set
    var quickStripVisible: Boolean = false
        private set

    private var peekAllowed = false
    private var peekBadge by mutableStateOf<String?>(null)
    private var canUndo by mutableStateOf(false)
    private var peekBusy by mutableStateOf(false)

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

    private var peekView: ComposeView? = null
    private var peekParams: WindowManager.LayoutParams? = null
    private var menuView: ComposeView? = null
    private var tuckView: ComposeView? = null
    private var stripView: ComposeView? = null
    private var askView: ComposeView? = null
    private var thunderView: ComposeView? = null
    private var circleView: ComposeView? = null

    fun setOverlayAlpha(alpha: Float) {
        listOf(peekView, menuView, stripView, tuckView).forEach { it?.alpha = alpha }
    }

    fun setBusy(busy: Boolean) {
        peekBusy = busy
        syncPeekChipWindow()
    }

    fun updatePeekChip(visible: Boolean, badge: String?, undoAvailable: Boolean) {
        peekAllowed = visible
        peekBadge = badge
        canUndo = undoAvailable
        syncPeekChipWindow()
    }

    private fun syncPeekChipWindow() {
        val hasContent = !peekBadge.isNullOrBlank() || canUndo || peekBusy
        if (peekAllowed && hasContent) ensurePeekChipWindow() else removePeekChipWindow()
    }

    fun positionPeekChip(ghostX: Float, ghostY: Float, bodyHalfPx: Float) {
        val pView = peekView ?: return
        val pParams = peekParams ?: return
        val pad = (8f * layout.density).roundToInt()
        val viewportW = service.resources.displayMetrics.widthPixels
        val chipW = pView.width.takeIf { it > 0 } ?: (84f * layout.density).roundToInt()
        val chipH = pView.height.takeIf { it > 0 } ?: (28f * layout.density).roundToInt()
        val maxX = max(pad, viewportW - chipW - pad)
        val px = (ghostX - chipW * 0.5f).roundToInt().coerceIn(pad, maxX)
        val py = (ghostY - bodyHalfPx - chipH - 8f * layout.density).roundToInt().coerceAtLeast(pad)
        if (pParams.x != px || pParams.y != py) {
            pParams.x = px
            pParams.y = py
            layout.safeUpdate(pView, pParams)
        }
    }

    fun showMenu() {
        if (menuView != null) return
        val params = layout.dismissablePopupParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            focusable = false
        ).apply { gravity = Gravity.CENTER }
        val view = layout.makeDismissableComposeView(onOutsideTouch = ::dismissMenu) {
            GhostAssistTheme(getThemeMode()) {
                GhostOverlayMenuCard(
                    onSummarizeScreen = { dismissMenu(); callbacks.onSummarizeScreen() },
                    onCircleSearch = { dismissMenu(); callbacks.onCircleSearch() },
                    onTrick = { dismissMenu(); onTriggerTrick() },
                    onTuck = { dismissMenu(); callbacks.onTuckChanged(true) },
                    onDismiss = ::dismissMenu
                )
            }
        }
        if (layout.safeAdd(view, params)) {
            menuView = view
            menuVisible = true
        }
    }

    fun dismissMenu() {
        layout.safeRemove(menuView)
        menuView = null
        menuVisible = false
    }

    fun showQuickStrip(ghostY: Float) {
        if (stripView != null) return
        val params = layout.dismissablePopupParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            focusable = false
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (ghostY - 72f * layout.density).roundToInt()
                .coerceAtLeast((48f * layout.density).roundToInt())
        }
        val view = layout.makeDismissableComposeView(onOutsideTouch = ::dismissQuickStrip) {
            GhostAssistTheme(getThemeMode()) {
                GhostQuickCommandStrip(
                    canUndo = canUndo,
                    onSelectCommand = { callbacks.onKeyboardQuickCommand(it) },
                    onUndo = { callbacks.onKeyboardUndo() },
                    onDismiss = ::dismissQuickStrip
                )
            }
        }
        if (layout.safeAdd(view, params)) {
            stripView = view
            quickStripVisible = true
        }
    }

    fun dismissQuickStrip() {
        layout.safeRemove(stripView)
        stripView = null
        quickStripVisible = false
    }

    fun showTuckZone() {
        if (tuckView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (36f * layout.density).roundToInt()
        }
        val view = layout.makeComposeView {
            GhostAssistTheme(getThemeMode()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, LocalAppTokens.current.hairline)
                ) {
                    Text(
                        text = stringResource(R.string.overlay_tuck_zone),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }
        if (layout.safeAdd(view, params)) tuckView = view
    }

    fun hideTuckZone() {
        layout.safeRemove(tuckView)
        tuckView = null
    }

    fun showThunderPulse(pulseId: Long, originX: Float) {
        if (getReducedMotion() || thunderView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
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

    fun showAskCard(
        title: String,
        showInput: Boolean,
        loading: Boolean,
        result: String? = null,
        error: String? = null
    ) {
        dismissMenu()
        askTitle = title; askShowInput = showInput; askLoading = loading
        askResult = result; askError = error
        if (askView != null) return
        val params = layout.dismissablePopupParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            focusable = showInput
        ).apply { gravity = Gravity.CENTER }
        val view = layout.makeDismissableComposeView(onOutsideTouch = ::dismissAskCard) {
            GhostAssistTheme(getThemeMode()) {
                GhostAskResultCard(
                    title = askTitle, resultText = askResult, errorText = askError,
                    isLoading = askLoading, showInput = askShowInput,
                    onSubmitQuestion = { callbacks.onAskGhostSubmit(it) },
                    onCopyResult = { callbacks.onCopyText(it) },
                    onDismiss = ::dismissAskCard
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
            GhostAssistTheme(getThemeMode()) {
                CircleSearchOverlay(
                    screenshot = circleBitmap, textNodes = circleNodes,
                    answerText = circleAnswer, errorText = circleError, isBusy = circleBusy,
                    onAction = { action, sel -> callbacks.onCircleSearchAction(action, sel) },
                    onDismiss = ::dismissCircleSearch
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

    fun removePeekChipWindow() {
        layout.safeRemove(peekView)
        peekView = null
        peekParams = null
    }

    fun dismissAll() {
        dismissMenu()
        removePeekChipWindow()
        dismissQuickStrip()
        hideTuckZone()
        dismissAskCard()
        dismissCircleSearch()
        layout.safeRemove(thunderView)
        thunderView = null
    }

    private fun ensurePeekChipWindow() {
        if (peekView != null) return
        val params = layout.nonFocusableParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        val view = layout.makeComposeView {
            GhostAssistTheme(getThemeMode()) {
                GhostKeyboardPeekChip(
                    badgeText = peekBadge,
                    canUndo = canUndo,
                    isBusy = peekBusy,
                    onExecute = { callbacks.onKeyboardExecute() },
                    onUndo = { callbacks.onKeyboardUndo() }
                )
            }
        }
        peekParams = params
        if (layout.safeAdd(view, params)) peekView = view
    }
}
