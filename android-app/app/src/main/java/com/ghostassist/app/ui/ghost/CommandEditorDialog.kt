package com.ghostassist.app.ui.ghost

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.QuickCommand
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.appSwitchColors
import com.ghostassist.app.theme.ltr
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip

/**
 * Obsidian modal dialog for adding or editing a keyboard `:cmd` definition.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommandEditorDialog(
    initialCommand: QuickCommand?,
    externalError: String?,
    onDismiss: () -> Unit,
    onSave: (trigger: String, label: String, instruction: String, nonExecutingGuard: Boolean) -> Unit
) {
    var trigger by remember(initialCommand) { mutableStateOf(initialCommand?.trigger ?: ":") }
    var label by remember(initialCommand) { mutableStateOf(initialCommand?.label.orEmpty()) }
    var instruction by remember(initialCommand) { mutableStateOf(initialCommand?.instruction.orEmpty()) }
    var nonExecutingGuard by remember(initialCommand) {
        mutableStateOf(initialCommand?.nonExecutingSourceGuard ?: true)
    }
    var localError by remember { mutableStateOf<String?>(null) }
    val validationMsg = stringResource(R.string.ghost_cmd_validation_error)

    ObsidianDialog(
        title = stringResource(
            if (initialCommand == null) R.string.ghost_add_command else R.string.ghost_edit_command
        ),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = {
                    val cleanTrigger = trigger.trim().removePrefix(":")
                    if (cleanTrigger.isBlank() || instruction.isBlank()) {
                        localError = validationMsg
                    } else {
                        localError = null
                        onSave(trigger.trim(), label.trim(), instruction.trim(), nonExecutingGuard)
                    }
                }
            )
        }
    ) {
        OutlinedTextField(
            value = trigger,
            onValueChange = {
                trigger = it
                localError = null
            },
            label = { Text(stringResource(R.string.ghost_cmd_trigger_label)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.ltr(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            label = { Text(stringResource(R.string.ghost_cmd_name_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = instruction,
            onValueChange = {
                instruction = it
                localError = null
            },
            label = { Text(stringResource(R.string.ghost_cmd_prompt_label)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.ghost_cmd_guard_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.ghost_cmd_guard_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = nonExecutingGuard,
                onCheckedChange = { nonExecutingGuard = it },
                colors = appSwitchColors()
            )
        }
        val err = localError ?: externalError
        if (!err.isNullOrBlank()) {
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = LocalAppTokens.current.danger
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommandCard(
    command: QuickCommand,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalAppTokens.current
    ObsidianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ObsidianStatusChip(
                        label = command.normalizedTrigger,
                        accentColor = tokens.codeText,
                        isCode = true
                    )
                    if (command.isBuiltIn) {
                        ObsidianStatusChip(
                            label = stringResource(R.string.ghost_cmd_builtin_badge),
                            accentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = command.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = command.instruction,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.action_edit))
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = tokens.danger
                    )
                }
            }
        }
    }
}
