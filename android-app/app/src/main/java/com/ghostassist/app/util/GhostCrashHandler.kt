package com.ghostassist.app.util

import android.content.Context
import android.util.Log

class GhostCrashHandler(
    private val defaultHandler: Thread.UncaughtExceptionHandler?,
    private val context: Context
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            AppLogger.e(TAG, "FATAL CRASH on thread '${thread.name}': ${throwable.message}", throwable)
            CrashLogManager.getInstance(context).recordCrash(
                thread = thread,
                throwable = throwable,
                crashType = "UNCAUGHT_EXCEPTION"
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Error in GhostCrashHandler: ${t.message}", t)
        } finally {
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val TAG = "GhostCrashHandler"

        fun install(context: Context) {
            try {
                val currentDefault = Thread.getDefaultUncaughtExceptionHandler()
                if (currentDefault !is GhostCrashHandler) {
                    val handler = GhostCrashHandler(currentDefault, context.applicationContext)
                    Thread.setDefaultUncaughtExceptionHandler(handler)
                    AppLogger.i(TAG, "GhostCrashHandler installed as default UncaughtExceptionHandler.")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed installing GhostCrashHandler: ${t.message}", t)
            }
        }
    }
}
