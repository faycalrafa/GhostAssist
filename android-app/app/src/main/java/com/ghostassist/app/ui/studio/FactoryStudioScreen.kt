package com.ghostassist.app.ui.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.IcmTemplate
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSectionHeader
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.ui.home.copyFileToUri
import com.ghostassist.app.ui.home.copyUriToTempFile
import com.ghostassist.app.ui.home.safeDeleteTemp
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "FactoryStudioScreen"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FactoryStudioScreen(
    factorySlug: String,
    factoryRepository: FactoryRepository,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokens = LocalAppTokens.current
    val vm: FactoryStudioViewModel = viewModel(factory = FactoryStudioViewModel.Factory(factoryRepository))
    val state by vm.uiState.collectAsState()
    val savedToast = stringResource(R.string.studio_saved_toast)
    val exportSuccessFmt = stringResource(R.string.factories_export_success)
    val importSuccessFmt = stringResource(R.string.factories_import_success)

    LaunchedEffect(factorySlug) { vm.loadFactory(factorySlug) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val slug = state.factory?.safeSlug ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val tempFile = File(context.cacheDir, "studio-export-$slug-${System.nanoTime()}.zip")
        vm.exportZip(tempFile) { result ->
            result.onSuccess { zip ->
                scope.launch {
                    try {
                        copyFileToUri(context, zip, uri)
                        vm.showMessage(exportSuccessFmt.format("$slug.zip"))
                    } catch (t: Throwable) {
                        AppLogger.e(TAG, "Failed exporting ZIP: ${t.message}", t)
                        vm.showError(t.message ?: "Export failed")
                    } finally {
                        safeDeleteTemp(tempFile, TAG)
                    }
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            var tempFile: File? = null
            try {
                val staged = copyUriToTempFile(context, uri, "studio-import").also { tempFile = it }
                vm.importZip(staged) { result ->
                    result.onSuccess { vm.showMessage(importSuccessFmt.format(it.name)) }
                    safeDeleteTemp(staged, TAG)
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed importing ZIP in Studio: ${t.message}", t)
                vm.showError(t.message ?: "Import failed")
                tempFile?.let { safeDeleteTemp(it, TAG) }
            }
        }
    }

    val factory = state.factory

    Column(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        ObsidianTopBar(
            title = factory?.name?.ifBlank { stringResource(R.string.studio_title) } ?: stringResource(R.string.studio_title),
            subtitle = factory?.effectiveTrigger,
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.cd_navigate_back))
                }
            },
            actions = {
                IconButton(enabled = factory != null, onClick = { exportLauncher.launch("${factory?.safeSlug ?: "factory"}.zip") }) {
                    Icon(Icons.Outlined.FileDownload, stringResource(R.string.factories_export_zip))
                }
                IconButton(onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }) {
                    Icon(Icons.Outlined.FileUpload, stringResource(R.string.factories_import_zip))
                }
            }
        )

        if (factory == null) {
            ObsidianCard(Modifier.readingColumn()) {
                Text(
                    state.errorMessage ?: stringResource(R.string.studio_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "save_strip") {
                FlowRow(Modifier.readingColumn(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    ObsidianPrimaryButton(
                        text = stringResource(R.string.action_save),
                        enabled = !state.isSaving,
                        onClick = { vm.saveFactory { vm.showMessage(savedToast) } }
                    )
                    if (state.isDirty) {
                        ObsidianStatusChip(stringResource(R.string.studio_unsaved_badge), accentColor = tokens.warning, showDot = true)
                    }
                    val feedback = state.errorMessage ?: state.statusMessage
                    if (!feedback.isNullOrBlank()) {
                        ObsidianStatusChip(feedback, accentColor = if (state.errorMessage != null) tokens.danger else tokens.success, showDot = true)
                        IconButton(onClick = { vm.clearFeedback() }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.action_close), Modifier.size(16.dp))
                        }
                    }
                }
            }

            item(key = "metadata_card") {
                Column(Modifier.readingColumn(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ObsidianSectionHeader(stringResource(R.string.studio_metadata_section))
                    ObsidianCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(factory.name, vm::updateName, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.factories_name_label)) }, singleLine = true, shape = MaterialTheme.shapes.small)
                            OutlinedTextField(factory.slug, vm::updateSlug, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.factories_slug_label)) }, singleLine = true, shape = MaterialTheme.shapes.small)
                            OutlinedTextField(factory.triggerCommand, vm::updateTrigger, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.studio_trigger_label)) }, placeholder = { Text(":icm:${factory.safeSlug}") }, singleLine = true, shape = MaterialTheme.shapes.small)
                            OutlinedTextField(factory.description, vm::updateDescription, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.factories_description_label)) }, minLines = 2, maxLines = 4, shape = MaterialTheme.shapes.small)
                        }
                    }
                }
            }

            item(key = "stages_header") {
                ObsidianSectionHeader(
                    title = "${stringResource(R.string.studio_stages_section)} (${factory.stages.size})",
                    modifier = Modifier.readingColumn(),
                    trailing = {
                        ObsidianSecondaryButton(stringResource(R.string.studio_add_stage), vm::openAddStage, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) })
                    }
                )
            }
            if (factory.stages.isEmpty()) {
                item(key = "stages_empty") {
                    ObsidianCard(Modifier.readingColumn()) {
                        Text(stringResource(R.string.studio_no_stages), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                itemsIndexed(factory.stages, key = { _, s -> "stage-${s.id}" }) { index, stage ->
                    StageCard(
                        stage = stage,
                        canMoveUp = index > 0,
                        canMoveDown = index < factory.stages.lastIndex,
                        onMoveUp = { vm.moveStage(stage.id, -1) },
                        onMoveDown = { vm.moveStage(stage.id, 1) },
                        onEdit = { vm.openEditStage(stage) },
                        onDelete = { vm.deleteStage(stage.id) },
                        modifier = Modifier.readingColumn()
                    )
                }
            }

            item(key = "rules_header") {
                ObsidianSectionHeader(
                    title = "${stringResource(R.string.studio_rules_section)} (${factory.rules.size})",
                    modifier = Modifier.readingColumn(),
                    trailing = {
                        ObsidianSecondaryButton(stringResource(R.string.studio_add_rule), vm::openAddRule, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) })
                    }
                )
            }
            if (factory.rules.isEmpty()) {
                item(key = "rules_empty") {
                    ObsidianCard(Modifier.readingColumn()) {
                        Text(stringResource(R.string.studio_no_rules), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(factory.rules, key = { "rule-${it.id}" }) { rule ->
                    RuleCard(rule, { vm.openEditRule(rule) }, { vm.deleteRule(rule.id) }, Modifier.readingColumn())
                }
            }

            item(key = "templates_header") {
                ObsidianSectionHeader(
                    title = "${stringResource(R.string.studio_templates_section)} (${factory.templates.size})",
                    modifier = Modifier.readingColumn(),
                    trailing = {
                        ObsidianSecondaryButton(stringResource(R.string.studio_add_template), vm::openAddTemplate, leadingIcon = { Icon(Icons.Outlined.Add, null, Modifier.size(16.dp)) })
                    }
                )
            }
            if (factory.templates.isEmpty()) {
                item(key = "templates_empty") {
                    ObsidianCard(Modifier.readingColumn()) {
                        Text(stringResource(R.string.studio_no_templates), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(factory.templates, key = { "tpl-${it.id}" }) { template ->
                    TemplateCard(template, { vm.openEditTemplate(template) }, { vm.deleteTemplate(template.id) }, Modifier.readingColumn())
                }
            }
        }
    }

    if (state.showStageDialog && factory != null) {
        StageEditorDialog(state.editingStage, factory.stages.size + 1, vm::dismissStageDialog, vm::upsertStage)
    }
    if (state.showRuleDialog && factory != null) {
        RuleEditorDialog(state.editingRule, factory.rules.size, vm::dismissRuleDialog, vm::upsertRule)
    }
    if (state.showTemplateDialog && factory != null) {
        TemplateEditorDialog(state.editingTemplate, vm::dismissTemplateDialog, vm::upsertTemplate)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageCard(
    stage: IcmStage,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppTokens.current
    ObsidianCard(modifier = modifier, onClick = onEdit) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                ObsidianStatusChip(stage.folderName, accentColor = tokens.codeText, isCode = true)
                Text(stage.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val isFanout = stage.executionMode == StageExecutionMode.SLICE_FANOUT
                ObsidianStatusChip(
                    stringResource(if (isFanout) R.string.studio_mode_fanout else R.string.studio_mode_single),
                    accentColor = if (isFanout) tokens.warning else MaterialTheme.colorScheme.onSurfaceVariant
                )
                ObsidianStatusChip(stringResource(if (stage.gatePolicy == GatePolicy.HUMAN_APPROVAL) R.string.factories_gate_human else R.string.factories_gate_auto))
                ObsidianStatusChip(
                    stringResource(
                        when (stage.checkMode) {
                            CheckMode.HUMAN_CHECK -> R.string.studio_check_human
                            CheckMode.SCHEMA_REGEX -> R.string.studio_check_regex
                            CheckMode.MODEL_JUDGE -> R.string.studio_check_judge
                        }
                    )
                )
                ObsidianStatusChip(stringResource(R.string.studio_tokens_cap_chip, stage.maxContextTokens))
            }
            if (stage.declaredInputs.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    stage.declaredInputs.forEach { ObsidianStatusChip(it, accentColor = tokens.codeText, isCode = true) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.ArrowUpward, stringResource(R.string.studio_move_up), Modifier.size(18.dp))
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.ArrowDownward, stringResource(R.string.studio_move_down), Modifier.size(18.dp))
                }
                ObsidianSecondaryButton(stringResource(R.string.action_edit), onEdit)
                ObsidianSecondaryButton(stringResource(R.string.action_delete), onDelete, contentColor = tokens.danger)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(rule: IcmRule, onEdit: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalAppTokens.current
    ObsidianCard(modifier = modifier, onClick = onEdit) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                ObsidianStatusChip("#${rule.order}", isCode = true)
                Text(rule.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            if (rule.content.isNotBlank()) {
                Text(rule.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianSecondaryButton(stringResource(R.string.action_edit), onEdit)
                ObsidianSecondaryButton(stringResource(R.string.action_delete), onDelete, contentColor = tokens.danger)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateCard(template: IcmTemplate, onEdit: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalAppTokens.current
    ObsidianCard(modifier = modifier, onClick = onEdit) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(template.name, style = MaterialTheme.typography.titleSmall)
            ObsidianStatusChip(template.relativePath, accentColor = tokens.codeText, isCode = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianSecondaryButton(stringResource(R.string.action_edit), onEdit)
                ObsidianSecondaryButton(stringResource(R.string.action_delete), onDelete, contentColor = tokens.danger)
            }
        }
    }
}

@Composable
private fun TemplateEditorDialog(initial: IcmTemplate?, onDismiss: () -> Unit, onSave: (IcmTemplate) -> Unit) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var path by remember(initial) { mutableStateOf(initial?.relativePath ?: "_templates/template.md") }
    var content by remember(initial) { mutableStateOf(initial?.content.orEmpty()) }
    ObsidianDialog(
        title = stringResource(if (initial != null) R.string.studio_edit_template else R.string.studio_add_template),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(stringResource(R.string.action_cancel), onDismiss)
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_save),
                enabled = name.isNotBlank(),
                onClick = {
                    val id = initial?.id ?: sanitizeSlug(name, fallback = "template")
                    onSave(IcmTemplate(id, name.trim(), path.trim().ifBlank { "_templates/$id.md" }, content))
                }
            )
        }
    ) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.studio_template_name_label)) }, singleLine = true, shape = MaterialTheme.shapes.small)
        OutlinedTextField(path, { path = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.studio_template_path_label)) }, singleLine = true, shape = MaterialTheme.shapes.small)
        OutlinedTextField(content, { content = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.studio_template_content_label)) }, minLines = 4, maxLines = 8, shape = MaterialTheme.shapes.small)
    }
}
