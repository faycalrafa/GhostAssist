package com.ghostassist.app.voice

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.ghostassist.app.domain.AppSettings
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Pure Kotlin locale detection and sentence-aware chunking for TTS playback. */
object GhostTtsTextUtils {
    private val ARABIC_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F]")
    private val FRENCH_DIACRITICS_REGEX = Regex("[àâçéèêëîïôùûüÿœæÀÂÇÉÈÊËÎÏÔÙÛÜŸŒÆ]")
    private val FRENCH_WORDS_REGEX =
        Regex("\\b(le|la|les|des|une|est|dans|pour|avec|sur|vous|nous)\\b", RegexOption.IGNORE_CASE)
    private val SENTENCE_DELIMITERS = listOf(". ", "! ", "? ", "؟ ", "\n")

    fun detectLocaleTag(text: String): String = when {
        ARABIC_REGEX.containsMatchIn(text) -> "ar"
        FRENCH_DIACRITICS_REGEX.containsMatchIn(text) || FRENCH_WORDS_REGEX.findAll(text).count() >= 2 -> "fr"
        else -> "en"
    }

    fun chunkForSpeech(text: String, maxChunkChars: Int = 3500): List<String> {
        val limit = maxChunkChars.coerceAtLeast(1)
        var remaining = text.trim()
        if (remaining.isEmpty()) return emptyList()

        val chunks = mutableListOf<String>()
        while (remaining.length > limit) {
            val window = remaining.substring(0, limit)
            val sentenceSplit = findBestSentenceBreak(window)
            val whitespaceSplit = window.indexOfLast { it.isWhitespace() }.takeIf { it > 0 }?.plus(1)
            val splitAt = sentenceSplit ?: whitespaceSplit ?: limit
            val piece = remaining.substring(0, splitAt).trim()
            if (piece.isNotEmpty()) chunks.add(piece)
            remaining = remaining.substring(splitAt).trimStart()
        }
        if (remaining.isNotEmpty()) chunks.add(remaining)
        return chunks
    }

    private fun findBestSentenceBreak(window: String): Int? {
        var best = -1
        for (delimiter in SENTENCE_DELIMITERS) {
            val idx = window.lastIndexOf(delimiter)
            if (idx >= 0) {
                val endIdx = idx + delimiter.length
                if (endIdx > best) best = endIdx
            }
        }
        return best.takeIf { it > 0 }
    }
}

/** Singleton Android TTS wrapper with Phonon companion engine switching and chunked playback. */
class GhostTtsManager private constructor(context: Context) {
    private data class PendingSpeech(
        val text: String,
        val speechRate: Float,
        val onDone: (() -> Unit)?
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var tts: TextToSpeech? = null
    private var initialized = false
    private var activeEnginePackage: String? = null
    private var pendingSpeech: PendingSpeech? = null
    private var currentUtterancePrefix = "ghost_tts_0_"
    private var finalUtteranceId: String? = null
    private var activeOnDone: (() -> Unit)? = null
    private var requestCounter = 0L

    fun isPhononConfigured(context: Context, settings: AppSettings): Boolean =
        settings.ttsEnginePackage == PhononEngineManager.PACKAGE && PhononEngineManager.isInstalled(context)

    fun speak(
        text: String,
        enginePackage: String?,
        speechRate: Float = 1.0f,
        onDone: (() -> Unit)? = null
    ) {
        runOnMain {
            val cleanText = text.trim()
            if (cleanText.isEmpty()) {
                onDone?.invoke()
                return@runOnMain
            }
            val normalizedEngine = enginePackage?.trim()?.takeIf { it.isNotEmpty() }
            val clampedRate = speechRate.coerceIn(0.5f, 2.0f)

            stopInternal(clearEngineState = false)

            if (tts == null || activeEnginePackage != normalizedEngine) {
                destroyEngineLocked()
                pendingSpeech = PendingSpeech(cleanText, clampedRate, onDone)
                activeEnginePackage = normalizedEngine
                initialized = false
                createEngineLocked(normalizedEngine)
            } else if (!initialized) {
                pendingSpeech = PendingSpeech(cleanText, clampedRate, onDone)
            } else {
                enqueueSpeechLocked(cleanText, clampedRate, onDone)
            }
        }
    }

    fun stop() {
        runOnMain { stopInternal(clearEngineState = false) }
    }

    fun shutdown() {
        runOnMain {
            stopInternal(clearEngineState = true)
            destroyEngineLocked()
        }
    }

    private fun createEngineLocked(enginePackage: String?) {
        try {
            val initListener = TextToSpeech.OnInitListener { status ->
                runOnMain { handleInit(status) }
            }
            val engine = if (enginePackage != null) {
                TextToSpeech(appContext, initListener, enginePackage)
            } else {
                TextToSpeech(appContext, initListener)
            }
            engine.setOnUtteranceProgressListener(progressListener)
            tts = engine
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed creating TextToSpeech (engine=$enginePackage): ${t.message}", t)
            val callback = pendingSpeech?.onDone
            pendingSpeech = null
            _isSpeaking.value = false
            callback?.invoke()
        }
    }

    private fun handleInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            AppLogger.w(TAG, "TextToSpeech init failed with status=$status (engine=$activeEnginePackage)")
            initialized = false
            val callback = pendingSpeech?.onDone
            pendingSpeech = null
            _isSpeaking.value = false
            callback?.invoke()
            return
        }
        initialized = true
        val pending = pendingSpeech
        pendingSpeech = null
        if (pending != null) {
            enqueueSpeechLocked(pending.text, pending.speechRate, pending.onDone)
        }
    }

    private fun enqueueSpeechLocked(text: String, speechRate: Float, onDone: (() -> Unit)?) {
        val engine = tts ?: run {
            AppLogger.w(TAG, "enqueueSpeechLocked called without initialized TTS engine")
            onDone?.invoke()
            return
        }
        try {
            val attrs = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .build()
            engine.setAudioAttributes(attrs)
            val localeTag = GhostTtsTextUtils.detectLocaleTag(text)
            val langResult = engine.setLanguage(Locale.forLanguageTag(localeTag))
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                AppLogger.w(TAG, "TTS locale '$localeTag' unsupported/missing (code=$langResult)")
            }
            engine.setSpeechRate(speechRate.coerceIn(0.5f, 2.0f))

            val chunks = GhostTtsTextUtils.chunkForSpeech(text)
            if (chunks.isEmpty()) {
                onDone?.invoke()
                return
            }
            val prefix = "ghost_tts_${++requestCounter}_"
            currentUtterancePrefix = prefix
            finalUtteranceId = "${prefix}${chunks.lastIndex}"
            activeOnDone = onDone
            _isSpeaking.value = true

            chunks.forEachIndexed { index, chunk ->
                val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val result = engine.speak(chunk, mode, null, "${prefix}${index}")
                if (result == TextToSpeech.ERROR) {
                    AppLogger.w(TAG, "TTS speak() returned ERROR on chunk $index")
                    completePlayback(prefix, invokeCallback = true)
                    return
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "TTS playback failed: ${t.message}", t)
            completePlayback(currentUtterancePrefix, invokeCallback = true)
        }
    }

    private fun stopInternal(clearEngineState: Boolean) {
        try {
            tts?.stop()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed stopping TextToSpeech: ${t.message}", t)
        }
        pendingSpeech = null
        activeOnDone = null
        finalUtteranceId = null
        _isSpeaking.value = false
        if (clearEngineState) {
            initialized = false
            activeEnginePackage = null
        }
    }

    private fun destroyEngineLocked() {
        val current = tts ?: return
        tts = null
        initialized = false
        try {
            current.stop()
            current.shutdown()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed shutting down TextToSpeech: ${t.message}", t)
        }
    }

    private fun completePlayback(prefix: String, invokeCallback: Boolean) {
        if (prefix != currentUtterancePrefix) return
        val callback = activeOnDone
        activeOnDone = null
        finalUtteranceId = null
        _isSpeaking.value = false
        if (invokeCallback) callback?.invoke()
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            runOnMain {
                if (utteranceId != null && utteranceId.startsWith(currentUtterancePrefix)) {
                    _isSpeaking.value = true
                }
            }
        }

        override fun onDone(utteranceId: String?) {
            runOnMain {
                if (utteranceId != null && utteranceId == finalUtteranceId) {
                    completePlayback(currentUtterancePrefix, invokeCallback = true)
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            runOnMain {
                AppLogger.w(TAG, "TTS utterance error id=$utteranceId")
                if (utteranceId == null || utteranceId.startsWith(currentUtterancePrefix)) {
                    completePlayback(currentUtterancePrefix, invokeCallback = true)
                }
            }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            runOnMain {
                AppLogger.w(TAG, "TTS utterance error id=$utteranceId code=$errorCode")
                if (utteranceId == null || utteranceId.startsWith(currentUtterancePrefix)) {
                    completePlayback(currentUtterancePrefix, invokeCallback = true)
                }
            }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            runOnMain {
                if (utteranceId == null || utteranceId.startsWith(currentUtterancePrefix)) {
                    completePlayback(currentUtterancePrefix, invokeCallback = false)
                }
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val TAG = "GhostTtsManager"

        @Volatile
        private var instance: GhostTtsManager? = null

        fun getInstance(context: Context): GhostTtsManager =
            instance ?: synchronized(this) {
                instance ?: GhostTtsManager(context.applicationContext).also { instance = it }
            }
    }
}
