package com.ghostassist.app.domain

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode {
    DARK,
    LIGHT
}

@Serializable
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    EN("en"),
    FR("fr"),
    AR("ar")
}

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val ghostPet: GhostPetSettings = GhostPetSettings(),
    val selectedEngine: EngineType = EngineType.LITERT_LM,
    val activeLocalModelPath: String? = null,
    val activeMmprojPath: String? = null,
    val preferredAccelerator: String = "GPU",
    val contextWindowTokens: Int = 8192,
    val apiPresets: List<ApiPreset> = defaultApiPresets(),
    val activePresetId: String = "openai-default",
    val localServerEnabled: Boolean = false,
    val localServerPort: Int = 8080,
    val wakeWordEnabled: Boolean = false,
    val screenAssistVisionEnabled: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,
    val ttsEnginePackage: String? = null,
    val ttsSpeechRate: Float = 1.0f
)

fun defaultApiPresets(): List<ApiPreset> = listOf(
    ApiPreset(
        id = "openai-default",
        name = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        modelId = "gpt-4o-mini",
        supportsVision = true
    ),
    ApiPreset(
        id = "ollama-local",
        name = "Ollama LAN",
        baseUrl = "http://127.0.0.1:11434/v1",
        modelId = "gemma3:4b",
        supportsVision = false
    )
)
