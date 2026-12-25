package com.ghostassist.app.ui.home

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ghostassist.app.R
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.runtime.IcmRunnerUiState
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSectionHeader
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "FactoriesHubScreen"

internal suspend fun copyUriToTempFile(context: Context, uri: Uri, prefix: String): File = withContext(Dispatchers.IO) {
    val tempFile = File(context.cacheDir, "$prefix-${System.nanoTime()}.zip")
    val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("Cannot open selected ZIP")
    input.use { src -> tempFile.outputStream().use { dst -> src.copyTo(dst) } }
    tempFile
}

internal suspend fun copyFileToUri(context: Context, source: File, uri: Uri) = withContext(Dispatchers.IO) {
    val out = context.contentResolver.openOutputStream(uri)
        ?: throw IllegalStateException("Cannot open destination ZIP")
    out.use { dst -> source.inputStream().use { src -> src.copyTo(dst) } }
}

internal fun safeDeleteTemp(file: File, tag: String) {
    try {
        if (file.exists()) file.delete()
    } catch (t: Throwable) {
        AppLogger.w(tag, "Failed deleting temp file ${file.name}: ${t.message}", t)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactoriesHubScreen(
    factoryRepository: FactoryRepository,
    runnerState: IcmRunnerUiState,
    canDrawOverlays: Boolean,
    isAccessibilityEnabled: Boolean,
    onOpenDrawer: () -> Unit,
    onEditFactory: (String) -> Unit,
    onOpenRunInspector: () -> Unit,
    onOpenPermissions: () -> Unit,
    onStartRun: (factorySlug: String, requestText: String, gatePolicy: GatePolicy) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokens = LocalAppTokens.current
    val vm: FactoriesHubViewModel = viewModel(factory = FactoriesHubViewModel.Factory(factoryRepository))
    val state by vm.uiState.collectAsState()
    var pendingExportSlug by remember { mutableStateOf<String?>(null) }
    val importSuccessFmt = stringResource(R.string.factories_import_success)
    val exportSuccessFmt = stringResource(R.string.factories_export_success)

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            var tempFile: File? = null
            try {
                val staged = copyUriToTempFile(context, uri, "icm-import").also { tempFile = it }
                vm.importFactoryZip(staged, overwrite = true) { result ->
                    result.onSuccess { vm.showMessage(importSuccessFmt.format(it.name)) }
                    safeDeleteTemp(staged, TAG)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed importing ZIP via SAF: ${t.message}", t)
                vm.showError(t.message ?: "Import failed")
                tempFile?.let { safeDeleteTemp(it, TAG) }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val slug = pendingExportSlug ?: return@rememberLauncherForActivityResult
        pendingExportSlug = null
        if (uri == null) return@rememberLauncherForActivityResult
        val tempFile = File(context.cacheDir, "icm-export-$slug-${System.nanoTime()}.zip")
        vm.exportFactoryZip(slug, tempFile) { result ->
            result.onSuccess { zip ->
                scope.launch {
                    try {
                        copyFileToUri(context, zip, uri)
                        vm.showMessage(exportSuccessFmt.format("$slug.zip"))
                    } catch (t: Throwable) {
                        AppLogger.e(TAG, "Failed exporting ZIP via SAF: ${t.message}", t)
                        vm.showError(t.message ?: "Export failed")
                    } finally {
                        safeDeleteTemp(tempFile, TAG)
                    }
                }
            }
        }
    }

    val launchImport = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }

    Column(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        ObsidianTopBar(
            title = stringResource(R.string.factories_title),
            subtitle = stringResource(R.string.factories_subtitle),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                }
            },
            actions = {
                IconButton(onClick = launchImport) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = stringResource(R.string.factories_import_zip))
                }
                IconButton(onClick = { vm.refresh() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (runnerState.runId != null && runnerState.status != RunStatus.ARCHIVED) {
                item(key = "active_run_banner") {
                    ActiveRunBanner(runnerState, onOpenRunInspector, Modifier.readingColumn())
                }
            }

            if (!canDrawOverlays || !isAccessibilityEnabled) {
                item(key = "overlay_banner") {
                    ObsidianCard(Modifier.readingColumn(), MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.factories_overlay_banner_title), style = MaterialTheme.typography.titleSmall)
                            Text(
                                stringResource(R.string.factories_overlay_banner_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ObsidianSecondaryButton(stringResource(R.string.action_enable), onOpenPermissions)
                        }
                    }
                }
            }

            val feedbackText = state.errorMessage ?: state.statusMessage
            if (!feedbackText.isNullOrBlank()) {
                val isError = state.errorMessage != null
                item(key = "feedback_banner") {
                    ObsidianCard(Modifier.readingColumn(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                            Text(
                                text = if (isError) stringResource(R.string.factories_error_prefix, feedbackText) else feedbackText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) tokens.danger else tokens.success,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { vm.clearFeedback() }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Outlined.Close, stringResource(R.string.action_close), Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            item(key = "header_actions") {
                Column(Modifier.readingColumn(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianSectionHeader("${stringResource(R.string.factories_title)} (${state.factories.size})")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ObsidianPrimaryButton(
                            text = stringResource(R.string.factories_new),
                            onClick = { vm.openNewFactoryDialog() },
                            leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)) }
                        )
                        ObsidianSecondaryButton(
                            text = stringResource(R.string.factories_import_zip),
                            onClick = launchImport,
                            leadingIcon = { Icon(Icons.Outlined.FileUpload, null, Modifier.size(18.dp)) }
                        )
                    }
                }
            }

            if (state.factories.isEmpty() && !state.isLoading) {
                item(key = "empty_state") {
                    ObsidianCard(Modifier.readingColumn()) {
                        Text(
                            stringResource(R.string.factories_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(state.factories, key = { it.safeSlug }) { factory ->
                    FactoryCard(
                        factory = factory,
                        onRun = { vm.openStartRun(factory) },
                        onEdit = { onEditFactory(factory.safeSlug) },
                        onExport = {
                            pendingExportSlug = factory.safeSlug
                            exportLauncher.launch("${factory.safeSlug}.zip")
                        },
                        onClone = { vm.requestClone(factory) },
                        onDelete = { vm.requestDelete(factory) },
                        modifier = Modifier.readingColumn()
                    )
                }
            }
        }
    }

    state.startRunTarget?.let { target ->
        StartRunDialog(target, { vm.dismissStartRun() }) { req, policy ->
            vm.dismissStartRun()
            onStartRun(target.safeSlug, req, policy)
        }
    }
    if (state.showNewFactoryDialog) {
        NewFactoryDialog({ vm.dismissNewFactoryDialog() }) { name, slug, desc ->
            vm.createFactory(name, slug, desc) { onEditFactory(it.safeSlug) }
        }
    }
    state.cloneTarget?.let { target ->
        CloneFactoryDialog(target, { vm.dismissClone() }) { vm.cloneFactory(target.safeSlug, it) }
    }
    state.deleteTarget?.let { target ->
        ObsidianDialog(
            title = stringResource(R.string.factories_delete_confirm_title),
            onDismissRequest = { vm.dismissDelete() },
            buttons = {
                ObsidianSecondaryButton(stringResource(R.string.action_cancel), { vm.dismissDelete() })
                ObsidianSecondaryButton(stringResource(R.string.action_delete), { vm.deleteFactory(target.safeSlug) }, contentColor = tokens.danger)
            }
        ) {
            Text(
                stringResource(R.string.factories_delete_confirm_body, target.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveRunBanner(runnerState: IcmRunnerUiState, onInspect: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalAppTokens.current
    val statusColor = when (runnerState.status) {
        RunStatus.RUNNING, RunStatus.PENDING -> tokens.success
        RunStatus.AWAITING_GATE -> tokens.warning
        RunStatus.FAILED -> tokens.danger
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    ObsidianCard(modifier, MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(R.string.factories_active_run), style = MaterialTheme.typography.titleSmall)
                ObsidianStatusChip(runnerState.status.name, accentColor = statusColor, showDot = true)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!runnerState.factorySlug.isNullOrBlank()) {
                    ObsidianStatusChip(":icm:${runnerState.factorySlug}", accentColor = tokens.codeText, isCode = true)
                }
                if (runnerState.totalStages > 0) {
                    val step = (runnerState.stageIndex + 1).coerceAtMost(runnerState.totalStages)
                    ObsidianStatusChip(stringResource(R.string.factories_run_progress, step, runnerState.totalStages))
                }
                if (runnerState.sliceIndex != null && runnerState.totalSlices > 0) {
                    ObsidianStatusChip(stringResource(R.string.factories_slice_progress, runnerState.sliceIndex, runnerState.totalSlices))
                }
            }
            if (runnerState.statusMessage.isNotBlank()) {
                Text(
                    runnerState.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            LinearProgressIndicator(
                progress = { runnerState.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = statusColor,
                trackColor = tokens.hairline
            )
            ObsidianSecondaryButton(stringResource(R.string.factories_open_inspector), onInspect)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactoryCard(
    factory: IcmFactory,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onClone: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppTokens.current
    ObsidianCard(modifier = modifier, onClick = onEdit) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    factory.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.size(8.dp))
                ObsidianStatusChip(stringResource(if (factory.builtIn) R.string.factories_builtin_badge else R.string.factories_custom_badge))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianStatusChip(factory.effectiveTrigger, accentColor = tokens.codeText, isCode = true)
                ObsidianStatusChip(stringResource(R.string.factories_stage_count, factory.stages.size))
            }
            if (factory.description.isNotBlank()) {
                Text(
                    factory.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ObsidianPrimaryButton(
                    text = stringResource(R.string.action_run),
                    onClick = onRun,
                    leadingIcon = { Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp)) }
                )
                ObsidianSecondaryButton(stringResource(R.string.action_edit), onEdit)
                ObsidianSecondaryButton(stringResource(R.string.action_export), onExport)
                ObsidianSecondaryButton(stringResource(R.string.action_clone), onClone)
                ObsidianSecondaryButton(stringResource(R.string.action_delete), onDelete, contentColor = tokens.danger)
            }
        }
    }
}

@Composable
private fun NewFactoryDialog(onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var slug by remember { mutableStateOf("") }
    var slugEdited by remember { mutableStateOf(false) }
    var description by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    ObsidianDialog(
        title = stringResource(R.string.factories_new),
        subtitle = stringResource(R.string.factories_new_subtitle),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(stringResource(R.string.action_cancel), onDismiss)
            ObsidianPrimaryButton(stringResource(R.string.action_add), {
                if (name.isBlank()) showError = true else onCreate(name, slug, description)
            })
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                if (!slugEdited) slug = sanitizeSlug(it, fallback = "")
                if (showError && it.isNotBlank()) showError = false
            },
            label = { Text(stringResource(R.string.factories_name_label)) },
            isError = showError,
            supportingText = if (showError) { { Text(stringResource(R.string.factories_name_required)) } } else null,
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = slug,
            onValueChange = { slugEdited = true; slug = it },
            label = { Text(stringResource(R.string.factories_slug_label)) },
            placeholder = { Text(stringResource(R.string.factories_slug_hint)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(stringResource(R.string.factories_description_label)) },
            minLines = 2,
            maxLines = 4,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun CloneFactoryDialog(source: IcmFactory, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var newName by remember(source.safeSlug) { mutableStateOf("${source.name} Copy") }
    ObsidianDialog(
        title = stringResource(R.string.factories_clone_title),
        subtitle = source.effectiveTrigger,
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(stringResource(R.string.action_cancel), onDismiss)
            ObsidianPrimaryButton(stringResource(R.string.action_clone), { onConfirm(newName.ifBlank { "${source.name} Copy" }) })
        }
    ) {
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text(stringResource(R.string.factories_name_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
