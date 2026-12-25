package com.ghostassist.app

import android.app.Application
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.CrashLogManager
import com.ghostassist.app.util.GhostCrashHandler
import com.ghostassist.app.util.NativeFlightRecorder

class GhostAssistApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        try {
            AppLogger.init(this)
            GhostCrashHandler.install(this)
            NativeFlightRecorder.checkAndRecoverPreviousCrash(
                context = this,
                crashLogManager = CrashLogManager.getInstance(this)
            )
            AppLogger.i(TAG, "GhostAssist application initialized")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed initializing GhostAssistApplication: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "GhostAssistApp"
    }
}
