package com.ghostassist.app.companion.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ghostassist.app.R
import com.ghostassist.app.util.AppLogger

/**
 * Posts and clears the persistent low-priority notification shown while the Ghost Companion
 * is temporarily tucked so a single tap brings it back without opening Settings.
 */
object GhostTuckNotificationHelper {
    const val CHANNEL_ID = "ghost_tucked"
    const val NOTIFICATION_ID = 4109
    private const val TAG = "GhostTuckNotif"

    fun show(context: Context) {
        val nm = try {
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed acquiring NotificationManager: ${t.message}", t)
            return
        } ?: return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.ghost_tucked_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
            val intent = Intent(context, GhostUntuckReceiver::class.java).apply {
                action = GhostUntuckReceiver.ACTION_UNTUCK_GHOST
            }
            val contentIntent = PendingIntent.getBroadcast(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_ghost_launcher)
                .setContentTitle(context.getString(R.string.ghost_tucked_notif_title))
                .setContentText(context.getString(R.string.ghost_tucked_notif_text))
                .setOngoing(true)
                .setAutoCancel(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentIntent)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed posting tucked Ghost notification: ${t.message}", t)
        }
    }

    fun cancel(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed cancelling tucked Ghost notification: ${t.message}", t)
        }
    }
}
