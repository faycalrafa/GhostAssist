package com.ghostassist.app.llm

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.NativeFlightRecorder
import kotlinx.coroutines.CancellationException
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
import org.nehuatl.llamacpp.LlamaContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * On-device llama.cpp GGUF inference engine enforcing internal storage models (`filesDir/models/`),
 * automatic GPU -> CPU fallback, and safe detached FD ownership handling.
 */
class LlamaCppEngine(private val context: Context) : LlmEngine {

    private val TAG = "LlamaCppEngine"
    private val engineMutex = Mutex()

    private var nativeContext: LlamaContext? = null
    private var nativeHandle: Long = 0L
    private var currentModelPath: String? = null
    private var currentModelName: String = "No Model Loaded"
    private var currentMmprojPath: String? = null
    @Volatile
    private var isSessionActive = false
    @Volatile
    private var isModelVisionCapable = false
    @Volatile
    private var activeBackend = "llama.cpp (CPU/NEON)"

    private val _sessionState = MutableStateFlow(ModelSessionState())
    val sessionState: StateFlow<ModelSessionState> = _sessionState.asStateFlow()

    private val _loadingProgress = MutableStateFlow(ModelLoadingProgress())
    val loadingProgress: StateFlow<ModelLoadingProgress> = _loadingProgress.asStateFlow()

    private val _lastMetrics = MutableStateFlow<InferenceMetrics?>(null)
    val lastMetrics: StateFlow<InferenceMetrics?> = _lastMetrics.asStateFlow()

    override val maxContextTokens: Int
        get() = try {
            SettingsRepository.getInstance(context).current.contextWindowTokens
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Using default llama.cpp context window: ${t.message}")
            4096
        }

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
        initialize(modelPath = modelPath, modelName = null, mmprojPath = null, preferredAccelerator = null)

    suspend fun initialize(
        modelPath: String?,
        modelName: String? = null,
        mmprojPath: String? = null,
        preferredAccelerator: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        engineMutex.withLock {
            _loadingProgress.value = ModelLoadingProgress(
                isLoading = true,
                progress = 0.05f,
                statusText = "Preparing GGUF model..."
            )
            val startTime = System.currentTimeMillis()
            try {
                val settings = try {
                    SettingsRepository.getInstance(context).current
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "Falling back to defaults for llama.cpp settings: ${t.message}", t)
                    null
                }
                val accelerator = preferredAccelerator ?: settings?.preferredAccelerator ?: "AUTO"
                val contextTokens = (settings?.contextWindowTokens ?: 4096).coerceIn(1024, 32768)
                val effectiveName = modelName ?: modelPath?.let { File(it).name } ?: "GGUF Model"

                addProgressLog("Initializing llama.cpp: $effectiveName (accelerator=$accelerator)", 0.1f)
                unloadInternal()

                val effectivePath = LlamaCppFileResolver.resolveInternalModelPath(context, modelPath)
                if (effectivePath == null) {
                    addProgressLog("[ERROR] GGUF model must reside inside internal storage.")
                    _loadingProgress.update { it.copy(isLoading = false, error = "Invalid internal model path") }
                    return@withLock false
                }

                currentModelPath = effectivePath
                currentModelName = effectiveName
                val effectiveMmproj = LlamaCppFileResolver.resolveMmprojPath(context, mmprojPath)
                currentMmprojPath = effectiveMmproj
                isModelVisionCapable = effectiveMmproj != null

                val detectedType = LlamaCppFileResolver.inspectFileHeader(effectivePath)
                addProgressLog("Detected format: ${detectedType.displayName}", 0.35f)

                if (!LlamaCppBridge.isLibraryLoaded()) {
                    addProgressLog("[ERROR] Native llama.cpp library unavailable.")
                    _loadingProgress.update { it.copy(isLoading = false, error = "Native llama.cpp unavailable") }
                    return@withLock false
                }

                val nThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
                val layerAttempts = when {
                    accelerator.equals("CPU", ignoreCase = true) -> listOf(0)
                    accelerator.equals("GPU", ignoreCase = true) -> listOf(99, 0)
                    else -> listOf(33, 0)
                }

                var initialized = false
                for (gpuLayers in layerAttempts) {
                    val backendLabel = if (gpuLayers > 0) "llama.cpp (Vulkan/GPU)" else "llama.cpp (CPU/NEON)"
                    addProgressLog("Attempting $backendLabel (threads=$nThreads, gpuLayers=$gpuLayers)...", 0.65f)
                    val ctx = tryOpenNativeContext(effectivePath, effectiveMmproj, contextTokens, nThreads, gpuLayers)
                    if (ctx != null && ctx.context != 0L) {
                        nativeContext = ctx
                        nativeHandle = ctx.context
                        activeBackend = backendLabel
                        isSessionActive = true
                        initialized = true
                        break
                    } else if (gpuLayers > 0) {
                        addProgressLog("[WARN] GPU init failed; falling back to CPU...")
                    }
                }

                val elapsed = System.currentTimeMillis() - startTime
                if (!initialized) {
                    _loadingProgress.update { it.copy(isLoading = false, success = false, error = "Native init failed") }
                    _sessionState.value = ModelSessionState(isLoaded = false, modelName = currentModelName, backend = "Failed")
                    false
                } else {
                    addProgressLog("llama.cpp active on $activeBackend in ${elapsed}ms.", 1.0f, "Model Ready")
                    _loadingProgress.update { it.copy(isLoading = false, success = true, error = null) }
                    _sessionState.value = ModelSessionState(
                        isLoaded = true,
                        modelName = currentModelName,
                        modelPath = currentModelPath,
                        backend = activeBackend,
                        isVisionCapable = isModelVisionCapable
                    )
                    true
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed initializing llama.cpp model: ${t.message}", t)
                _loadingProgress.update { it.copy(isLoading = false, success = false, error = t.message) }
                false
            }
        }
    }

    private fun tryOpenNativeContext(
        effectivePath: String,
        mmprojPath: String?,
        nCtx: Int,
        nThreads: Int,
        nGpuLayers: Int
    ): LlamaContext? {
        var modelFd = -1
        var mmprojFd = -1
        return try {
            modelFd = LlamaCppFileResolver.openDetachedFd(effectivePath)
            if (modelFd == -1) return null

            if (mmprojPath != null) {
                mmprojFd = LlamaCppFileResolver.openDetachedFd(mmprojPath)
                if (mmprojFd == -1) {
                    isModelVisionCapable = false
                }
            }

            val params = mutableMapOf<String, Any>(
                "model" to Uri.fromFile(File(effectivePath)).toString(),
                "model_fd" to modelFd,
                "n_ctx" to nCtx,
                "n_batch" to 512,
                "n_threads" to nThreads,
                "n_gpu_layers" to nGpuLayers,
                "use_mmap" to true,
                "use_mlock" to false
            )
            if (mmprojFd != -1) {
                params["mmproj_fd"] = mmprojFd
            }

            // Ownership of detached FDs transfers into native librnllama.
            modelFd = -1
            mmprojFd = -1
            LlamaContext(1, params)
        } catch (t: Throwable) {
            AppLogger.w(TAG, "LlamaContext open failed (gpuLayers=$nGpuLayers): ${t.message}", t)
            null
        } finally {
            LlamaCppFileResolver.safelyCloseDetachedFd(modelFd)
            LlamaCppFileResolver.safelyCloseDetachedFd(mmprojFd)
        }
    }

    override fun generateStream(
        prompt: String,
        systemInstruction: String?,
        imageBytes: ByteArray?,
        temperature: Float?
    ): Flow<String> = channelFlow {
        engineMutex.withLock {
            val ctx = nativeContext
            if (!isLoaded() || ctx == null) {
                AppLogger.w(TAG, "No llama.cpp model loaded. Rejecting inference.")
                send("[Error: No llama.cpp model is loaded. Load a .gguf model in Model Hub.]")
                return@withLock
            }

            NativeFlightRecorder.recordFlightStart(context, "LLAMA_CPP_INFERENCE", currentModelName, activeBackend)
            var tempImageFile: File? = null
            val imageFds = mutableListOf<Int>()
            try {
                val fullPrompt = buildString {
                    if (!systemInstruction.isNullOrBlank()) {
                        append("<|im_start|>system\n${systemInstruction.trim()}<|im_end|>\n")
                    }
                    append("<|im_start|>user\n$prompt<|im_end|>\n<|im_start|>assistant\n")
                }

                if (imageBytes != null && imageBytes.isNotEmpty() && isModelVisionCapable) {
                    try {
                        val imgFile = File(context.cacheDir, "llama_img_${System.currentTimeMillis()}.bin")
                        imgFile.writeBytes(imageBytes)
                        tempImageFile = imgFile
                        imageFds.add(ParcelFileDescriptor.open(imgFile, ParcelFileDescriptor.MODE_READ_ONLY).detachFd())
                    } catch (t: Throwable) {
                        AppLogger.w(TAG, "Failed creating vision image FD: ${t.message}", t)
                    }
                }

                var emittedAnyToken = false
                ctx.setTokenCallback { token ->
                    emittedAnyToken = true
                    trySend(token)
                }

                val completionParams = mutableMapOf<String, Any>(
                    "prompt" to fullPrompt,
                    "emit_partial_completion" to true,
                    "n_predict" to 1024,
                    "temperature" to (temperature ?: 0.7f),
                    "top_p" to 0.95f,
                    "top_k" to 40,
                    "stop" to listOf("<|im_end|>", "<|endoftext|>", "</s>", "<end_of_turn>", "<|end_of_turn|>", "<|eot_id|>")
                )
                if (imageFds.isNotEmpty()) {
                    completionParams["image_fds"] = imageFds
                }

                val result = ctx.completion(completionParams)
                if (!emittedAnyToken) {
                    val textResult = (result["text"] as? String).orEmpty()
                    if (textResult.isNotBlank()) send(textResult)
                }
            } catch (ce: CancellationException) {
                try {
                    ctx.stopCompletion()
                } catch (t: Throwable) {
                    AppLogger.d(TAG, "Stop completion on cancel: ${t.message}")
                }
                throw ce
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Native llama.cpp generation error: ${t.message}", t)
                send("\n[llama.cpp Error: ${t.message ?: "Generation failure"}]")
            } finally {
                try {
                    ctx.setTokenCallback { }
                } catch (t: Throwable) {
                    AppLogger.d(TAG, "Clear token callback: ${t.message}")
                }
                imageFds.forEach { LlamaCppFileResolver.safelyCloseDetachedFd(it) }
                imageFds.clear()
                try {
                    tempImageFile?.delete()
                } catch (t: Throwable) {
                    AppLogger.d(TAG, "Delete temp image file: ${t.message}")
                }
                NativeFlightRecorder.recordFlightEnd(context)
            }
        }
    }.flowOn(Dispatchers.IO)

    fun generateStreamWithMetrics(
        prompt: String,
        systemInstruction: String? = null,
        imageBytes: ByteArray? = null,
        temperature: Float? = null,
        onMetricsUpdated: ((InferenceMetrics) -> Unit)? = null
    ): Flow<String> = channelFlow {
        val startTime = System.currentTimeMillis()
        var firstTokenTime: Long? = null
        var tokenCount = 0

        generateStream(prompt, systemInstruction, imageBytes, temperature).collect { chunk ->
            if (firstTokenTime == null && chunk.isNotBlank()) {
                firstTokenTime = System.currentTimeMillis()
            }
            tokenCount += chunk.split(Regex("\\s+")).count { it.isNotEmpty() }.coerceAtLeast(1)
            val now = System.currentTimeMillis()
            val totalSec = ((now - startTime) / 1000.0).coerceAtLeast(0.001)
            val metrics = InferenceMetrics(
                tokensPerSecond = (tokenCount / totalSec).toFloat(),
                timeToFirstTokenMs = (firstTokenTime ?: now) - startTime,
                tokenCount = tokenCount,
                totalDurationMs = now - startTime,
                activeBackend = activeBackend,
                modelName = currentModelName
            )
            _lastMetrics.value = metrics
            onMetricsUpdated?.invoke(metrics)
            send(chunk)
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

    override fun isLoaded(): Boolean = isSessionActive && nativeContext != null
    fun getActiveBackend(): String = activeBackend
    fun getActiveModelName(): String = currentModelName

    override suspend fun unload() = withContext(Dispatchers.IO) {
        engineMutex.withLock { unloadInternal() }
    }

    private fun unloadInternal() {
        val ctx = nativeContext
        if (ctx != null) {
            try {
                ctx.stopCompletion()
                ctx.release()
                AppLogger.i(TAG, "Released native LlamaContext (handle=$nativeHandle)")
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Error releasing native LlamaContext: ${t.message}", t)
            }
            nativeContext = null
            nativeHandle = 0L
        }
        isSessionActive = false
        isModelVisionCapable = false
        currentModelPath = null
        currentMmprojPath = null
        currentModelName = "No Model Loaded"
        _sessionState.value = ModelSessionState()
        _loadingProgress.value = ModelLoadingProgress()
    }
}
