package com.ghostassist.app.ui.studio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.IcmTemplate
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class FactoryStudioUiState(
    val factory: IcmFactory? = null,
    val isLoading: Boolean = true,
    val isDirty: Boolean = false,
    val isSaving: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val showStageDialog: Boolean = false,
    val editingStage: IcmStage? = null,
    val showRuleDialog: Boolean = false,
    val editingRule: IcmRule? = null,
    val showTemplateDialog: Boolean = false,
    val editingTemplate: IcmTemplate? = null
)

/**
 * ViewModel for [FactoryStudioScreen]. Holds zero Context, Activity, or View references.
 */
class FactoryStudioViewModel(
    private val factoryRepository: FactoryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FactoryStudioUiState())
    val uiState: StateFlow<FactoryStudioUiState> = _uiState.asStateFlow()

    private var loadedSlug: String? = null

    fun loadFactory(slug: String) {
        if (loadedSlug == slug && _uiState.value.factory != null) return
        loadedSlug = slug
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            try {
                val loaded = factoryRepository.getFactory(slug)
                _uiState.update {
                    it.copy(
                        factory = loaded,
                        isLoading = false,
                        isDirty = false,
                        errorMessage = if (loaded == null) "Factory not found: $slug" else null
                    )
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed loading factory '$slug': ${t.message}", t)
                _uiState.update { it.copy(isLoading = false, errorMessage = t.message) }
            }
        }
    }

    fun updateName(name: String) = mutateDraft { it.copy(name = name) }
    fun updateSlug(slug: String) = mutateDraft { it.copy(slug = slug) }
    fun updateDescription(description: String) = mutateDraft { it.copy(description = description) }
    fun updateTrigger(trigger: String) = mutateDraft { it.copy(triggerCommand = trigger) }

    fun saveFactory(onSaved: ((IcmFactory) -> Unit)? = null) {
        val draft = _uiState.value.factory ?: return
        val normalized = draft.copy(
            slug = sanitizeSlug(draft.slug.ifBlank { draft.name }),
            name = draft.name.trim().ifBlank { draft.safeSlug },
            triggerCommand = draft.triggerCommand.trim().lowercase().ifBlank { ":icm:${draft.safeSlug}" },
            stages = draft.stages.sortedBy { it.order }.mapIndexed { i, s -> s.copy(order = i + 1) },
            rules = draft.rules.sortedBy { it.order }.mapIndexed { i, r -> r.copy(order = i) }
        )
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            try {
                factoryRepository.saveFactory(normalized)
                    .onSuccess { saved ->
                        loadedSlug = saved.safeSlug
                        _uiState.update {
                            it.copy(
                                factory = saved,
                                isSaving = false,
                                isDirty = false,
                                statusMessage = saved.name
                            )
                        }
                        onSaved?.invoke(saved)
                    }
                    .onFailure { err ->
                        AppLogger.e(TAG, "Failed saving factory '${normalized.safeSlug}': ${err.message}", err)
                        _uiState.update { it.copy(isSaving = false, errorMessage = err.message) }
                    }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected error saving factory: ${t.message}", t)
                _uiState.update { it.copy(isSaving = false, errorMessage = t.message) }
            }
        }
    }

    fun openAddStage() = _uiState.update { it.copy(editingStage = null, showStageDialog = true) }
    fun openEditStage(stage: IcmStage) = _uiState.update { it.copy(editingStage = stage, showStageDialog = true) }
    fun dismissStageDialog() = _uiState.update { it.copy(showStageDialog = false, editingStage = null) }

    fun upsertStage(stage: IcmStage) {
        mutateDraft { current ->
            val list = current.stages.toMutableList()
            val idx = list.indexOfFirst { it.id == stage.id }
            if (idx >= 0) {
                list[idx] = stage
            } else {
                list.add(stage.copy(order = list.size + 1))
            }
            current.copy(stages = list.sortedBy { it.order }.mapIndexed { i, s -> s.copy(order = i + 1) })
        }
        dismissStageDialog()
    }

    fun deleteStage(stageId: String) = mutateDraft { current ->
        val updated = current.stages.filterNot { it.id == stageId }
            .mapIndexed { i, s -> s.copy(order = i + 1) }
        current.copy(stages = updated)
    }

    fun moveStage(stageId: String, delta: Int) = mutateDraft { current ->
        val list = current.stages.sortedBy { it.order }.toMutableList()
        val idx = list.indexOfFirst { it.id == stageId }
        val target = idx + delta
        if (idx < 0 || target !in list.indices) return@mutateDraft current
        val item = list.removeAt(idx)
        list.add(target, item)
        current.copy(stages = list.mapIndexed { i, s -> s.copy(order = i + 1) })
    }

    fun openAddRule() = _uiState.update { it.copy(editingRule = null, showRuleDialog = true) }
    fun openEditRule(rule: IcmRule) = _uiState.update { it.copy(editingRule = rule, showRuleDialog = true) }
    fun dismissRuleDialog() = _uiState.update { it.copy(showRuleDialog = false, editingRule = null) }

    fun upsertRule(rule: IcmRule) {
        mutateDraft { current ->
            val list = current.rules.toMutableList()
            val idx = list.indexOfFirst { it.id == rule.id }
            if (idx >= 0) list[idx] = rule else list.add(rule)
            current.copy(rules = list.sortedBy { it.order }.mapIndexed { i, r -> r.copy(order = i) })
        }
        dismissRuleDialog()
    }

    fun deleteRule(ruleId: String) = mutateDraft { current ->
        current.copy(rules = current.rules.filterNot { it.id == ruleId }.mapIndexed { i, r -> r.copy(order = i) })
    }

    fun openAddTemplate() = _uiState.update { it.copy(editingTemplate = null, showTemplateDialog = true) }
    fun openEditTemplate(template: IcmTemplate) = _uiState.update {
        it.copy(editingTemplate = template, showTemplateDialog = true)
    }
    fun dismissTemplateDialog() = _uiState.update { it.copy(showTemplateDialog = false, editingTemplate = null) }

    fun upsertTemplate(template: IcmTemplate) {
        mutateDraft { current ->
            val list = current.templates.toMutableList()
            val idx = list.indexOfFirst { it.id == template.id }
            if (idx >= 0) list[idx] = template else list.add(template)
            current.copy(templates = list)
        }
        dismissTemplateDialog()
    }

    fun deleteTemplate(templateId: String) = mutateDraft { current ->
        current.copy(templates = current.templates.filterNot { it.id == templateId })
    }

    fun exportZip(destFile: File, onComplete: (Result<File>) -> Unit) {
        val slug = _uiState.value.factory?.safeSlug ?: return
        viewModelScope.launch {
            try {
                val result = factoryRepository.exportFactoryZip(slug, destFile)
                result.onFailure { err ->
                    AppLogger.e(TAG, "Failed exporting '$slug': ${err.message}", err)
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
                onComplete(result)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected export error: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
                onComplete(Result.failure(t))
            }
        }
    }

    fun importZip(zipFile: File, onComplete: (Result<IcmFactory>) -> Unit) {
        viewModelScope.launch {
            try {
                val result = factoryRepository.importFactoryZip(zipFile, overwrite = true)
                result.onSuccess { imported ->
                    loadedSlug = imported.safeSlug
                    _uiState.update {
                        it.copy(
                            factory = imported,
                            isDirty = false,
                            statusMessage = imported.name,
                            errorMessage = null
                        )
                    }
                }.onFailure { err ->
                    AppLogger.e(TAG, "Failed importing ZIP in Studio: ${err.message}", err)
                    _uiState.update { it.copy(errorMessage = err.message) }
                }
                onComplete(result)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Unexpected import error: ${t.message}", t)
                _uiState.update { it.copy(errorMessage = t.message) }
                onComplete(Result.failure(t))
            }
        }
    }

    fun showMessage(msg: String) = _uiState.update { it.copy(statusMessage = msg, errorMessage = null) }
    fun showError(msg: String) = _uiState.update { it.copy(errorMessage = msg) }
    fun clearFeedback() = _uiState.update { it.copy(statusMessage = null, errorMessage = null) }

    private fun mutateDraft(transform: (IcmFactory) -> IcmFactory) {
        _uiState.update { state ->
            val current = state.factory ?: return@update state
            state.copy(factory = transform(current), isDirty = true, statusMessage = null)
        }
    }

    class Factory(
        private val factoryRepository: FactoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FactoryStudioViewModel(factoryRepository) as T
        }
    }

    companion object {
        private const val TAG = "FactoryStudioVM"
    }
}
