package com.ghostassist.app.llm

import android.content.Context
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.ResponseCallback
import com.google.ai.edge.litertlm.Session
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.NativeFlightRecorder
import com.ghostassist.app.util.TokenEstimator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * On-device LiteRT-LM inference engine enforcing internal storage models (`filesDir/models/`),
 * GPU -> CPU fallback, and fresh isolated native Conversation/Session per forward pass.
 */
class LiteRtLmEngine(private val context: Context) : LlmEngine {

    private val TAG = "LiteRtLmEngine"
    private val engineMutex = Mutex()

    @Volatile
    private var currentEngineContextTokens: Int = 8192
    @Volatile
    private var isModelVisionCapable = false
    @Volatile
    private var isSessionActive = false
    @Volatile
    private var activeBackend = "GPU (Vulkan/OpenCL)"

    private var nativeEngine: Engine? = null
    private var currentModelPath: String? = null
    private var currentModelName: String = "No Model Loaded"

    private val _sessionState = MutableStateFlow(ModelSessionState())
    val sessionState: StateFlow<ModelSessionState> = _sessionState.asStateFlow()

    private val _loadingProgress = MutableStateFlow(ModelLoadingProgress())
    val loadingProgress: StateFlow<ModelLoadingProgress> = _loadingProgress.asStateFlow()

    override val maxContextTokens: Int
        get() = currentEngineContextTokens

    override val isVisionCapable: Boolean
        get() = isModelVisionCapable

    private fun addProgressLog(message: String, progress: Float? = null, statusText: String? = null) {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        AppLogger.i(TAG, message)
        _loadingProgress.update { current ->
            current.copy(
                progress = progress ?: current.progress,
                statusText = statusText ?: current.statusText,
                logLines = (current.logLines + "[$time] $message").takeLast(100)
            )
        }
    }

    override suspend fun initialize(modelPath: String?): Boolean =
        initialize(modelPath = modelPath, modelName = null, preferredAccelerator = null)

    suspend fun initialize(
        modelPath: String?,
        modelName: String? = null,
        preferredAccelerator: String? = null,
        probeTimeoutMs: Long = 60_000L
    ): Boolean = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            _loadingProgress.value = ModelLoadingProgress(
                isLoading = true,
                progress = 0.05f,
                statusText = "Preparing LiteRT-LM model..."
            )
            val startTime = System.currentTimeMillis()
            try {
                val settings = try {
                    SettingsRepository.getInstance(context).current
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "Falling back to defaults for LiteRT settings: ${t.message}", t)
                    null
                }
                val accelerator = preferredAccelerator ?: settings?.preferredAccelerator ?: "GPU"
                val targetContext = (settings?.contextWindowTokens ?: 8192).coerceAtLeast(1024)
                val effectiveName = modelName ?: modelPath?.let { File(it).name } ?: "LiteRT Model"

                addProgressLog(
                    "Initializing LiteRT-LM: $effectiveName (accelerator=$accelerator, ctx=$targetContext)",
                    0.1f,
                    "Inspecting model..."
                )
                unloadInternal()

                val effectivePath = LiteRtLmSessionDelegate.resolveInternalModelPath(
                    context = context,
                    modelPath = modelPath,
                    onProgress = ::addProgressLog
                )
                if (effectivePath == null) {
                    currentModelName = effectiveName
                    handleInitFailure("Model must be a readable file inside internal storage.", "[ERROR] Invalid model path.")
                    return@withLock false
                }

                currentModelPath = effectivePath
                currentModelName = effectiveName
                val hasVision = LiteRtLmSessionDelegate.checkVisionEncoder(effectivePath)
                addProgressLog(
                    if (hasVision) "Vision encoder detected." else "Text-only model detected.",
                    0.4f
                )

                val probe = LiteRtLmSessionDelegate.probeAndSelectEngine(
                    context = context,
                    modelPath = effectivePath,
                    preferredAccelerator = accelerator,
                    hasVisionEncoder = hasVision,
                    effectiveTimeout = probeTimeoutMs,
                    maxContextTokens = targetContext,
                    onProgress = ::addProgressLog
                )

                if (probe.engine != null) {
                    nativeEngine = probe.engine
                    activeBackend = probe.backend
                    isSessionActive = true
                    isModelVisionCapable = probe.isVisionCapable
                    currentEngineContextTokens = probe.configuredContextTokens
                    val elapsed = System.currentTimeMillis() - startTime
                    addProgressLog("LiteRT-LM active on $activeBackend in ${elapsed}ms.", 1.0f, "Model Ready")
                    _loadingProgress.update { it.copy(isLoading = false, success = true, error = null) }
                    _sessionState.value = ModelSessionState(
                        isLoaded = true,
                        modelName = currentModelName,
                        modelPath = effectivePath,
                        backend = activeBackend,
                        isVisionCapable = actualVisionFlag()
                    )
                    true
                } else {
                    handleInitFailure("Failed to initialize LiteRT-LM on GPU and CPU.", "[FAILED] All backends failed.")
                    false
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Fatal LiteRT-LM init error: ${t.message}", t)
                handleInitFailure(t.message, "[FATAL] ${t.message}")
                false
            }
        }
    }

    private fun actualVisionFlag(): Boolean = isModelVisionCapable

    private fun handleInitFailure(errorMsg: String?, logMsg: String) {
        addProgressLog(logMsg)
        unloadInternal()
        _loadingProgress.update { it.copy(isLoading = false, success = false, error = errorMsg) }
        _sessionState.value = ModelSessionState(
            isLoaded = false,
            modelName = currentModelName,
            backend = "None"
        )
    }

    override fun generateStream(
        prompt: String,
        systemInstruction: String?,
        imageBytes: ByteArray?,
        temperature: Float?
    ): Flow<String> = generateStreamWithMetrics(prompt, systemInstruction, imageBytes, temperature, null)

    fun generateStreamWithMetrics(
        prompt: String,
        systemInstruction: String? = null,
        imageBytes: ByteArray? = null,
        temperature: Float? = null,
        onMetricsUpdated: ((InferenceMetrics) -> Unit)? = null
    ): Flow<String> = channelFlow {
        engineMutex.withLock {
            val eng = nativeEngine
            if (!isSessionActive || eng == null) {
                AppLogger.w(TAG, "No LiteRT-LM model loaded. Rejecting inference.")
                trySend("[Error: No LiteRT-LM model is loaded. Load a .litertlm model in Model Hub.]")
                return@withLock
            }

            val startTime = System.currentTimeMillis()
            var firstTokenTime: Long? = null
            var tokenCount = 0
            val cleanInstruction = systemInstruction?.trim().orEmpty()
            val rawUserText = if (cleanInstruction.isBlank()) prompt else "$cleanInstruction\n\n$prompt"
            val tokenCapacity = maxContextTokens
            val safePromptTokens = (tokenCapacity - 512).coerceAtLeast(1024)
            val userText = clampPrompt(rawUserText, safePromptTokens, tokenCapacity)

            NativeFlightRecorder.recordFlightStart(context, "LITERT_INFERENCE", currentModelName, activeBackend)
            var conversation: Conversation? = null
            var session: Session? = null
            try {
                val contents = mutableListOf<Content>()
                if (imageBytes != null && imageBytes.isNotEmpty() && isModelVisionCapable) {
                    contents.add(Content.ImageBytes(LiteRtLmSessionDelegate.preparePngBytes(imageBytes)))
                }
                contents.add(Content.Text(userText))

                val completionDeferred = CompletableDeferred<Unit>()
                val emitToken: (String) -> Unit = { raw ->
                    val now = System.currentTimeMillis()
                    if (firstTokenTime == null) firstTokenTime = now
                    tokenCount++
                    val sanitized = LiteRtLmSessionDelegate.sanitizeControlTokens(raw)
                    if (sanitized.isNotEmpty()) {
                        trySend(sanitized)
                    }
                    val ft = firstTokenTime ?: now
                    val elapsed = (now - ft).coerceAtLeast(1L)
                    val tps = if (tokenCount > 1) (tokenCount - 1) / (elapsed / 1000f) else 0f
                    onMetricsUpdated?.invoke(
                        InferenceMetrics(
                            timeToFirstTokenMs = ft - startTime,
                            totalDurationMs = now - startTime,
                            tokenCount = tokenCount,
                            tokensPerSecond = tps,
                            activeBackend = activeBackend,
                            modelName = currentModelName
                        )
                    )
                }

                try {
                    val convConfig = LiteRtLmSessionDelegate.buildConversationConfig(
                        tokenCapacity = tokenCapacity,
                        activeBackend = activeBackend,
                        temperature = temperature
                    )
                    conversation = eng.createConversation(convConfig)
                    conversation.sendMessageAsync(
                        Contents.of(contents),
                        object : MessageCallback {
                            override fun onMessage(message: Message) {
                                emitToken(message.toString())
                            }

                            override fun onDone() {
                                completionDeferred.complete(Unit)
                            }

                            override fun onError(throwable: Throwable) {
                                AppLogger.e(TAG, "Conversation stream error: ${throwable.message}", throwable)
                                completionDeferred.completeExceptionally(throwable)
                            }
                        }
                    )
                } catch (convEx: Throwable) {
                    AppLogger.w(TAG, "Conversation failed, falling back to Session: ${convEx.message}", convEx)
                    session = eng.createSession()
                    val inputs = mutableListOf<InputData>()
                    if (imageBytes != null && imageBytes.isNotEmpty() && isModelVisionCapable) {
                        inputs.add(InputData.Image(imageBytes))
                    }
                    val formatted = "<start_of_turn>user\n$userText<end_of_turn>\n<start_of_turn>model\n"
                    inputs.add(InputData.Text(formatted))
                    session.generateContentStream(
                        inputs,
                        object : ResponseCallback {
                            override fun onNext(response: String) {
                                emitToken(response)
                            }

                            override fun onDone() {
                                completionDeferred.complete(Unit)
                            }

                            override fun onError(throwable: Throwable) {
                                AppLogger.e(TAG, "Session stream error: ${throwable.message}", throwable)
                                completionDeferred.completeExceptionally(throwable)
                            }
                        }
                    )
                }

                completionDeferred.await()
            } catch (ce: CancellationException) {
                AppLogger.i(TAG, "LiteRT-LM stream cancelled.")
                try {
                    conversation?.cancelProcess()
                    session?.cancelProcess()
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "Error cancelling LiteRT-LM inference: ${t.message}", t)
                }
                throw ce
            } catch (t: Throwable) {
                AppLogger.e(TAG, "LiteRT-LM forward pass failed: ${t.message}", t)
                trySend("\n[LiteRT-LM Error: ${t.message ?: "Forward pass failure"}]")
            } finally {
                try {
                    conversation?.close()
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "Error closing LiteRT-LM conversation: ${t.message}", t)
                }
                try {
                    session?.close()
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "Error closing LiteRT-LM session: ${t.message}", t)
                }
                NativeFlightRecorder.recordFlightEnd(context)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun clampPrompt(rawUserText: String, safePromptTokens: Int, tokenCapacity: Int): String {
        if (TokenEstimator.estimateTextTokens(rawUserText) <= safePromptTokens) return rawUserText
        AppLogger.w(TAG, "Prompt tokens exceed LiteRT-LM capacity ($tokenCapacity). Clamping.")
        val notice = "\n\n[Truncated to fit $tokenCapacity context window]\n\n"
        val maxChars = (safePromptTokens * 3).coerceAtLeast(notice.length + 512)
        return if (rawUserText.length > maxChars) {
            rawUserText.take(400) + notice + rawUserText.takeLast(maxChars - 400 - notice.length)
        } else {
            rawUserText
        }
    }

    override suspend fun generate(
        prompt: String,
        systemInstruction: String?,
        imageBytes: ByteArray?,
        temperature: Float?
    ): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        generateStream(prompt, systemInstruction, imageBytes, temperature).collect { sb.append(it) }
        sb.toString()
    }

    override fun isLoaded(): Boolean = isSessionActive && nativeEngine != null
    fun getActiveBackend(): String = activeBackend
    fun getActiveModelName(): String = currentModelName

    override suspend fun unload() = withContext(Dispatchers.IO) {
        engineMutex.withLock { unloadInternal() }
    }

    private fun unloadInternal() {
        try {
            nativeEngine?.close()
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error closing LiteRT-LM engine: ${t.message}", t)
        }
        nativeEngine = null
        isSessionActive = false
        isModelVisionCapable = false
        currentModelPath = null
        _sessionState.value = ModelSessionState()
    }
}
