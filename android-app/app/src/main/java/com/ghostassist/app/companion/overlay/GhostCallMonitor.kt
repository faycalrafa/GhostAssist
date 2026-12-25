package com.ghostassist.app.companion.overlay

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.ghostassist.app.util.AppLogger
import java.util.concurrent.Executor

/**
 * Monitors Android [AudioManager] call mode without requiring READ_PHONE_STATE.
 * Uses [AudioManager.addOnModeChangedListener] on API 31+ and a 1500ms main-thread poll on API 26–30.
 */
class GhostCallMonitor(context: Context) {
    private val audioManager: AudioManager? = try {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed obtaining AudioManager: ${t.message}", t)
        null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { runnable -> mainHandler.post(runnable) }
    private var lastInCall: Boolean? = null
    private var listenerCallback: ((Boolean) -> Unit)? = null
    private var api31Listener: Any? = null
    private var started = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!started) return
            try {
                emit(isInCallMode(audioManager?.mode ?: AudioManager.MODE_NORMAL))
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Call mode poll failed: ${t.message}", t)
            }
            mainHandler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    fun start(onChanged: (Boolean) -> Unit) {
        if (started) return
        started = true
        listenerCallback = onChanged
        try {
            emit(isInCallMode(audioManager?.mode ?: AudioManager.MODE_NORMAL))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registerApi31Listener()
            } else {
                mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed starting GhostCallMonitor: ${t.message}", t)
        }
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            mainHandler.removeCallbacks(pollRunnable)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                unregisterApi31Listener()
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed stopping GhostCallMonitor: ${t.message}", t)
        } finally {
            api31Listener = null
            listenerCallback = null
            lastInCall = null
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerApi31Listener() {
        val manager = audioManager ?: return
        val listener = AudioManager.OnModeChangedListener { mode ->
            try {
                emit(isInCallMode(mode))
            } catch (t: Throwable) {
                AppLogger.w(TAG, "OnModeChangedListener failed: ${t.message}", t)
            }
        }
        api31Listener = listener
        manager.addOnModeChangedListener(mainExecutor, listener)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun unregisterApi31Listener() {
        val manager = audioManager ?: return
        val listener = api31Listener as? AudioManager.OnModeChangedListener ?: return
        manager.removeOnModeChangedListener(listener)
    }

    private fun emit(inCall: Boolean) {
        if (lastInCall == inCall) return
        lastInCall = inCall
        listenerCallback?.invoke(inCall)
    }

    companion object {
        private const val TAG = "GhostCallMonitor"
        private const val POLL_INTERVAL_MS = 1500L

        fun isInCallMode(mode: Int): Boolean =
            mode == AudioManager.MODE_RINGTONE ||
                mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION
    }
}
