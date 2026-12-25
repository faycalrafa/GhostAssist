package com.ghostassist.app.llm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ghostassist.app.MainActivity
import com.ghostassist.app.R
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * Keeps on-device LLM engines warm in memory and exposes the shared [LlmSessionFactory].
 */
class LlmForegroundService : Service() {

    private val TAG = "LlmForegroundService"
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val binder = LocalBinder()

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var engineCoordinator: EngineCoordinator
    private var wakeLock: PowerManager.WakeLock? = null

    inner class LocalBinder : Binder() {
        fun getService(): LlmForegroundService = this@LlmForegroundService
        fun getCoordinator(): EngineCoordinator = engineCoordinator
        fun getActiveEngine(): LlmEngine = engineCoordinator.resolveActiveEngine()
        fun getSessionFactory(): LlmSessionFactory = engineCoordinator.sessionFactory
    }

    override fun onCreate() {
        super.onCreate()
        AppLogger.i(TAG, "LlmForegroundService onCreate")
        settingsRepository = SettingsRepository.getInstance(applicationContext)
        engineCoordinator = EngineCoordinator.getInstance(applicationContext)

        acquireWakeLock()
        createNotificationChannel()
        safeStartForeground("Initializing GhostAssist LLM Engine...")

        settingsRepository.settings.onEach { settings ->
            try {
                val modelPath = settings.activeLocalModelPath
                when (settings.selectedEngine) {
                    EngineType.LLAMA_CPP -> {
                        val llama = LlamaCppEngineManager.getInstance(applicationContext)
                        if (!modelPath.isNullOrBlank() && !llama.isLoaded()) {
                            serviceScope.launch {
                                llama.initialize(
                                    modelPath = modelPath,
                                    mmprojPath = settings.activeMmprojPath,
                                    preferredAccelerator = settings.preferredAccelerator
                                )
                            }
                        }
                        updateNotification("GhostAssist Engine • llama.cpp")
                    }
                    EngineType.LITERT_LM -> {
                        val liteRt = LiteRtLmEngineManager.getInstance(applicationContext)
                        if (!modelPath.isNullOrBlank() && !liteRt.isLoaded()) {
                            serviceScope.launch {
                                liteRt.initialize(
                                    modelPath = modelPath,
                                    preferredAccelerator = settings.preferredAccelerator
                                )
                            }
                        }
                        updateNotification("GhostAssist Engine • LiteRT-LM")
                    }
                    EngineType.CLOUD_OPENAI -> {
                        val preset = settingsRepository.getActivePreset(settings)
                        if (preset != null) {
                            engineCoordinator.cloudEngine.updateConfig(preset.baseUrl, preset.apiKey, preset.modelId)
                        }
                        updateNotification("GhostAssist Engine • Cloud API")
                    }
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Error handling settings update: ${t.message}", t)
            }
        }.launchIn(serviceScope)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLogger.i(TAG, "LlmForegroundService onStartCommand action=${intent?.action}")
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        super.onDestroy()
        AppLogger.i(TAG, "LlmForegroundService onDestroy")
        serviceScope.launch {
            try {
                engineCoordinator.offloadAll()
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Error offloading engines on destroy: ${t.message}", t)
            }
        }
        serviceScope.cancel()
        releaseWakeLock()
    }

    private fun acquireWakeLock() {
        try {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GhostAssist:LlmWakeLock").apply {
                acquire(10 * 60 * 1000L)
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed acquiring wake lock: ${t.message}", t)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed releasing wake lock: ${t.message}", t)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GhostAssist Background LLM Engine",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the local on-device LLM warm in memory."
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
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
            .setContentTitle("GhostAssist")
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
                val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed starting foreground service: ${t.message}", t)
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        AppLogger.w(TAG, "Foreground service timeout (type=$fgsType, startId=$startId). Stopping.")
        stopSelf(startId)
    }

    private fun updateNotification(statusText: String) {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(statusText))
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed updating notification: ${t.message}", t)
        }
    }

    companion object {
        const val CHANNEL_ID = "ghostassist_llm_channel"
        const val NOTIFICATION_ID = 2001

        fun startService(context: Context) {
            try {
                val intent = Intent(context, LlmForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                AppLogger.e("LlmForegroundService", "startService failed: ${t.message}", t)
            }
        }

        fun stopService(context: Context) {
            try {
                context.stopService(Intent(context, LlmForegroundService::class.java))
            } catch (t: Throwable) {
                AppLogger.e("LlmForegroundService", "stopService failed: ${t.message}", t)
            }
        }
    }
}
