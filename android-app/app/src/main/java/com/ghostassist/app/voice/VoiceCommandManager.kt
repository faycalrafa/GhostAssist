package com.ghostassist.app.voice

import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Lightweight listening status emitted for UI and Ghost Companion mood integration
 * without coupling `voice/` to `companion/`.
 */
data class VoiceListeningState(
    val isListening: Boolean = false,
    val activeTrigger: WakeWordTrigger? = null,
    val isDictating: Boolean = false
)

/**
 * Coordinates wake-word events triggered by Sherpa-ONNX KWS and notifies registered
 * listeners (Ghost Companion `LISTENING` mood callback and dictation UI handler).
 */
object VoiceCommandManager {

    private const val TAG = "VoiceCommandManager"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _wakeWordEvents = MutableSharedFlow<WakeWordTrigger>(extraBufferCapacity = 4)
    val wakeWordEvents: SharedFlow<WakeWordTrigger> = _wakeWordEvents.asSharedFlow()

    private val _isDictating = MutableStateFlow(false)
    val isDictating: StateFlow<Boolean> = _isDictating.asStateFlow()

    private val _listeningState = MutableStateFlow(VoiceListeningState())
    val listeningState: StateFlow<VoiceListeningState> = _listeningState.asStateFlow()

    @Volatile
    private var listeningHandler: ((WakeWordTrigger, () -> Unit) -> Unit)? = null

    @Volatile
    private var moodCallback: ((isListening: Boolean) -> Unit)? = null

    /**
     * Registers an active dictation UI handler capable of capturing voice input
     * after a wake word is spotted.
     */
    fun registerListeningHandler(handler: (WakeWordTrigger, () -> Unit) -> Unit) {
        AppLogger.d(TAG, "Registering active listening handler.")
        listeningHandler = handler
    }

    fun unregisterListeningHandler() {
        AppLogger.d(TAG, "Unregistering active listening handler.")
        listeningHandler = null
    }

    /**
     * Registers a decoupled mood callback so the Ghost Companion can transition into
     * and out of its `LISTENING` mood without `voice/` importing `companion/`.
     */
    fun registerMoodCallback(callback: (isListening: Boolean) -> Unit) {
        AppLogger.d(TAG, "Registering Ghost mood callback for voice listening state.")
        moodCallback = callback
    }

    fun unregisterMoodCallback() {
        AppLogger.d(TAG, "Unregistering Ghost mood callback.")
        moodCallback = null
    }

    /**
     * Invoked by [WakeWordSpotter] when a configured keyword is detected offline.
     */
    fun onWakeWordDetected(rawKeyword: String, onListeningFinished: () -> Unit) {
        val trigger = WakeWordTrigger.fromKeyword(rawKeyword)
        if (trigger.keyword.isBlank()) {
            AppLogger.w(TAG, "Ignoring blank wake-word trigger.")
            try {
                onListeningFinished()
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Error in onListeningFinished callback: ${t.message}", t)
            }
            return
        }

        AppLogger.i(TAG, "Wake-word triggered: '${trigger.displayName}' (raw='$rawKeyword')")

        scope.launch {
            try {
                _wakeWordEvents.tryEmit(trigger)
                _isDictating.value = true
                _listeningState.value = VoiceListeningState(
                    isListening = true,
                    activeTrigger = trigger,
                    isDictating = true
                )
                notifyMoodCallback(isListening = true)

                val currentHandler = listeningHandler
                if (currentHandler != null) {
                    AppLogger.d(TAG, "Dispatching wake-word trigger to registered UI handler.")
                    currentHandler.invoke(trigger) {
                        finishListening(onListeningFinished)
                    }
                } else {
                    AppLogger.w(TAG, "No UI listening handler registered; completing immediately.")
                    finishListening(onListeningFinished)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Error handling wake-word trigger '${trigger.displayName}': ${t.message}", t)
                finishListening(onListeningFinished)
            }
        }
    }

    private fun finishListening(onListeningFinished: () -> Unit) {
        _isDictating.value = false
        _listeningState.value = VoiceListeningState(
            isListening = false,
            activeTrigger = null,
            isDictating = false
        )
        notifyMoodCallback(isListening = false)
        try {
            onListeningFinished()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Error resuming wake-word spotter after dictation: ${t.message}", t)
        }
    }

    private fun notifyMoodCallback(isListening: Boolean) {
        val callback = moodCallback ?: return
        try {
            callback.invoke(isListening)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Ghost mood callback threw during voice state=$isListening: ${t.message}", t)
        }
    }
}
