package com.ghostassist.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * Thread-safe helper for system clipboard reads and writes with an in-memory cache
 * to mitigate Android 10+ background clipboard restrictions.
 */
object ClipboardHelper {

    private const val TAG = "ClipboardHelper"
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastCopiedText: String? = null

    @Volatile
    private var lastCopiedTimestamp: Long = 0L

    fun copyText(
        context: Context,
        text: String,
        label: String = "GhostAssist",
        showToast: Boolean = false,
        toastMessage: String = "Copied"
    ): Boolean {
        if (text.isBlank()) return false
        val appContext = context.applicationContext
        return try {
            lastCopiedText = text
            lastCopiedTimestamp = System.currentTimeMillis()
            mainHandler.post {
                try {
                    val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText(label, text))
                        if (showToast) {
                            Toast.makeText(appContext, toastMessage, Toast.LENGTH_SHORT).show()
                        }
                        AppLogger.i(TAG, "Copied ${text.length} chars to clipboard (label='$label')")
                    } else {
                        AppLogger.w(TAG, "ClipboardManager service unavailable")
                    }
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Failed setting primary clip on UI thread: ${t.message}", t)
                }
            }
            true
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed in copyText dispatch: ${t.message}", t)
            false
        }
    }

    fun getRecentClipboardText(context: Context? = null, maxAgeMs: Long = 90_000L): String? {
        val now = System.currentTimeMillis()
        val cached = lastCopiedText
        if (!cached.isNullOrBlank() && (now - lastCopiedTimestamp) in 0L..maxAgeMs) {
            return cached
        }
        val nonNullContext = context ?: return cached
        return try {
            val cm = nonNullContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return cached
            val clipTimestamp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                cm.primaryClipDescription?.timestamp ?: 0L
            } else {
                0L
            }
            val effectiveTimestamp = maxOf(lastCopiedTimestamp, clipTimestamp)
            if (effectiveTimestamp > 0L && (now - effectiveTimestamp) in 0L..maxAgeMs) {
                val clip = cm.primaryClip
                val text = if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0)?.text?.toString()
                } else {
                    null
                }
                if (!text.isNullOrBlank()) {
                    lastCopiedText = text
                    lastCopiedTimestamp = now
                    text
                } else {
                    cached
                }
            } else {
                cached
            }
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Background primaryClip read restricted by OS: ${t.message}", t)
            cached
        }
    }

    fun clearClipboard(context: Context): Boolean {
        lastCopiedText = null
        lastCopiedTimestamp = 0L
        val appContext = context.applicationContext
        return try {
            mainHandler.post {
                try {
                    val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("", ""))
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Failed clearing primary clip on UI thread: ${t.message}", t)
                }
            }
            true
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed dispatching clearClipboard: ${t.message}", t)
            false
        }
    }

    fun recordExternalCopy(text: String) {
        if (text.isNotBlank()) {
            lastCopiedText = text
            lastCopiedTimestamp = System.currentTimeMillis()
            AppLogger.d(TAG, "Recorded external copy event: length=${text.length}")
        }
    }
}
