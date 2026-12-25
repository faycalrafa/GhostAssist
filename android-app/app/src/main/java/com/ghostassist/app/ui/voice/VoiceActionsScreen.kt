package com.ghostassist.app.ui.voice

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.data.VoiceActionRepository
import com.ghostassist.app.domain.VoiceActionMatch
import com.ghostassist.app.domain.VoiceActionRule
import com.ghostassist.app.domain.VoiceActionType
import com.ghostassist.app.theme.appSwitchColors
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.voice.VoiceActionExecutor
import com.ghostassist.app.voice.VoiceExecutionResult

@Composable
fun VoiceActionsScreen(
    voiceActionRepository: VoiceActionRepository,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewModel = remember(voiceActionRepository) { VoiceActionsViewModel(voiceActionRepository) }
    val rules by viewModel.rules.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.voice_actions_title),
            subtitle = stringResource(R.string.voice_actions_subtitle),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(
                        imageVector = Icons.Outlined.Menu,
                        contentDescription = stringResource(R.string.cd_open_menu)
                    )
                }
            },
            actions = {
                IconButton(onClick = viewModel::resetDefaults) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = stringResource(R.string.voice_actions_reset)
                    )
                }
                IconButton(onClick = viewModel::openAdd) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = stringResource(R.string.voice_actions_add)
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .readingColumn(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!uiState.errorMessage.isNullOrBlank() && !uiState.showEditorDialog) {
                item {
                    ObsidianCard {
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (rules.isEmpty()) {
                item {
                    ObsidianCard {
                        Text(
                            text = stringResource(R.string.voice_actions_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(rules, key = { it.id }) { rule ->
                    VoiceActionRuleCard(
                        rule = rule,
                        onToggle = { enabled -> viewModel.toggleEnabled(rule.id, enabled) },
                        onTest = {
                            val result = VoiceActionExecutor.execute(
                                context = context,
                                match = VoiceActionMatch(rule = rule, spokenTail = "")
                            )
                            val toastText = when (result) {
                                is VoiceExecutionResult.Launched -> result.message
                                is VoiceExecutionResult.DelegateToGhost ->
                                    context.getString(
                                        R.string.voice_executed_fmt,
                                        result.prompt.ifBlank { rule.keyword }
                                    )
                                is VoiceExecutionResult.Failed -> result.errorMessage
                            }
                            Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                        },
                        onEdit = { viewModel.openEdit(rule) },
                        onDelete = { viewModel.requestDelete(rule) }
                    )
                }
            }
        }
    }

    if (uiState.showEditorDialog) {
        VoiceActionEditorDialog(
            existing = uiState.editingRule,
            errorMessage = uiState.errorMessage,
            onDismiss = viewModel::dismissDialog,
            onSave = { keyword, label, type, target, display, subject, body ->
                viewModel.saveRule(
                    existing = uiState.editingRule,
                    keyword = keyword,
                    label = label,
                    actionType = type,
                    targetValue = target,
                    displayTarget = display,
                    extraSubject = subject,
                    extraBody = body
                )
            }
        )
    }

    uiState.pendingDeleteRule?.let { pending ->
        ObsidianDialog(
            title = stringResource(R.string.voice_action_delete_confirm),
            subtitle = pending.label.ifBlank { pending.keyword },
            onDismissRequest = viewModel::dismissDelete,
            buttons = {
                ObsidianSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = viewModel::dismissDelete
                )
                ObsidianPrimaryButton(
                    text = stringResource(R.string.action_delete),
                    onClick = viewModel::confirmDelete
                )
            }
        ) {
            ObsidianStatusChip(label = pending.keyword, isCode = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceActionRuleCard(
    rule: VoiceActionRule,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val targetPreview = rule.displayTarget.ifBlank { rule.targetValue }
    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ObsidianStatusChip(label = rule.keyword, isCode = true)
                    ObsidianStatusChip(label = stringResource(voiceActionTypeLabelRes(rule.actionType)))
                }
                Text(
                    text = rule.label.ifBlank { rule.keyword },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (targetPreview.isNotBlank()) {
                    Text(
                        text = targetPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(
                checked = rule.enabled,
                onCheckedChange = onToggle,
                colors = appSwitchColors()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onTest) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(R.string.voice_actions_test)
                )
            }
            IconButton(onClick = onEdit) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = stringResource(R.string.action_edit)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = stringResource(R.string.action_delete)
                )
            }
        }
    }
}

internal fun voiceActionTypeLabelRes(type: VoiceActionType): Int = when (type) {
    VoiceActionType.CALL_CONTACT -> R.string.voice_action_type_call
    VoiceActionType.SEND_EMAIL -> R.string.voice_action_type_email
    VoiceActionType.OPEN_APP -> R.string.voice_action_type_app
    VoiceActionType.SEARCH_CHROME -> R.string.voice_action_type_chrome
    VoiceActionType.OPEN_URL -> R.string.voice_action_type_url
    VoiceActionType.ASK_GHOST -> R.string.voice_action_type_ask
}
