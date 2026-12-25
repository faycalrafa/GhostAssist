package com.ghostassist.app.domain

import kotlinx.serialization.Serializable

@Serializable
enum class EngineType {
    LITERT_LM,
    LLAMA_CPP,
    CLOUD_OPENAI
}

@Serializable
enum class InferencePriority {
    INTERACTIVE,
    BACKGROUND_SUBAGENT
}

@Serializable
data class ApiPreset(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val modelId: String = "",
    val supportsVision: Boolean = false
)

@Serializable
data class LocalModelInfo(
    val name: String,
    val filePath: String,
    val engineType: EngineType,
    val sizeBytes: Long = 0L,
    val mmprojPath: String? = null,
    val supportsVision: Boolean = false
)

@Serializable
sealed interface ModelLoadingState {
    @Serializable
    data object Idle : ModelLoadingState

    @Serializable
    data class Loading(val modelName: String, val backend: String = "") : ModelLoadingState

    @Serializable
    data class Ready(
        val modelName: String,
        val engineType: EngineType,
        val backend: String = "CPU"
    ) : ModelLoadingState

    @Serializable
    data class Error(val message: String) : ModelLoadingState
}
