package com.ghostassist.app.ui.runs

import android.content.Intent
import android.os.Build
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
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.ArchivedRunEntry
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.runtime.IcmRunnerForegroundService
import com.ghostassist.app.icm.runtime.IcmRunnerUiState
import com.ghostassist.app.theme.CodeTextStyle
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunInspectorScreen(
    factoryRepository: FactoryRepository,
    runnerState: IcmRunnerUiState,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewModel = remember(factoryRepository) { RunInspectorViewModel(factoryRepository) }
    val state by viewModel.state.collectAsState()

    LaunchedEffect(runnerState.runId, runnerState.status, runnerState.stageIndex, runnerState.sliceIndex) {
        viewModel.refresh(runnerState.factorySlug)
    }

    val effectiveStatus = if (runnerState.runId != null && runnerState.factorySlug != null) {
        runnerState.status
    } else {
        state.activeRun?.status ?: RunStatus.PENDING
    }
    val effectiveSlug = runnerState.factorySlug ?: state.activeRun?.factorySlug
    val audits = runnerState.auditRecords.ifEmpty { state.diskAuditRecords }
    val tabLabels = mapOf(
        RunInspectorTab.ACTIVE to stringResource(R.string.runs_tab_active),
        RunInspectorTab.ARCHIVE to stringResource(R.string.runs_tab_archive)
    )

    Column(modifier = modifier.fillMaxSize().navigationBarsPadding()) {
        ObsidianTopBar(
            title = stringResource(R.string.runs_title),
            subtitle = effectiveSlug?.let { stringResource(R.string.runs_factory_label, it) },
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                }
            },
            actions = {
                IconButton(onClick = { viewModel.refresh(runnerState.factorySlug) }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
                }
            }
        )

        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).readingColumn()) {
            ObsidianSegmentedControl(
                options = listOf(RunInspectorTab.ACTIVE, RunInspectorTab.ARCHIVE),
                selectedOption = state.selectedTab,
                onOptionSelected = viewModel::selectTab,
                labelProvider = { tabLabels.getValue(it) },
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
            )

            when (state.selectedTab) {
                RunInspectorTab.ACTIVE -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val run = state.activeRun
                    if (run == null && runnerState.runId == null) {
                        item {
                            ObsidianCard {
                                Text(
                                    text = stringResource(R.string.runs_no_active),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        item {
                            ActiveRunSummaryCard(
                                runSlug = runnerState.runSlug ?: run?.runSlug.orEmpty(),
                                requestText = run?.requestText.orEmpty(),
                                status = effectiveStatus,
                                statusMessage = runnerState.statusMessage.ifBlank { run?.statusMessage.orEmpty() },
                                stageIndex = (if (runnerState.totalStages > 0) runnerState.stageIndex else run?.currentStageIndex ?: 0) + 1,
                                totalStages = runnerState.totalStages.takeIf { it > 0 } ?: state.activeFactory?.stages?.size ?: 0,
                                sliceIndex = runnerState.sliceIndex ?: run?.currentSliceIndex,
                                totalSlices = runnerState.totalSlices.takeIf { it > 0 } ?: run?.totalSlices ?: 0,
                                progress = runnerState.progress,
                                onApproveGate = {
                                    if (!effectiveSlug.isNullOrBlank()) {
                                        IcmRunnerForegroundService.approveGate(context, effectiveSlug)
                                    }
                                },
                                onRejectGate = { viewModel.setRejectDialogVisible(true) },
                                onCancelRun = {
                                    if (!effectiveSlug.isNullOrBlank()) {
                                        dispatchCancelRun(context, effectiveSlug)
                                    }
                                }
                            )
                        }

                        if (state.stageArtifacts.isNotEmpty()) {
                            item {
                                ObsidianSectionHeader(title = stringResource(R.string.studio_stages_section))
                            }
                            items(state.stageArtifacts, key = { it.stage.id }) { group ->
                                StagePipelineCard(
                                    group = group,
                                    onOpenArtifact = { relPath ->
                                        effectiveSlug?.let { viewModel.openActiveArtifact(it, relPath) }
                                    }
                                )
                            }
                        }

                        item {
                            ObsidianSectionHeader(title = stringResource(R.string.runs_audit_section))
                        }
                        if (audits.isEmpty()) {
                            item {
                                ObsidianCard {
                                    Text(
                                        text = stringResource(R.string.runs_audit_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            items(
                                items = audits.reversed(),
                                key = { "${it.sessionId}-${it.recordedAtMs}" }
                            ) { record ->
                                SubagentAuditCard(record = record)
                            }
                        }
                    }
                }

                RunInspectorTab.ARCHIVE -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.archivedRuns.isEmpty()) {
                        item {
                            ObsidianCard {
                                Text(
                                    text = stringResource(R.string.runs_no_archive),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(
                            items = state.archivedRuns,
                            key = { "${it.factorySlug}-${it.relativeArchiveDir}" }
                        ) { entry ->
                            ArchivedRunCard(
                                entry = entry,
                                onInspectFiles = { viewModel.openArchiveBrowser(entry) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showRejectDialog && !effectiveSlug.isNullOrBlank()) {
        RejectGateDialog(
            onDismiss = { viewModel.setRejectDialogVisible(false) },
            onConfirmReject = { reason ->
                viewModel.setRejectDialogVisible(false)
                IcmRunnerForegroundService.rejectGate(context, effectiveSlug, reason)
            }
        )
    }

    state.archiveBrowser?.let { browser ->
        ObsidianDialog(
            title = browser.entry.runSlug,
            subtitle = "${browser.entry.factorySlug} • ${browser.entry.date}",
            onDismissRequest = viewModel::dismissArchiveBrowser,
            buttons = {
                ObsidianPrimaryButton(
                    text = stringResource(R.string.action_close),
                    onClick = viewModel::dismissArchiveBrowser
                )
            }
        ) {
            if (browser.files.isEmpty()) {
                Text(
                    text = stringResource(R.string.runs_artifact_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                browser.files.forEach { filePath ->
                    ObsidianSecondaryButton(
                        text = filePath,
                        onClick = { viewModel.openArchivedArtifact(browser.entry, filePath) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    state.artifactViewer?.let { viewer ->
        ArtifactViewerDialog(state = viewer, onDismiss = viewModel::dismissArtifactViewer)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveRunSummaryCard(
    runSlug: String, requestText: String, status: RunStatus, statusMessage: String,
    stageIndex: Int, totalStages: Int, sliceIndex: Int?, totalSlices: Int, progress: Float,
    onApproveGate: () -> Unit, onRejectGate: () -> Unit, onCancelRun: () -> Unit
) {
    val tokens = LocalAppTokens.current
    val (statusLabel, statusColor) = when (status) {
        RunStatus.AWAITING_GATE -> stringResource(R.string.runs_awaiting_gate) to tokens.warning
        RunStatus.RUNNING, RunStatus.PENDING -> stringResource(R.string.state_running) to tokens.codeText
        RunStatus.PASSED -> stringResource(R.string.state_passed) to tokens.success
        RunStatus.FAILED -> stringResource(R.string.state_failed) to tokens.danger
        RunStatus.ARCHIVED -> stringResource(R.string.runs_status_archived) to tokens.successMuted
        RunStatus.CANCELLED -> stringResource(R.string.runs_status_cancelled) to MaterialTheme.colorScheme.onSurfaceVariant
    }
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = runSlug.ifBlank { stringResource(R.string.factories_active_run) },
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                ObsidianStatusChip(label = statusLabel, accentColor = statusColor, showDot = true)
            }
            if (requestText.isNotBlank()) {
                Text("${stringResource(R.string.runs_request_label)}: $requestText", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (totalStages > 0) {
                    ObsidianStatusChip(label = stringResource(R.string.runs_stage_label, stageIndex.coerceAtMost(totalStages), totalStages), accentColor = MaterialTheme.colorScheme.onSurface)
                }
                if (sliceIndex != null && totalSlices > 0) {
                    ObsidianStatusChip(label = stringResource(R.string.factories_slice_progress, sliceIndex, totalSlices), accentColor = tokens.codeText, isCode = true)
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(tokens.codeBackground)) {
                Box(modifier = Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(2.dp)).background(statusColor))
            }
            if (statusMessage.isNotBlank()) {
                Text(text = statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (status == RunStatus.AWAITING_GATE) {
                Text(text = stringResource(R.string.runs_gate_banner_body), style = MaterialTheme.typography.bodySmall, color = tokens.warning)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianPrimaryButton(text = stringResource(R.string.runs_approve_gate), onClick = onApproveGate)
                    ObsidianSecondaryButton(text = stringResource(R.string.runs_reject_gate), onClick = onRejectGate, contentColor = tokens.danger)
                }
            } else if (status == RunStatus.RUNNING || status == RunStatus.PENDING) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianSecondaryButton(text = stringResource(R.string.runs_cancel_run), onClick = onCancelRun, contentColor = tokens.danger)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StagePipelineCard(group: StageArtifactGroup, onOpenArtifact: (String) -> Unit) {
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = "${group.stage.folderName} — ${group.stage.title}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                ObsidianStatusChip(label = group.stage.executionMode.name, accentColor = LocalAppTokens.current.codeText, isCode = true)
            }
            if (group.outputFiles.isEmpty()) {
                Text(text = stringResource(R.string.runs_no_stage_artifacts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.outputFiles.forEach { relPath ->
                        ObsidianSecondaryButton(
                            text = relPath.substringAfterLast('/'),
                            onClick = { onOpenArtifact(relPath) },
                            leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchivedRunCard(entry: ArchivedRunEntry, onInspectFiles: () -> Unit) {
    val tokens = LocalAppTokens.current
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(text = entry.runSlug, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                ObsidianStatusChip(label = entry.date, accentColor = tokens.codeText, isCode = true)
            }
            Text(text = entry.factorySlug, style = CodeTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (entry.summary.isNotBlank()) {
                Text(text = entry.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ObsidianSecondaryButton(text = stringResource(R.string.runs_view_archive), onClick = onInspectFiles)
            }
        }
    }
}

@Composable
private fun RejectGateDialog(
    onDismiss: () -> Unit,
    onConfirmReject: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    ObsidianDialog(
        title = stringResource(R.string.runs_reject_gate),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_reject),
                onClick = { onConfirmReject(reason.trim()) }
            )
        }
    ) {
        OutlinedTextField(
            value = reason,
            onValueChange = { reason = it },
            placeholder = { Text(stringResource(R.string.runs_reject_reason_hint)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2
        )
    }
}

private fun dispatchCancelRun(context: android.content.Context, factorySlug: String) {
    try {
        val intent = Intent(context, IcmRunnerForegroundService::class.java).apply {
            action = IcmRunnerForegroundService.ACTION_CANCEL_RUN
            putExtra(IcmRunnerForegroundService.EXTRA_FACTORY_SLUG, factorySlug)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    } catch (t: Throwable) {
        AppLogger.e("RunInspectorScreen", "Failed cancelling run for $factorySlug: ${t.message}", t)
    }
}
