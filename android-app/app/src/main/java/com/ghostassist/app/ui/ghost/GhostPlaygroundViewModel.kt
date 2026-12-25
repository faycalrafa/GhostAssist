package com.ghostassist.app.ui.ghost

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ghostassist.app.data.CommandRepository
import com.ghostassist.app.domain.QuickCommand
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class GhostPlaygroundUiState(
    val editingCommand: QuickCommand? = null,
    val showCommandDialog: Boolean = false,
    val pendingDeleteCommand: QuickCommand? = null,
    val errorMessage: String? = null
)

/**
 * ViewModel for [GhostPlaygroundScreen] managing keyboard `:cmd` CRUD.
 * Holds no Context, Activity, or View references.
 */
class GhostPlaygroundViewModel(
    private val commandRepository: CommandRepository
) : ViewModel() {

    val commands: StateFlow<List<QuickCommand>> = commandRepository.commands

    private val _uiState = MutableStateFlow(GhostPlaygroundUiState())
    val uiState: StateFlow<GhostPlaygroundUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                commandRepository.load()
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed loading quick commands: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun openAddCommand() {
        _uiState.update { it.copy(editingCommand = null, showCommandDialog = true, errorMessage = null) }
    }

    fun openEditCommand(command: QuickCommand) {
        _uiState.update { it.copy(editingCommand = command, showCommandDialog = true, errorMessage = null) }
    }

    fun dismissCommandDialog() {
        _uiState.update { it.copy(showCommandDialog = false, editingCommand = null, errorMessage = null) }
    }

    fun requestDeleteCommand(command: QuickCommand) {
        _uiState.update { it.copy(pendingDeleteCommand = command) }
    }

    fun dismissDeleteCommand() {
        _uiState.update { it.copy(pendingDeleteCommand = null) }
    }

    fun saveCommand(
        existing: QuickCommand?,
        trigger: String,
        label: String,
        instruction: String,
        nonExecutingGuard: Boolean
    ) {
        viewModelScope.launch {
            try {
                val normalized = CommandRepository.normalizeTrigger(trigger)
                if (existing == null) {
                    val newCommand = QuickCommand(
                        id = "custom-${UUID.randomUUID().toString().take(8)}",
                        trigger = normalized,
                        label = label.trim().ifBlank { normalized },
                        instruction = instruction.trim(),
                        isBuiltIn = false,
                        nonExecutingSourceGuard = nonExecutingGuard
                    )
                    commandRepository.add(newCommand)
                } else {
                    commandRepository.update(
                        existing.copy(
                            trigger = normalized,
                            label = label.trim().ifBlank { normalized },
                            instruction = instruction.trim(),
                            nonExecutingSourceGuard = nonExecutingGuard
                        )
                    )
                }
                _uiState.update { it.copy(showCommandDialog = false, editingCommand = null, errorMessage = null) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed saving quick command '$trigger': ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun confirmDeleteCommand() {
        val target = _uiState.value.pendingDeleteCommand ?: return
        viewModelScope.launch {
            try {
                commandRepository.delete(target.id)
                _uiState.update { it.copy(pendingDeleteCommand = null, errorMessage = null) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed deleting quick command '${target.trigger}': ${t.message}", t)
                _uiState.update { it.copy(pendingDeleteCommand = null, errorMessage = t.message) }
            }
        }
    }

    fun resetDefaults() {
        viewModelScope.launch {
            try {
                commandRepository.resetDefaults()
                _uiState.update { it.copy(errorMessage = null) }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed resetting default quick commands: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        private const val TAG = "GhostPlaygroundVM"
    }
}
