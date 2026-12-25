package com.ghostassist.app.llm

import kotlinx.coroutines.flow.Flow

interface LlmEngine {
    /**
     * Initializes the engine with the specified model file path or configuration.
     * Returns true if successfully loaded and ready for inference.
     */
    suspend fun initialize(modelPath: String? = null): Boolean

    /**
     * Streams inference tokens token-by-token.
     */
    fun generateStream(
        prompt: String,
        systemInstruction: String? = null,
        imageBytes: ByteArray? = null,
        temperature: Float? = null
    ): Flow<String>

    /**
     * Generates the complete inference result as a single string.
     */
    suspend fun generate(
        prompt: String,
        systemInstruction: String? = null,
        imageBytes: ByteArray? = null,
        temperature: Float? = null
    ): String

    /**
     * Checks if the model or client session is currently active and ready.
     */
    fun isLoaded(): Boolean

    /**
     * Whether the active model session supports multimodal/visual image inputs.
     */
    val isVisionCapable: Boolean
        get() = false

    /**
     * The hardware or API context window capacity in tokens.
     */
    val maxContextTokens: Int
        get() = 8192

    /**
     * Releases any GPU or native model resources.
     */
    suspend fun unload()
}

/**
 * Performance telemetry for real-time and post-generation execution.
 */
data class InferenceMetrics(
    val timeToFirstTokenMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val tokenCount: Int = 0,
    val tokensPerSecond: Float = 0f,
    val activeBackend: String = "GPU (Vulkan/OpenCL)",
    val modelName: String = ""
)

data class ModelSessionState(
    val isLoaded: Boolean = false,
    val modelName: String = "No Model Loaded",
    val modelPath: String? = null,
    val backend: String = "None",
    val isVisionCapable: Boolean = false
)

data class ModelLoadingProgress(
    val isLoading: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = "Idle",
    val logLines: List<String> = emptyList(),
    val error: String? = null,
    val success: Boolean = false
)

enum class ModelFileType(val displayName: String) {
    LITERT_LM("LiteRT-LM"),
    GGUF("GGUF (llama.cpp)"),
    UNKNOWN("Unknown");

    companion object {
        fun detect(fileName: String, headerBytes: ByteArray? = null): ModelFileType {
            if (headerBytes != null && headerBytes.size >= 4) {
                val isGgufMagic =
                    headerBytes[0] == 'G'.code.toByte() &&
                        headerBytes[1] == 'G'.code.toByte() &&
                        headerBytes[2] == 'U'.code.toByte() &&
                        headerBytes[3] == 'F'.code.toByte()
                if (isGgufMagic) return GGUF
            }
            val lower = fileName.lowercase()
            return when {
                lower.endsWith(".gguf") -> GGUF
                lower.endsWith(".litertlm") || lower.endsWith(".tflite") || lower.endsWith(".task") -> LITERT_LM
                else -> UNKNOWN
            }
        }
    }
}
