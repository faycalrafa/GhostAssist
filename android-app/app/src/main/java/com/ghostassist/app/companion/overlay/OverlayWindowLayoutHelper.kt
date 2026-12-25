package com.ghostassist.app.companion.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import com.ghostassist.app.util.AppLogger

/**
 * Low-level `WindowManager` layout, params, and safe add/update/remove helper for
 * GhostAssist system-wide Accessibility overlay windows.
 */
internal class OverlayWindowLayoutHelper(
    private val service: AccessibilityService,
    private val lifecycleProvider: () -> ServiceLifecycleOwner?
) {
    val windowManager: WindowManager =
        service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    val density: Float
        get() = service.resources.displayMetrics.density

    fun nonFocusableParams(width: Int, height: Int): WindowManager.LayoutParams =
        baseParams(width, height, focusable = false)

    fun baseParams(width: Int, height: Int, focusable: Boolean): WindowManager.LayoutParams {
        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        val flags = if (focusable) {
            baseFlags
        } else {
            baseFlags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    fun dismissablePopupParams(width: Int, height: Int, focusable: Boolean): WindowManager.LayoutParams =
        baseParams(width, height, focusable).apply {
            flags = flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }

    fun makeComposeView(content: @Composable () -> Unit): ComposeView =
        ComposeView(service).apply {
            lifecycleProvider()?.attachTo(this)
            setContent(content)
        }

    fun makeDismissableComposeView(
        onOutsideTouch: () -> Unit,
        content: @Composable () -> Unit
    ): ComposeView = makeComposeView(content).apply {
        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                onOutsideTouch()
            }
            false
        }
    }

    fun isInsideTuckZone(x: Float, y: Float): Boolean {
        val h = service.resources.displayMetrics.heightPixels.toFloat()
        val w = service.resources.displayMetrics.widthPixels.toFloat()
        return y > h - 130f * density && x in (w * 0.2f)..(w * 0.8f)
    }

    fun safeAdd(view: ComposeView, params: WindowManager.LayoutParams): Boolean = try {
        windowManager.addView(view, params)
        true
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Failed adding overlay window: ${t.message}", t)
        false
    }

    fun safeUpdate(view: ComposeView, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed updating overlay layout: ${t.message}", t)
        }
    }

    fun safeRemove(view: ComposeView?) {
        if (view == null) return
        try {
            windowManager.removeView(view)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed removing overlay window: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "OverlayLayoutHelper"
    }
}
