package com.ghostassist.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class FactoriesHubUiState(
    val factories: List<IcmFactory> = emptyList(),
    val isLoading: Boolean = true,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val startRunTarget: IcmFactory? = null,
    val showNewFactoryDialog: Boolean = false,
    val cloneTarget: IcmFactory? = null,
    val deleteTarget: IcmFactory? = null
)

/**
 * ViewModel for [FactoriesHubScreen]. Holds zero Context, Activity, or View references.
 */
class FactoriesHubViewModel(
    private val factoryRepository: FactoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FactoriesHubUiState())
    val uiState: StateFlow<FactoriesHubUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            factoryRepository.factories.collect { list ->
                _uiState.update { it.copy(factories = list) }
            }
        }
        initialize()
    }

    fun initialize() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val seeded = factoryRepository.initializeIfEmpty()
                _uiState.update { it.copy(factories = seeded, isLoading = false) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed loading factories: ${t.message}", t)
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = t.message ?: "Failed loading factories")
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val list = factoryRepository.refresh()
                _uiState.update { it.copy(factories = list, isLoading = false) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed refreshing factories: ${t.message}", t)
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = t.message ?: "Failed refreshing factories")
                }
            }
        }
    }

    fun createFactory(
        name: String,
        slugInput: String,
        description: String,
        onCreated: (IcmFactory) -> Unit
    ) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val safeSlug = sanitizeSlug(slugInput.ifBlank { cleanName })
        viewModelScope.launch {
            try {
                val newFactory = IcmFactory(
                    slug = safeSlug,
                    name = cleanName,
                    description = description.trim(),
                    triggerCommand = ":icm:$safeSlug",
                    builtIn = false
                )
                factoryRepository.saveFactory(newFactory)
                    .onSuccess { saved ->
                        _uiState.update { it.copy(showNewFactoryDialog = false, errorMessage = null) }
                        onCreated(saved)
                    }
                    .onFailure { err ->
                        AppLogger.e(TAG, "Failed creating factory '$safeSlug': ${err.message}", err)
                        _uiState.update { it.copy(errorMessage = err.message) }
                    }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error creating factory: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun cloneFactory(sourceSlug: String, newName: String) {
        viewModelScope.launch {
            try {
                factoryRepository.cloneFactory(sourceSlug, newName)
                    .onSuccess { cloned ->
                        _uiState.update {
                            it.copy(
                                cloneTarget = null,
                                statusMessage = cloned.name,
                                errorMessage = null
                            )
                        }
                    }
                    .onFailure { err ->
                        AppLogger.e(TAG, "Failed cloning factory '$sourceSlug': ${err.message}", err)
                        _uiState.update { it.copy(cloneTarget = null, errorMessage = err.message) }
                    }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error cloning factory: ${t.message}", t)
                _uiState.update { it.copy(cloneTarget = null, errorMessage = t.message) }
            }
        }
    }

    fun deleteFactory(slug: String) {
        viewModelScope.launch {
            try {
                factoryRepository.deleteFactory(slug)
                    .onSuccess {
                        _uiState.update { it.copy(deleteTarget = null, errorMessage = null) }
                    }
                    .onFailure { err ->
                        AppLogger.e(TAG, "Failed deleting factory '$slug': ${err.message}", err)
                        _uiState.update { it.copy(deleteTarget = null, errorMessage = err.message) }
                    }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error deleting factory: ${t.message}", t)
                _uiState.update { it.copy(deleteTarget = null, errorMessage = t.message) }
            }
        }
    }

    fun exportFactoryZip(slug: String, destFile: File, onComplete: (Result<File>) -> Unit) {
        viewModelScope.launch {
            try {
                val result = factoryRepository.exportFactoryZip(slug, destFile)
                result.onFailure { err ->
                    AppLogger.e(TAG, "Failed exporting '$slug': ${err.message}", err)
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
                onComplete(result)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error exporting '$slug': ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
                onComplete(Result.failure(t))
            }
        }
    }

    fun importFactoryZip(zipFile: File, overwrite: Boolean = true, onComplete: (Result<IcmFactory>) -> Unit) {
        viewModelScope.launch {
            try {
                val result = factoryRepository.importFactoryZip(zipFile, overwrite = overwrite)
                result.onSuccess { imported ->
                    _uiState.update { it.copy(statusMessage = imported.name, errorMessage = null) }
                }.onFailure { err ->
                    AppLogger.e(TAG, "Failed importing ZIP: ${err.message}", err)
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
                onComplete(result)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error importing ZIP: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
                onComplete(Result.failure(t))
            }
        }
    }

    fun openStartRun(factory: IcmFactory) = _uiState.update { it.copy(startRunTarget = factory) }
    fun dismissStartRun() = _uiState.update { it.copy(startRunTarget = null) }
    fun openNewFactoryDialog() = _uiState.update { it.copy(showNewFactoryDialog = true) }
    fun dismissNewFactoryDialog() = _uiState.update { it.copy(showNewFactoryDialog = false) }
    fun requestClone(factory: IcmFactory) = _uiState.update { it.copy(cloneTarget = factory) }
    fun dismissClone() = _uiState.update { it.copy(cloneTarget = null) }
    fun requestDelete(factory: IcmFactory) = _uiState.update { it.copy(deleteTarget = factory) }
    fun dismissDelete() = _uiState.update { it.copy(deleteTarget = null) }
    fun showMessage(msg: String) = _uiState.update { it.copy(statusMessage = msg, errorMessage = null) }
    fun showError(msg: String) = _uiState.update { it.copy(errorMessage = msg) }
    fun clearFeedback() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }

    class Factory(
        private val factoryRepository: FactoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FactoriesHubViewModel(factoryRepository) as T
        }
    }

    companion object {
        private const val TAG = "FactoriesHubVM"
    }
}
