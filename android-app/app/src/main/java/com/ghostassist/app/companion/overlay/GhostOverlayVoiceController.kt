package com.ghostassist.app.companion.overlay

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.ghostassist.app.R
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.data.VoiceActionRepository
import com.ghostassist.app.domain.CommandExecutionResult
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.domain.VoiceActionMatcher
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.PermissionUtils
import com.ghostassist.app.voice.GhostSpeechRecognizer
import com.ghostassist.app.voice.GhostTtsManager
import com.ghostassist.app.voice.VoiceActionExecutor
import com.ghostassist.app.voice.VoiceExecutionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Visual/text region captured from Circle-to-Search to attach to the next voice question. */
data class PendingCircleContext(
    val extractedText: String,
    val croppedJpegBytes: ByteArray?
)

/**
 * Orchestrates long-press speech recognition, programmable Voice Action dispatch,
 * Circle-to-Search voice Q&A, and silent Phonon TTS vs. text card reply delivery.
 */
class GhostOverlayVoiceController(
    private val service: Context,
    private val settingsRepo: SettingsRepository,
    private val coordinator: ScreenSummarizeCoordinator,
    private val overlayManager: GhostOverlayWindowManager,
    private val scope: CoroutineScope,
    private val extractScreenText: () -> String
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val recognizer = GhostSpeechRecognizer(service)
    private val ttsManager = GhostTtsManager.getInstance(service)
    private val voiceActionRepo = VoiceActionRepository.getInstance(service)

    @Volatile
    private var pendingCircleContext: PendingCircleContext? = null

    val isActiveSpeechOrListening: Boolean
        get() = recognizer.isListening || ttsManager.isSpeaking.value

    fun isPhononActive(): Boolean =
        ttsManager.isPhononConfigured(service, settingsRepo.current)

    fun startVoiceListening(contextToAttach: PendingCircleContext? = null) {
        try {
            if (!PermissionUtils.hasRecordAudioPermission(service)) {
                showToast(service.getString(R.string.voice_mic_permission_needed))
                AppLogger.w(TAG, "Voice listening blocked: RECORD_AUDIO permission missing")
                return
            }
            ttsManager.stop()
            pendingCircleContext = contextToAttach
            overlayManager.setBusy(true, GhostMood.LISTENING)
            recognizer.startListening(
                languageTag = settingsRepo.current.language.tag,
                onResult = ::handleSpokenText,
                onError = ::handleVoiceError
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed starting voice listening: ${t.message}", t)
            pendingCircleContext = null
            overlayManager.setBusy(false)
            showToast(service.getString(R.string.voice_error_generic))
        }
    }

    fun attachCircleContextAndListen(context: PendingCircleContext) {
        startVoiceListening(context)
    }

    fun stopSpeakingOrListening() {
        try {
            pendingCircleContext = null
            recognizer.stopListening()
            ttsManager.stop()
            overlayManager.setBusy(false)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Error stopping voice or TTS: ${t.message}", t)
        }
    }

    fun deliverReply(title: String, result: CommandExecutionResult) {
        try {
            val settings = settingsRepo.current
            if (ttsManager.isPhononConfigured(service, settings)) {
                val spokenText = if (result.success) {
                    result.outputText
                } else {
                    result.errorMessage ?: service.getString(R.string.voice_error_generic)
                }
                overlayManager.setBusy(true, GhostMood.HAPPY)
                ttsManager.speak(
                    text = spokenText,
                    enginePackage = settings.ttsEnginePackage,
                    speechRate = settings.ttsSpeechRate
                ) {
                    mainHandler.post { overlayManager.setBusy(false) }
                }
            } else {
                overlayManager.setBusy(false)
                overlayManager.showAskCard(
                    title = title,
                    showInput = false,
                    loading = false,
                    result = result.outputText.takeIf { result.success },
                    error = result.errorMessage.takeIf { !result.success }
                )
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed delivering reply '$title': ${t.message}", t)
            overlayManager.setBusy(false)
        }
    }

    fun destroy() {
        stopSpeakingOrListening()
        recognizer.destroy()
    }

    private fun handleSpokenText(transcript: String) {
        val circleCtx = pendingCircleContext
        pendingCircleContext = null
        if (circleCtx != null) {
            runAskGhost(
                title = service.getString(R.string.circle_action_ask_voice),
                question = transcript,
                screenContext = circleCtx.extractedText,
                screenshotBytes = circleCtx.croppedJpegBytes
            )
            return
        }

        val match = VoiceActionMatcher.match(transcript, voiceActionRepo.current)
        if (match == null) {
            runAskGhost(
                title = service.getString(R.string.app_name),
                question = transcript,
                screenContext = extractScreenText()
            )
            return
        }

        when (val result = VoiceActionExecutor.execute(service, match)) {
            is VoiceExecutionResult.Launched -> {
                overlayManager.setBusy(false)
                notifyShort(result.message, speakHappy = true)
            }
            is VoiceExecutionResult.DelegateToGhost -> {
                runAskGhost(
                    title = match.rule.label.ifBlank { service.getString(R.string.app_name) },
                    question = result.prompt,
                    screenContext = extractScreenText()
                )
            }
            is VoiceExecutionResult.Failed -> {
                overlayManager.setBusy(false)
                notifyShort(result.errorMessage, speakHappy = false)
            }
        }
    }

    private fun runAskGhost(
        title: String,
        question: String,
        screenContext: String? = null,
        screenshotBytes: ByteArray? = null
    ) {
        overlayManager.setBusy(true, GhostMood.THINKING)
        scope.launch {
            try {
                val res = coordinator.askGhost(
                    question = question,
                    screenContext = screenContext,
                    screenshotBytes = screenshotBytes
                )
                deliverReply(title, res)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Voice askGhost failed: ${t.message}", t)
                deliverReply(
                    title,
                    CommandExecutionResult(
                        success = false,
                        errorMessage = t.message ?: service.getString(R.string.voice_error_generic)
                    )
                )
            }
        }
    }

    private fun handleVoiceError(errorCode: Int, message: String) {
        AppLogger.w(TAG, "Voice listening ended with error=$errorCode: $message")
        pendingCircleContext = null
        overlayManager.setBusy(false)
        showToast(message)
    }

    private fun notifyShort(message: String, speakHappy: Boolean) {
        val settings = settingsRepo.current
        if (ttsManager.isPhononConfigured(service, settings)) {
            if (speakHappy) overlayManager.setBusy(true, GhostMood.HAPPY)
            ttsManager.speak(
                text = message,
                enginePackage = settings.ttsEnginePackage,
                speechRate = settings.ttsSpeechRate
            ) {
                mainHandler.post { overlayManager.setBusy(false) }
            }
        } else {
            showToast(message)
        }
    }

    private fun showToast(message: String) {
        mainHandler.post {
            try {
                Toast.makeText(service, message, Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Failed showing voice toast: ${t.message}", t)
            }
        }
    }

    companion object {
        private const val TAG = "GhostOverlayVoiceCtrl"
    }
}
