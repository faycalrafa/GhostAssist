package com.ghostassist.app.util

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.ghostassist.app.companion.overlay.GhostAccessibilityService

object PermissionUtils {

    private const val TAG = "PermissionUtils"

    fun isAccessibilityServiceEnabled(context: Context): Boolean = try {
        val expected = ComponentName(context, GhostAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        enabled.split(":").any { service ->
            ComponentName.unflattenFromString(service) == expected
        }
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking accessibility service status: ${t.message}", t)
        false
    }

    fun openAccessibilitySettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed launching accessibility settings: ${t.message}", t)
        }
    }

    fun canDrawOverlays(context: Context): Boolean = try {
        Settings.canDrawOverlays(context)
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking overlay permission: ${t.message}", t)
        false
    }

    fun requestOverlayPermission(context: Context) {
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            )
            AppLogger.i(TAG, "Opened overlay permission settings")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed requesting overlay permission: ${t.message}", t)
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking battery optimization status: ${t.message}", t)
        false
    }

    fun requestIgnoreBatteryOptimizations(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed requesting battery optimization ignore: ${t.message}", t)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking notification permission: ${t.message}", t)
        false
    }

    fun requestNotificationPermission(activity: Activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    101
                )
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed requesting notification permission: ${t.message}", t)
            }
        }
    }

    fun hasRecordAudioPermission(context: Context): Boolean = try {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking audio record permission: ${t.message}", t)
        false
    }

    fun hasCallPhonePermission(context: Context): Boolean = try {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking call phone permission: ${t.message}", t)
        false
    }

    fun hasReadContactsPermission(context: Context): Boolean = try {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        AppLogger.e(TAG, "Error checking read contacts permission: ${t.message}", t)
        false
    }

    fun requestRecordAudioPermission(activity: Activity) {
        try {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                102
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed requesting audio permission: ${t.message}", t)
        }
    }

    fun openAppSettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed opening application details settings: ${t.message}", t)
        }
    }
}
