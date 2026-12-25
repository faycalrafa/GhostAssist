package com.ghostassist.app.companion

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.ghostassist.app.R
import com.ghostassist.app.util.AppLogger

/**
 * Lightweight SoundPool wrapper for Ghost Companion sound effects (e.g., thunder on BOO).
 * Respects both the user toggle and the device ringer mode (`RINGER_MODE_NORMAL`).
 */
class GhostSoundEffects(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager: AudioManager? = try {
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed obtaining AudioManager: ${t.message}", t)
        null
    }

    private var soundPool: SoundPool? = null
    private var thunderSoundId: Int = 0
    @Volatile
    private var loaded: Boolean = false

    init {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            soundPool = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(attrs)
                .build()
                .apply {
                    setOnLoadCompleteListener { _, sampleId, status ->
                        if (status == 0 && sampleId == thunderSoundId) {
                            loaded = true
                        } else if (status != 0) {
                            AppLogger.w(TAG, "Failed loading thunder SFX sampleId=$sampleId status=$status")
                        }
                    }
                    thunderSoundId = load(appContext, R.raw.sfx_thunder, 1)
                }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed initializing GhostSoundEffects: ${t.message}", t)
        }
    }

    fun playThunder(enabled: Boolean) {
        if (!enabled || !loaded || thunderSoundId == 0) return
        try {
            val ringer = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
            if (ringer != AudioManager.RINGER_MODE_NORMAL) return
            soundPool?.play(thunderSoundId, 0.85f, 0.85f, 1, 0, 1.0f)
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed playing thunder SFX: ${t.message}", t)
        }
    }

    fun release() {
        try {
            loaded = false
            thunderSoundId = 0
            soundPool?.release()
            soundPool = null
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed releasing GhostSoundEffects: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "GhostSoundEffects"
    }
}
