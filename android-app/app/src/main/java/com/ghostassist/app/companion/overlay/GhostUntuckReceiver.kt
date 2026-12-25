package com.ghostassist.app.companion.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles taps on the persistent tucked-Ghost notification to clear the temporary tuck flag
 * and immediately re-attach the living overlay.
 */
class GhostUntuckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_UNTUCK_GHOST) return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                SettingsRepository.getInstance(appContext).updateGhostPet { it.copy(tucked = false) }
                GhostTuckNotificationHelper.cancel(appContext)
                withContext(Dispatchers.Main) {
                    GhostAccessibilityService.instance?.untuckNow()
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed handling untuck broadcast: ${t.message}", t)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UNTUCK_GHOST = "com.ghostassist.app.ACTION_UNTUCK_GHOST"
        private const val TAG = "GhostUntuckReceiver"
    }
}
