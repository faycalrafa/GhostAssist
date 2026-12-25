package com.ghostassist.app.ui.models

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.LocalModelInfo
import com.ghostassist.app.domain.ModelLoadingState
import com.ghostassist.app.llm.EngineCoordinator
import com.ghostassist.app.llm.LlmForegroundService
import com.ghostassist.app.llm.ModelStorageRepository
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSectionHeader
import com.ghostassist.app.ui.common.ObsidianSegmentedControl
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelHubScreen(
    settingsRepository: SettingsRepository,
    engineCoordinator: EngineCoordinator,
    modelStorageRepository: ModelStorageRepository,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settings.collectAsState()
    val loadingState by engineCoordinator.loadingState.collectAsState()
    val installedModels by modelStorageRepository.installedModels.collectAsState()
    val importProgress by modelStorageRepository.importProgress.collectAsState()
    val mmprojFiles by modelStorageRepository.mmprojFiles.collectAsState()

    val viewModel = remember(settingsRepository, engineCoordinator) {
        ModelHubViewModel(
            settingsRepository = settingsRepository,
            fetchModelsAction = { url, key -> engineCoordinator.cloudEngine.fetchAvailableModels(url, key) }
        )
    }
    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        modelStorageRepository.refreshModels()
    }

    val importFailedMsg = stringResource(R.string.models_import_failed)
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = modelStorageRepository.importSafModel(uri)
                if (imported != null) {
                    viewModel.setBanner(context.getString(R.string.models_import_success, imported.name), isError = false)
                } else {
                    viewModel.setBanner(importFailedMsg, isError = true)
                }
            }
        }
    }

    val mmprojPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = modelStorageRepository.importSafMmproj(uri)
                if (imported != null) {
                    viewModel.setBanner(context.getString(R.string.models_import_success, imported.name), isError = false)
                } else {
                    viewModel.setBanner(importFailedMsg, isError = true)
                }
            }
        }
    }

    val tokens = LocalAppTokens.current
    val filteredModels = installedModels.filter { it.engineType == settings.selectedEngine }
    val engineLabels = mapOf(
        EngineType.LITERT_LM to stringResource(R.string.models_engine_litert),
        EngineType.LLAMA_CPP to stringResource(R.string.models_engine_llamacpp),
        EngineType.CLOUD_OPENAI to stringResource(R.string.models_engine_cloud)
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.models_title),
            subtitle = stringResource(R.string.models_subtitle),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                }
            },
            actions = {
                IconButton(onClick = { scope.launch { modelStorageRepository.refreshModels() } }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .readingColumn(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ObsidianSegmentedControl(
                    options = listOf(EngineType.LITERT_LM, EngineType.LLAMA_CPP, EngineType.CLOUD_OPENAI),
                    selectedOption = settings.selectedEngine,
                    onOptionSelected = viewModel::selectEngine,
                    labelProvider = { engineLabels.getValue(it) }
                )
            }

            item {
                EngineStatusCard(
                    loadingState = loadingState,
                    onStartService = { LlmForegroundService.startService(context) },
                    onStopService = { LlmForegroundService.stopService(context) },
                    onOffloadAll = { scope.launch { engineCoordinator.offloadAll() } }
                )
            }

            if (!uiState.statusBanner.isNullOrBlank()) {
                item {
                    ObsidianCard {
                        Text(
                            text = uiState.statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isErrorBanner) tokens.danger else tokens.success
                        )
                    }
                }
            }

            if (settings.selectedEngine != EngineType.CLOUD_OPENAI) {
                item {
                    ObsidianCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ObsidianSectionHeader(title = stringResource(R.string.models_accelerator_label))
                            ObsidianSegmentedControl(
                                options = listOf("GPU", "CPU"),
                                selectedOption = settings.preferredAccelerator.uppercase(),
                                onOptionSelected = viewModel::setAccelerator,
                                labelProvider = { it }
                            )
                            ObsidianSectionHeader(title = stringResource(R.string.models_context_window_label))
                            ObsidianSegmentedControl(
                                options = listOf(4096, 8192, 16384),
                                selectedOption = settings.contextWindowTokens,
                                onOptionSelected = viewModel::setContextWindow,
                                labelProvider = { "${it / 1024}k" }
                            )
                            Text(
                                text = stringResource(R.string.models_local_only_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ObsidianPrimaryButton(
                                    text = stringResource(R.string.models_import_local),
                                    onClick = { modelPicker.launch(arrayOf("*/*")) }
                                )
                                if (settings.selectedEngine == EngineType.LLAMA_CPP) {
                                    ObsidianSecondaryButton(
                                        text = stringResource(R.string.models_import_mmproj),
                                        onClick = { mmprojPicker.launch(arrayOf("*/*")) }
                                    )
                                }
                            }
                            if (importProgress.isImporting) {
                                val pct = (importProgress.progressFraction * 100f).roundToInt()
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.models_import_progress, importProgress.fileName, pct),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.codeText
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(tokens.codeBackground)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(importProgress.progressFraction)
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(tokens.codeText)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    ObsidianSectionHeader(title = stringResource(R.string.models_installed_section))
                }
                if (filteredModels.isEmpty()) {
                    item {
                        ObsidianCard {
                            Text(
                                text = stringResource(R.string.models_no_installed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filteredModels, key = { it.filePath }) { model ->
                        val isLoaded = (loadingState as? ModelLoadingState.Ready)?.modelName == model.name
                        val attachedMmproj = if (model.engineType == EngineType.LLAMA_CPP) {
                            mmprojFiles.firstOrNull()?.absolutePath
                        } else {
                            null
                        }
                        LocalModelCard(
                            model = model,
                            isLoaded = isLoaded,
                            onLoad = {
                                scope.launch {
                                    engineCoordinator.activateLocalModel(model.copy(mmprojPath = attachedMmproj))
                                }
                            },
                            onUnload = { scope.launch { engineCoordinator.offloadAll() } },
                            onDelete = { viewModel.requestDeleteModel(model) }
                        )
                    }
                }
            } else {
                item {
                    ObsidianSectionHeader(
                        title = stringResource(R.string.models_cloud_presets_section),
                        trailing = {
                            ObsidianPrimaryButton(
                                text = stringResource(R.string.models_add_preset),
                                onClick = viewModel::openAddPreset,
                                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) }
                            )
                        }
                    )
                }
                if (settings.apiPresets.isEmpty()) {
                    item {
                        ObsidianCard {
                            Text(
                                text = stringResource(R.string.models_no_presets),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(settings.apiPresets, key = { it.id }) { preset ->
                        val isActive = preset.id == settings.activePresetId
                        CloudPresetCard(
                            preset = preset,
                            isActive = isActive,
                            onUse = {
                                scope.launch {
                                    engineCoordinator.activateCloudPreset(preset).onFailure { err ->
                                        AppLogger.e("ModelHubScreen", "Preset activation failed: ${err.message}", err)
                                        viewModel.setBanner(err.message ?: "Activation failed", isError = true)
                                    }
                                }
                            },
                            onEdit = { viewModel.openEditPreset(preset) },
                            onDelete = { viewModel.requestDeletePreset(preset) }
                        )
                    }
                }
            }
        }
    }

    if (uiState.showPresetDialog) {
        CloudPresetDialog(
            initialPreset = uiState.editingPreset,
            discoveredModels = uiState.discoveredModels,
            isDiscovering = uiState.isDiscovering,
            discoverError = uiState.discoverError,
            onDiscover = viewModel::discoverModels,
            onDismiss = viewModel::dismissPresetDialog,
            onSave = { name, url, key, modelId, vision ->
                viewModel.savePreset(uiState.editingPreset, name, url, key, modelId, vision)
            }
        )
    }

    uiState.pendingDeleteModel?.let { target ->
        ObsidianDialog(
            title = stringResource(R.string.models_delete_confirm_title),
            onDismissRequest = viewModel::dismissDeleteModel,
            buttons = {
                ObsidianSecondaryButton(text = stringResource(R.string.action_cancel), onClick = viewModel::dismissDeleteModel)
                ObsidianPrimaryButton(
                    text = stringResource(R.string.action_delete),
                    onClick = {
                        viewModel.dismissDeleteModel()
                        scope.launch { modelStorageRepository.deleteModel(target.name) }
                    }
                )
            }
        ) {
            Text(
                text = stringResource(R.string.models_delete_confirm_body, target.name),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }

    uiState.pendingDeletePreset?.let { preset ->
        ObsidianDialog(
            title = stringResource(R.string.action_delete),
            onDismissRequest = viewModel::dismissDeletePreset,
            buttons = {
                ObsidianSecondaryButton(text = stringResource(R.string.action_cancel), onClick = viewModel::dismissDeletePreset)
                ObsidianPrimaryButton(text = stringResource(R.string.action_delete), onClick = viewModel::confirmDeletePreset)
            }
        ) {
            Text(
                text = stringResource(R.string.models_preset_delete_confirm, preset.name),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EngineStatusCard(
    loadingState: ModelLoadingState,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
    onOffloadAll: () -> Unit
) {
    val tokens = LocalAppTokens.current
    val (label, color) = when (loadingState) {
        ModelLoadingState.Idle -> stringResource(R.string.state_idle) to MaterialTheme.colorScheme.onSurfaceVariant
        is ModelLoadingState.Loading -> stringResource(R.string.models_engine_status_loading, loadingState.modelName, loadingState.backend) to tokens.warning
        is ModelLoadingState.Ready -> stringResource(R.string.models_engine_status_ready, loadingState.modelName, loadingState.backend) to tokens.success
        is ModelLoadingState.Error -> loadingState.message to tokens.danger
    }
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ObsidianSectionHeader(title = stringResource(R.string.models_local_engine_section))
            ObsidianStatusChip(label = label, accentColor = color, showDot = true)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianSecondaryButton(text = stringResource(R.string.models_start_service), onClick = onStartService)
                ObsidianSecondaryButton(text = stringResource(R.string.models_stop_service), onClick = onStopService)
                ObsidianSecondaryButton(text = stringResource(R.string.models_offload_all), onClick = onOffloadAll)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalModelCard(
    model: LocalModelInfo,
    isLoaded: Boolean,
    onLoad: () -> Unit,
    onUnload: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalAppTokens.current
    val sizeMb = (model.sizeBytes / (1024L * 1024L)).coerceAtLeast(0L)
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = model.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianStatusChip(label = stringResource(R.string.models_size_mb, sizeMb), accentColor = MaterialTheme.colorScheme.onSurfaceVariant, isCode = true)
                if (model.supportsVision) {
                    ObsidianStatusChip(label = stringResource(R.string.models_vision_badge), accentColor = tokens.codeText)
                }
                if (isLoaded) {
                    ObsidianStatusChip(label = stringResource(R.string.state_active), accentColor = tokens.success, showDot = true)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isLoaded) {
                    ObsidianSecondaryButton(text = stringResource(R.string.action_unload), onClick = onUnload)
                } else {
                    ObsidianPrimaryButton(text = stringResource(R.string.action_load), onClick = onLoad)
                }
                ObsidianSecondaryButton(text = stringResource(R.string.action_delete), onClick = onDelete, contentColor = tokens.danger)
            }
        }
    }
}
