package com.ghostassist.app.ui.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ghostassist.app.data.VoiceActionRepository
import com.ghostassist.app.domain.VoiceActionRule
import com.ghostassist.app.domain.VoiceActionType
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class VoiceActionsUiState(
    val editingRule: VoiceActionRule? = null,
    val showEditorDialog: Boolean = false,
    val pendingDeleteRule: VoiceActionRule? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel for [VoiceActionsScreen] managing programmable voice action CRUD.
 * Holds no Context, Activity, or View references.
 */
class VoiceActionsViewModel(
    private val repository: VoiceActionRepository
) : ViewModel() {

    val rules: StateFlow<List<VoiceActionRule>> = repository.rules

    private val _uiState = MutableStateFlow(VoiceActionsUiState())
    val uiState: StateFlow<VoiceActionsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.load()
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed loading voice actions: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun openAdd() {
        _uiState.update { it.copy(editingRule = null, showEditorDialog = true, errorMessage = null) }
    }

    fun openEdit(rule: VoiceActionRule) {
        _uiState.update { it.copy(editingRule = rule, showEditorDialog = true, errorMessage = null) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(editingRule = null, showEditorDialog = false, errorMessage = null) }
    }

    fun requestDelete(rule: VoiceActionRule) {
        _uiState.update { it.copy(pendingDeleteRule = rule) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(pendingDeleteRule = null) }
    }

    fun saveRule(
        existing: VoiceActionRule?,
        keyword: String,
        label: String,
        actionType: VoiceActionType,
        targetValue: String,
        displayTarget: String,
        extraSubject: String,
        extraBody: String
    ) {
        viewModelScope.launch {
            try {
                val trimmedKeyword = keyword.trim()
                val trimmedLabel = label.trim().ifBlank { trimmedKeyword }
                val trimmedTarget = targetValue.trim()
                val trimmedDisplay = displayTarget.trim().ifBlank { trimmedTarget }
                if (existing == null) {
                    val created = VoiceActionRule(
                        id = "va-${UUID.randomUUID().toString().take(8)}",
                        keyword = trimmedKeyword,
                        label = trimmedLabel,
                        actionType = actionType,
                        targetValue = trimmedTarget,
                        displayTarget = trimmedDisplay,
                        extraSubject = extraSubject.trim(),
                        extraBody = extraBody.trim(),
                        enabled = true
                    )
                    repository.add(created)
                } else {
                    repository.update(
                        existing.copy(
                            keyword = trimmedKeyword,
                            label = trimmedLabel,
                            actionType = actionType,
                            targetValue = trimmedTarget,
                            displayTarget = trimmedDisplay,
                            extraSubject = extraSubject.trim(),
                            extraBody = extraBody.trim()
                        )
                    )
                }
                _uiState.update {
                    it.copy(editingRule = null, showEditorDialog = false, errorMessage = null)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed saving voice action '$keyword': ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun toggleEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            try {
                repository.toggleEnabled(id, enabled)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed toggling voice action '$id': ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun confirmDelete() {
        val target = _uiState.value.pendingDeleteRule ?: return
        viewModelScope.launch {
            try {
                repository.delete(target.id)
                _uiState.update { it.copy(pendingDeleteRule = null, errorMessage = null) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed deleting voice action '${target.id}': ${t.message}", t)
                _uiState.update { it.copy(pendingDeleteRule = null, errorMessage = t.message) }
            }
        }
    }

    fun resetDefaults() {
        viewModelScope.launch {
            try {
                repository.resetDefaults()
                _uiState.update { it.copy(errorMessage = null) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed resetting default voice actions: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        private const val TAG = "VoiceActionsVM"
    }
}
