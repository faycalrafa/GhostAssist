package com.ghostassist.app.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ghostassist.app.MainActivity
import com.ghostassist.app.R
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.PermissionUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Foreground service hosting the optional offline Sherpa-ONNX [WakeWordSpotter]
 * with `foregroundServiceType="microphone"`.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var wakeWordSpotter: WakeWordSpotter? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLogger.i(TAG, "WakeWordForegroundService onCreate")

        try {
            instance = this
            if (!PermissionUtils.hasRecordAudioPermission(this)) {
                AppLogger.w(TAG, "RECORD_AUDIO permission missing; stopping WakeWordForegroundService.")
                stopSelf()
                return
            }

            createNotificationChannel()
            safeStartForeground("Initializing GhostAssist wake word...")

            val spotter = WakeWordSpotter(this)
            wakeWordSpotter = spotter
            val started = spotter.start()
            if (!started) {
                AppLogger.e(TAG, "WakeWordSpotter failed to start. Stopping service.")
                updateNotification("Wake-word detection unavailable (see Dev Logs)")
                stopSelf()
                return
            }

            updateNotification("Listening offline for wake word")

            VoiceCommandManager.isDictating.onEach { isDictating ->
                val status = if (isDictating) {
                    "Listening for voice command..."
                } else {
                    "Listening offline for wake word"
                }
                updateNotification(status)
            }.launchIn(serviceScope)
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Fatal failure in WakeWordForegroundService onCreate: ${t.message}", t)
            try {
                updateNotification("Wake-word error (see Dev Logs)")
            } catch (notifyErr: Throwable) {
                AppLogger.w(TAG, "Failed posting error notification: ${notifyErr.message}", notifyErr)
            }
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLogger.d(TAG, "onStartCommand received (flags=$flags, startId=$startId)")
        return try {
            if (!PermissionUtils.hasRecordAudioPermission(this)) {
                AppLogger.w(TAG, "RECORD_AUDIO missing onStartCommand; stopping service.")
                stopSelf()
                START_NOT_STICKY
            } else {
                START_STICKY
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error in onStartCommand: ${t.message}", t)
            START_NOT_STICKY
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GhostAssist Wake-Word Detection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps optional offline wake-word detection active."
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("GhostAssist Voice Trigger")
            .setContentText(statusText)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun safeStartForeground(statusText: String) {
        try {
            val notification = buildNotification(statusText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            AppLogger.i(TAG, "Wake-word foreground service started.")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed starting wake-word foreground service: ${t.message}", t)
        }
    }

    private fun updateNotification(statusText: String) {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, buildNotification(statusText))
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed updating wake-word notification: ${t.message}", t)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.i(TAG, "WakeWordForegroundService onDestroy: releasing spotter.")
        if (instance == this) {
            instance = null
        }
        try {
            serviceScope.cancel()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Error cancelling serviceScope in onDestroy: ${t.message}", t)
        }
        try {
            wakeWordSpotter?.release()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Error releasing wakeWordSpotter in onDestroy: ${t.message}", t)
        }
        wakeWordSpotter = null
    }

    companion object {
        private const val TAG = "WakeWordFgsService"
        const val CHANNEL_ID = "ghostassist_wakeword_channel"
        const val NOTIFICATION_ID = 2002

        @Volatile
        private var instance: WakeWordForegroundService? = null

        fun getInstance(): WakeWordForegroundService? = instance

        fun pauseListening() {
            instance?.wakeWordSpotter?.pauseListening()
        }

        fun resumeListening() {
            instance?.wakeWordSpotter?.resumeListening()
        }

        fun startService(context: Context) {
            try {
                val intent = Intent(context, WakeWordForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                AppLogger.d(TAG, "Dispatched startService intent.")
            } catch (t: Throwable) {
                AppLogger.e(TAG, "startService failed: ${t.message}", t)
            }
        }

        fun stopService(context: Context) {
            try {
                val intent = Intent(context, WakeWordForegroundService::class.java)
                context.stopService(intent)
                AppLogger.d(TAG, "Dispatched stopService intent.")
            } catch (t: Throwable) {
                AppLogger.e(TAG, "stopService failed: ${t.message}", t)
            }
        }
    }
}
