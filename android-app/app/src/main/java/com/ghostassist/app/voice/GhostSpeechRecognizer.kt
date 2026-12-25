package com.ghostassist.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.ghostassist.app.R
import com.ghostassist.app.util.AppLogger

/**
 * Main-thread wrapper around Android [SpeechRecognizer] for single-shot voice capture.
 * Kept free of `companion/` and `ui/` dependencies.
 */
class GhostSpeechRecognizer(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var activeOnResult: ((String) -> Unit)? = null
    private var activeOnError: ((Int, String) -> Unit)? = null

    @Volatile
    var isListening: Boolean = false
        private set

    fun startListening(
        languageTag: String,
        onResult: (String) -> Unit,
        onError: (Int, String) -> Unit
    ) {
        runOnMain {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                AppLogger.w(TAG, "Speech recognition service unavailable on this device")
                isListening = false
                onError(ERROR_UNAVAILABLE, appContext.getString(R.string.voice_error_generic))
                return@runOnMain
            }
            try {
                cancelInternal()
                val sr = recognizer ?: SpeechRecognizer.createSpeechRecognizer(appContext).also {
                    it.setRecognitionListener(listener)
                    recognizer = it
                }
                activeOnResult = onResult
                activeOnError = onError

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    if (languageTag.isNotBlank()) {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                    }
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                isListening = true
                sr.startListening(intent)
                AppLogger.i(TAG, "Started speech listening (lang=${languageTag.ifBlank { "default" }})")
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed starting speech recognition: ${t.message}", t)
                isListening = false
                clearCallbacks()
                onError(ERROR_CLIENT, appContext.getString(R.string.voice_error_generic))
            }
        }
    }

    fun stopListening() {
        runOnMain { cancelInternal() }
    }

    fun destroy() {
        runOnMain {
            cancelInternal()
            val sr = recognizer ?: return@runOnMain
            recognizer = null
            try {
                sr.destroy()
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Failed destroying SpeechRecognizer: ${t.message}", t)
            }
        }
    }

    private fun cancelInternal() {
        clearCallbacks()
        if (!isListening && recognizer == null) return
        isListening = false
        try {
            recognizer?.cancel()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed canceling SpeechRecognizer: ${t.message}", t)
        }
    }

    private fun clearCallbacks() {
        activeOnResult = null
        activeOnError = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun mapErrorMessage(errorCode: Int): String = when (errorCode) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> appContext.getString(R.string.voice_no_match)
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            appContext.getString(R.string.voice_mic_permission_needed)
        else -> appContext.getString(R.string.voice_error_generic)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onError(error: Int) {
            runOnMain {
                isListening = false
                val callback = activeOnError
                clearCallbacks()
                val msg = mapErrorMessage(error)
                AppLogger.w(TAG, "Speech recognition error code=$error msg=$msg")
                callback?.invoke(error, msg)
            }
        }

        override fun onResults(results: Bundle?) {
            runOnMain {
                isListening = false
                val transcript = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                val onRes = activeOnResult
                val onErr = activeOnError
                clearCallbacks()
                if (transcript.isNotEmpty()) {
                    AppLogger.i(TAG, "Speech recognition succeeded (len=${transcript.length})")
                    onRes?.invoke(transcript)
                } else {
                    val msg = appContext.getString(R.string.voice_no_match)
                    AppLogger.w(TAG, "Speech recognition returned empty transcript")
                    onErr?.invoke(SpeechRecognizer.ERROR_NO_MATCH, msg)
                }
            }
        }
    }

    companion object {
        private const val TAG = "GhostSpeechRecognizer"
        const val ERROR_UNAVAILABLE = -1
        private const val ERROR_CLIENT = SpeechRecognizer.ERROR_CLIENT
    }
}
