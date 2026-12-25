package com.ghostassist.app.ui.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.ApiPreset
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.LocalModelInfo
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ModelHubUiState(
    val showPresetDialog: Boolean = false,
    val editingPreset: ApiPreset? = null,
    val discoveredModels: List<String> = emptyList(),
    val isDiscovering: Boolean = false,
    val discoverError: String? = null,
    val pendingDeleteModel: LocalModelInfo? = null,
    val pendingDeletePreset: ApiPreset? = null,
    val statusBanner: String? = null,
    val isErrorBanner: Boolean = false
)

/**
 * ViewModel for [ModelHubScreen]. Holds NO Context, Activity, or View references.
 */
class ModelHubViewModel(
    private val settingsRepository: SettingsRepository,
    private val fetchModelsAction: suspend (baseUrl: String, apiKey: String) -> Result<List<String>>
) : ViewModel() {

    private val _uiState = MutableStateFlow(ModelHubUiState())
    val uiState: StateFlow<ModelHubUiState> = _uiState.asStateFlow()

    fun selectEngine(engine: EngineType) {
        viewModelScope.launch {
            try {
                settingsRepository.setSelectedEngine(engine)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed switching engine to $engine: ${t.message}", t)
                setBanner(t.message ?: "Engine switch failed", isError = true)
            }
        }
    }

    fun setAccelerator(accelerator: String) {
        viewModelScope.launch {
            try {
                settingsRepository.setPreferredAccelerator(accelerator)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed setting accelerator '$accelerator': ${t.message}", t)
            }
        }
    }

    fun setContextWindow(tokens: Int) {
        viewModelScope.launch {
            try {
                settingsRepository.setContextWindowTokens(tokens)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed setting context window $tokens: ${t.message}", t)
            }
        }
    }

    fun openAddPreset() {
        _uiState.update {
            it.copy(
                showPresetDialog = true,
                editingPreset = null,
                discoveredModels = emptyList(),
                discoverError = null
            )
        }
    }

    fun openEditPreset(preset: ApiPreset) {
        _uiState.update {
            it.copy(
                showPresetDialog = true,
                editingPreset = preset,
                discoveredModels = emptyList(),
                discoverError = null
            )
        }
    }

    fun dismissPresetDialog() {
        _uiState.update {
            it.copy(
                showPresetDialog = false,
                editingPreset = null,
                discoveredModels = emptyList(),
                discoverError = null
            )
        }
    }

    fun discoverModels(baseUrl: String, apiKey: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isDiscovering = true, discoverError = null, discoveredModels = emptyList()) }
            try {
                fetchModelsAction(baseUrl, apiKey).fold(
                    onSuccess = { models ->
                        _uiState.update {
                            it.copy(
                                isDiscovering = false,
                                discoveredModels = models,
                                discoverError = null
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isDiscovering = false,
                                discoverError = err.message ?: "Request failed"
                            )
                        }
                    }
                )
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed discovering cloud models: ${t.message}", t)
                _uiState.update {
                    it.copy(isDiscovering = false, discoverError = t.message ?: "Discovery failed")
                }
            }
        }
    }

    fun savePreset(
        existing: ApiPreset?,
        name: String,
        baseUrl: String,
        apiKey: String,
        modelId: String,
        supportsVision: Boolean
    ) {
        viewModelScope.launch {
            try {
                val preset = ApiPreset(
                    id = existing?.id ?: "preset-${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    baseUrl = baseUrl.trim().trimEnd('/'),
                    apiKey = apiKey.trim(),
                    modelId = modelId.trim(),
                    supportsVision = supportsVision
                )
                settingsRepository.upsertPreset(preset)
                dismissPresetDialog()
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed saving API preset: ${t.message}", t)
                _uiState.update { it.copy(discoverError = t.message) }
            }
        }
    }

    fun requestDeleteModel(model: LocalModelInfo) {
        _uiState.update { it.copy(pendingDeleteModel = model) }
    }

    fun dismissDeleteModel() {
        _uiState.update { it.copy(pendingDeleteModel = null) }
    }

    fun requestDeletePreset(preset: ApiPreset) {
        _uiState.update { it.copy(pendingDeletePreset = preset) }
    }

    fun dismissDeletePreset() {
        _uiState.update { it.copy(pendingDeletePreset = null) }
    }

    fun confirmDeletePreset() {
        val target = _uiState.value.pendingDeletePreset ?: return
        viewModelScope.launch {
            try {
                settingsRepository.deletePreset(target.id)
                _uiState.update { it.copy(pendingDeletePreset = null) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed deleting API preset '${target.id}': ${t.message}", t)
                _uiState.update { it.copy(pendingDeletePreset = null) }
                setBanner(t.message ?: "Delete preset failed", isError = true)
            }
        }
    }

    fun setBanner(message: String?, isError: Boolean = false) {
        _uiState.update { it.copy(statusBanner = message, isErrorBanner = isError) }
    }

    companion object {
        private const val TAG = "ModelHubVM"
    }
}
