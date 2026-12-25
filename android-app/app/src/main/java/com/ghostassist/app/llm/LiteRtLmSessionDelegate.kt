package com.ghostassist.app.llm

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.ResponseCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Internal-storage path validation, backend probing (GPU -> CPU fallback),
 * and conversation config helpers for [LiteRtLmEngine].
 */
object LiteRtLmSessionDelegate {
    private const val TAG = "LiteRtLmSessionDelegate"

    data class EngineProbeResult(
        val engine: Engine?,
        val backend: String,
        val isVisionCapable: Boolean,
        val configuredContextTokens: Int = 8192
    )

    fun resolveInternalModelPath(
        context: Context,
        modelPath: String?,
        onProgress: (String, Float?, String?) -> Unit
    ): String? {
        if (modelPath.isNullOrBlank() || modelPath.startsWith("/proc/self/fd/")) {
            return null
        }
        val file = File(modelPath)
        if (!file.exists() || !file.canRead()) {
            onProgress("[WARN] Model file missing or unreadable: $modelPath", null, null)
            return null
        }
        val internalRoot = try {
            File(context.filesDir, "models").canonicalPath
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed resolving canonical internal models dir: ${t.message}", t)
            File(context.filesDir, "models").absolutePath
        }
        val canonicalModel = try {
            file.canonicalPath
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed resolving canonical model path: ${t.message}", t)
            file.absolutePath
        }
        if (!canonicalModel.startsWith(internalRoot)) {
            val msg = "Rejecting LiteRT-LM model outside internal storage ($internalRoot): $canonicalModel"
            AppLogger.w(TAG, msg)
            onProgress("[ERROR] $msg", null, null)
            return null
        }
        val sizeMb = file.length() / (1024 * 1024)
        onProgress("Internal model verified: ${file.name} ($sizeMb MB)", 0.25f, "Mapping tensors...")
        return canonicalModel
    }

    fun checkVisionEncoder(effectivePath: String): Boolean {
        return try {
            File(effectivePath).inputStream().use { input ->
                val headerBuffer = ByteArray(32_768)
                val read = input.read(headerBuffer)
                if (read > 0) {
                    String(headerBuffer, 0, read, Charsets.ISO_8859_1).contains("tf_lite_vision_encoder")
                } else {
                    false
                }
            }
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Model header inspection notice: ${t.message}")
            false
        }
    }

    suspend fun probeAndSelectEngine(
        context: Context,
        modelPath: String,
        preferredAccelerator: String,
        hasVisionEncoder: Boolean,
        effectiveTimeout: Long,
        maxContextTokens: Int = 8192,
        onProgress: (String, Float?, String?) -> Unit
    ): EngineProbeResult {
        val wantsGpu = preferredAccelerator.equals("GPU", ignoreCase = true) ||
            preferredAccelerator.equals("AUTO", ignoreCase = true)
        var activeEng: Engine? = null
        var resolvedBackend = ""
        var actualVisionCapable = false

        if (wantsGpu) {
            onProgress(
                "Probing GPU backend (Vulkan/OpenCL, capacity: $maxContextTokens tokens)...",
                0.45f,
                "Compiling GPU shaders..."
            )
            try {
                val (gpuEng, isVision) = tryCreateAndInitEngine(
                    context = context,
                    modelPath = modelPath,
                    backend = Backend.GPU(),
                    enableVision = hasVisionEncoder,
                    backendLabel = "GPU",
                    timeoutMs = effectiveTimeout,
                    maxNumTokens = maxContextTokens,
                    onProgress = onProgress
                )
                if (gpuEng != null) {
                    activeEng = gpuEng
                    resolvedBackend = "GPU (Vulkan/OpenCL)"
                    actualVisionCapable = isVision
                } else {
                    onProgress(
                        "[WARN] GPU liveliness probe failed. Falling back to CPU (XNNPACK)...",
                        0.6f,
                        "Falling back to CPU..."
                    )
                }
            } catch (gpuEx: Throwable) {
                AppLogger.w(TAG, "GPU compilation failed, falling back to CPU: ${gpuEx.message}", gpuEx)
                onProgress(
                    "[WARN] GPU init failed (${gpuEx.message}). Falling back to CPU (XNNPACK)...",
                    0.6f,
                    "Falling back to CPU..."
                )
            }
        }

        if (activeEng == null) {
            onProgress(
                "Initializing CPU backend (XNNPACK, capacity: $maxContextTokens tokens)...",
                0.75f,
                "Compiling CPU tensors..."
            )
            try {
                val (cpuEng, isVision) = tryCreateAndInitEngine(
                    context = context,
                    modelPath = modelPath,
                    backend = Backend.CPU(),
                    enableVision = hasVisionEncoder,
                    backendLabel = "CPU",
                    timeoutMs = effectiveTimeout,
                    maxNumTokens = maxContextTokens,
                    onProgress = onProgress
                )
                if (cpuEng != null) {
                    activeEng = cpuEng
                    resolvedBackend = "CPU (XNNPACK)"
                    actualVisionCapable = isVision
                } else {
                    onProgress("[ERROR] CPU liveliness probe failed.", null, null)
                }
            } catch (cpuEx: Throwable) {
                AppLogger.e(TAG, "CPU initialization failed: ${cpuEx.message}", cpuEx)
                onProgress("[ERROR] CPU LiteRT-LM init failed: ${cpuEx.message}", null, null)
            }
        }

        return EngineProbeResult(activeEng, resolvedBackend, actualVisionCapable, maxContextTokens)
    }

    private suspend fun tryCreateAndInitEngine(
        context: Context,
        modelPath: String,
        backend: Backend,
        enableVision: Boolean,
        backendLabel: String,
        timeoutMs: Long,
        maxNumTokens: Int,
        onProgress: (String, Float?, String?) -> Unit
    ): Pair<Engine?, Boolean> {
        val config = EngineConfig(
            modelPath = modelPath,
            backend = backend,
            visionBackend = if (enableVision) backend else null,
            maxNumTokens = maxNumTokens,
            cacheDir = context.cacheDir.absolutePath
        )
        val eng = Engine(config)
        return try {
            eng.initialize()
            onProgress(
                "Native $backendLabel init succeeded. Probing liveliness (${timeoutMs}ms)...",
                0.65f,
                "Testing $backendLabel session..."
            )
            if (testEngineLiveliness(eng, backendLabel, timeoutMs, onProgress)) {
                Pair(eng, enableVision)
            } else {
                safeCloseEngine(eng)
                Pair(null, false)
            }
        } catch (initEx: Throwable) {
            safeCloseEngine(eng)
            val msg = initEx.message.orEmpty()
            val visionMissing = msg.contains("tf_lite_vision_encoder", ignoreCase = true) ||
                msg.contains("NOT_FOUND", ignoreCase = true)
            if (enableVision && visionMissing) {
                onProgress(
                    "[INFO] Retrying text-only mode on $backendLabel...",
                    0.6f,
                    "Falling back to text-only..."
                )
                val textEng = Engine(
                    EngineConfig(
                        modelPath = modelPath,
                        backend = backend,
                        visionBackend = null,
                        maxNumTokens = maxNumTokens,
                        cacheDir = context.cacheDir.absolutePath
                    )
                )
                try {
                    textEng.initialize()
                    if (testEngineLiveliness(textEng, backendLabel, timeoutMs, onProgress)) {
                        Pair(textEng, false)
                    } else {
                        safeCloseEngine(textEng)
                        Pair(null, false)
                    }
                } catch (textEx: Throwable) {
                    safeCloseEngine(textEng)
                    AppLogger.w(TAG, "Text-only fallback failed on $backendLabel: ${textEx.message}", textEx)
                    throw textEx
                }
            } else {
                throw initEx
            }
        }
    }

    private suspend fun testEngineLiveliness(
        eng: Engine,
        backendLabel: String,
        timeoutMs: Long,
        onProgress: (String, Float?, String?) -> Unit
    ): Boolean {
        val prompt = "<start_of_turn>user\nReply with one word: ready.<end_of_turn>\n<start_of_turn>model\n"
        val startMs = System.currentTimeMillis()
        var tokenCount = 0
        val sb = StringBuilder()

        return try {
            val session = eng.createSession()
            try {
                val deferred = CompletableDeferred<Unit>()
                session.generateContentStream(
                    listOf(InputData.Text(prompt)),
                    object : ResponseCallback {
                        override fun onNext(response: String) {
                            tokenCount++
                            sb.append(LlmSessionFactory.sanitizeNoThinking(response))
                        }

                        override fun onDone() {
                            deferred.complete(Unit)
                        }

                        override fun onError(throwable: Throwable) {
                            AppLogger.w(TAG, "[$backendLabel] Probe stream error: ${throwable.message}", throwable)
                            deferred.completeExceptionally(throwable)
                        }
                    }
                )
                withTimeout(timeoutMs) { deferred.await() }
                val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                onProgress(
                    "[SUCCESS] $backendLabel verified alive ($tokenCount tokens in ${elapsed}ms).",
                    null,
                    null
                )
                true
            } finally {
                try {
                    session.close()
                } catch (t: Throwable) {
                    AppLogger.w(TAG, "Error closing probe session: ${t.message}", t)
                }
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Liveliness probe failed on $backendLabel: ${t.message}", t)
            onProgress("[WARN] $backendLabel liveliness check failed: ${t.message}", null, null)
            false
        }
    }

    private fun safeCloseEngine(engine: Engine) {
        try {
            engine.close()
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Error closing LiteRT-LM engine: ${t.message}", t)
        }
    }

    fun preparePngBytes(imageBytes: ByteArray): ByteArray {
        return try {
            val bmp = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            if (bmp != null) {
                val stream = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
                stream.toByteArray()
            } else {
                imageBytes
            }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Image PNG conversion fallback: ${t.message}", t)
            imageBytes
        }
    }

    fun buildConversationConfig(
        tokenCapacity: Int,
        activeBackend: String,
        temperature: Float?
    ): ConversationConfig {
        val maxOutTokens = 1024.coerceIn(64, tokenCapacity.coerceAtLeast(64))
        val effTemp = (temperature ?: 0.7f).toDouble()
        val sampler = if (activeBackend.contains("GPU") || activeBackend.contains("CPU")) {
            SamplerConfig(topK = 40, topP = 0.95, temperature = effTemp)
        } else {
            null
        }
        return ConversationConfig(
            samplerConfig = sampler,
            maxOutputToken = maxOutTokens,
            thinkingConfig = ThinkingConfig(false, 0)
        )
    }

    fun sanitizeControlTokens(text: String): String = LlmSessionFactory.sanitizeControlTokens(text)

    fun sanitizeNoThinking(text: String): String = LlmSessionFactory.sanitizeNoThinking(text)
}
