package com.ghostassist.app.data

import android.content.Context
import com.ghostassist.app.domain.ApiPreset
import com.ghostassist.app.domain.AppLanguage
import com.ghostassist.app.domain.AppSettings
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.GhostPetSettings
import com.ghostassist.app.domain.ThemeMode
import com.ghostassist.app.domain.defaultApiPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Atomic JSON-backed repository for [AppSettings]. Never holds Activity or View references.
 * All disk IO runs on [Dispatchers.IO] guarded by a [Mutex].
 */
class SettingsRepository(baseDir: File) {
    private val store = AtomicJsonStore(File(baseDir, SETTINGS_FILE_NAME))
    private val mutex = Mutex()
    private var loadedFromDisk = false

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings
        get() = _settings.value

    suspend fun load(): AppSettings = withContext(Dispatchers.IO) {
        mutex.withLock {
            loadLocked()
        }
    }

    suspend fun save(updated: AppSettings): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalized = normalize(updated)
            _settings.value = normalized
            loadedFromDisk = true
            store.write(AppSettings.serializer(), normalized)
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings): AppSettings =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureLoadedLocked()
                val updated = normalize(transform(_settings.value))
                _settings.value = updated
                val persisted = store.write(AppSettings.serializer(), updated)
                if (!persisted) {
                    logDataWarn(TAG, "Failed persisting updated settings to $SETTINGS_FILE_NAME")
                }
                updated
            }
        }

    suspend fun setThemeMode(themeMode: ThemeMode): AppSettings =
        update { it.copy(themeMode = themeMode) }

    suspend fun setLanguage(language: AppLanguage): AppSettings =
        update { it.copy(language = language) }

    suspend fun updateGhostPet(transform: (GhostPetSettings) -> GhostPetSettings): AppSettings =
        update { it.copy(ghostPet = transform(it.ghostPet)) }

    suspend fun setSelectedEngine(engine: EngineType): AppSettings =
        update { it.copy(selectedEngine = engine) }

    suspend fun setLocalModel(modelPath: String?, mmprojPath: String? = null): AppSettings =
        update { it.copy(activeLocalModelPath = modelPath, activeMmprojPath = mmprojPath) }

    suspend fun setPreferredAccelerator(accelerator: String): AppSettings =
        update { it.copy(preferredAccelerator = accelerator) }

    suspend fun setContextWindowTokens(tokens: Int): AppSettings =
        update { it.copy(contextWindowTokens = tokens.coerceAtLeast(512)) }

    suspend fun setLocalServer(enabled: Boolean, port: Int): AppSettings =
        update { it.copy(localServerEnabled = enabled, localServerPort = port.coerceIn(1024, 65535)) }

    suspend fun setWakeWordEnabled(enabled: Boolean): AppSettings =
        update { it.copy(wakeWordEnabled = enabled) }

    suspend fun setScreenAssistVisionEnabled(enabled: Boolean): AppSettings =
        update { it.copy(screenAssistVisionEnabled = enabled) }

    suspend fun setOnboardingCompleted(completed: Boolean): AppSettings =
        update { it.copy(hasCompletedOnboarding = completed) }

    suspend fun setTtsEnginePackage(packageName: String?): AppSettings =
        update { it.copy(ttsEnginePackage = packageName?.trim()?.takeIf { v -> v.isNotEmpty() }) }

    suspend fun setTtsSpeechRate(rate: Float): AppSettings =
        update { it.copy(ttsSpeechRate = rate.coerceIn(0.5f, 2.0f)) }

    /**
     * Switches the active Cloud API preset without modifying any preset's stored API key.
     */
    suspend fun selectPreset(presetId: String): AppSettings = update { state ->
        if (state.apiPresets.any { it.id == presetId }) {
            state.copy(activePresetId = presetId)
        } else {
            logDataWarn(TAG, "Ignoring selectPreset for unknown presetId=$presetId")
            state
        }
    }

    /**
     * Adds or updates a single [ApiPreset] while preserving every other preset verbatim,
     * including their API keys.
     */
    suspend fun upsertPreset(preset: ApiPreset): AppSettings = update { state ->
        val existingIndex = state.apiPresets.indexOfFirst { it.id == preset.id }
        val updatedPresets = if (existingIndex >= 0) {
            state.apiPresets.toMutableList().apply { set(existingIndex, preset) }
        } else {
            state.apiPresets + preset
        }
        state.copy(apiPresets = updatedPresets)
    }

    /**
     * Transforms only the preset matching [presetId], leaving all other presets and keys intact.
     */
    suspend fun updatePreset(
        presetId: String,
        transform: (ApiPreset) -> ApiPreset
    ): AppSettings = update { state ->
        val updatedPresets = state.apiPresets.map { preset ->
            if (preset.id == presetId) transform(preset) else preset
        }
        state.copy(apiPresets = updatedPresets)
    }

    /**
     * Deletes a preset while keeping at least one preset available and preserving all remaining
     * presets' API keys.
     */
    suspend fun deletePreset(presetId: String): AppSettings = update { state ->
        if (state.apiPresets.size <= 1) {
            logDataWarn(TAG, "Refusing to delete the last remaining API preset ($presetId)")
            return@update state
        }
        val remaining = state.apiPresets.filterNot { it.id == presetId }
        if (remaining.size == state.apiPresets.size) {
            return@update state
        }
        val nextActiveId = if (state.activePresetId == presetId) {
            remaining.first().id
        } else {
            state.activePresetId
        }
        state.copy(apiPresets = remaining, activePresetId = nextActiveId)
    }

    fun getActivePreset(state: AppSettings = _settings.value): ApiPreset? =
        state.apiPresets.firstOrNull { it.id == state.activePresetId }
            ?: state.apiPresets.firstOrNull()

    private suspend fun ensureLoadedLocked() {
        if (!loadedFromDisk) {
            loadLocked()
        }
    }

    private suspend fun loadLocked(): AppSettings {
        val loaded = store.readOrDefault(AppSettings.serializer()) { AppSettings() }
        val normalized = normalize(loaded)
        _settings.value = normalized
        loadedFromDisk = true
        return normalized
    }

    private fun normalize(settings: AppSettings): AppSettings {
        val safePresets = settings.apiPresets.ifEmpty { defaultApiPresets() }
        val safeActiveId = if (safePresets.any { it.id == settings.activePresetId }) {
            settings.activePresetId
        } else {
            safePresets.first().id
        }
        val pet = settings.ghostPet
        val clampedPet = pet.copy(
            typingPosXFraction = pet.typingPosXFraction?.coerceIn(0.05f, 0.95f),
            typingPosYFraction = pet.typingPosYFraction?.coerceIn(0.08f, 0.90f)
        )
        return settings.copy(
            ghostPet = clampedPet,
            apiPresets = safePresets,
            activePresetId = safeActiveId,
            contextWindowTokens = settings.contextWindowTokens.coerceAtLeast(512),
            localServerPort = settings.localServerPort.coerceIn(1024, 65535),
            ttsEnginePackage = settings.ttsEnginePackage?.trim()?.takeIf { it.isNotEmpty() },
            ttsSpeechRate = settings.ttsSpeechRate.coerceIn(0.5f, 2.0f)
        )
    }

    companion object {
        private const val TAG = "SettingsRepository"
        const val SETTINGS_FILE_NAME = "app_settings.json"

        @Volatile
        private var instance: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository =
            instance ?: synchronized(this) {
                instance ?: SettingsRepository(context.applicationContext.filesDir).also {
                    instance = it
                }
            }
    }
}
