package com.ghostassist.app.ui.models

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.ApiPreset
import com.ghostassist.app.theme.CodeTextStyle
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.appSwitchColors
import com.ghostassist.app.theme.ltr
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip

/**
 * Obsidian modal dialog for adding/editing OpenAI-compatible Cloud API presets
 * with live `/models` discovery.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CloudPresetDialog(
    initialPreset: ApiPreset?,
    discoveredModels: List<String>,
    isDiscovering: Boolean,
    discoverError: String?,
    onDiscover: (baseUrl: String, apiKey: String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, baseUrl: String, apiKey: String, modelId: String, supportsVision: Boolean) -> Unit
) {
    var name by remember(initialPreset) { mutableStateOf(initialPreset?.name.orEmpty()) }
    var baseUrl by remember(initialPreset) { mutableStateOf(initialPreset?.baseUrl ?: "https://api.openai.com/v1") }
    var apiKey by remember(initialPreset) { mutableStateOf(initialPreset?.apiKey.orEmpty()) }
    var modelId by remember(initialPreset) { mutableStateOf(initialPreset?.modelId.orEmpty()) }
    var supportsVision by remember(initialPreset) { mutableStateOf(initialPreset?.supportsVision ?: false) }
    var showKey by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    val requiredMsg = stringResource(R.string.models_preset_validation_error)

    ObsidianDialog(
        title = stringResource(
            if (initialPreset == null) R.string.models_add_preset else R.string.models_edit_preset
        ),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_save),
                onClick = {
                    if (name.isBlank() || baseUrl.isBlank() || modelId.isBlank()) {
                        validationError = requiredMsg
                    } else {
                        validationError = null
                        onSave(name, baseUrl, apiKey, modelId, supportsVision)
                    }
                }
            )
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; validationError = null },
            label = { Text(stringResource(R.string.models_preset_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; validationError = null },
            label = { Text(stringResource(R.string.models_base_url)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.ltr(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text(stringResource(R.string.models_api_key)) },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = null
                    )
                }
            },
            textStyle = MaterialTheme.typography.bodyMedium.ltr(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = modelId,
            onValueChange = { modelId = it; validationError = null },
            label = { Text(stringResource(R.string.models_model_id)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.ltr(),
            modifier = Modifier.fillMaxWidth()
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ObsidianSecondaryButton(
                text = if (isDiscovering) stringResource(R.string.state_loading) else stringResource(R.string.models_fetch_models),
                enabled = !isDiscovering && baseUrl.isNotBlank(),
                onClick = { onDiscover(baseUrl, apiKey) }
            )
        }

        if (discoveredModels.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                discoveredModels.take(16).forEach { id ->
                    if (id == modelId) {
                        ObsidianPrimaryButton(text = id, onClick = { modelId = id })
                    } else {
                        ObsidianSecondaryButton(text = id, onClick = { modelId = id })
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.models_supports_vision),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = supportsVision,
                onCheckedChange = { supportsVision = it },
                colors = appSwitchColors()
            )
        }

        val err = validationError ?: discoverError?.let { stringResource(R.string.models_preset_discover_error, it) }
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
internal fun CloudPresetCard(
    preset: ApiPreset,
    isActive: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = LocalAppTokens.current
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = preset.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (isActive) {
                    ObsidianStatusChip(label = stringResource(R.string.models_preset_selected), accentColor = tokens.success, showDot = true)
                }
            }
            Text(text = preset.baseUrl, style = CodeTextStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianStatusChip(label = preset.modelId, accentColor = tokens.codeText, isCode = true)
                ObsidianStatusChip(
                    label = stringResource(if (preset.apiKey.isNotBlank()) R.string.models_key_configured else R.string.models_key_empty),
                    accentColor = if (preset.apiKey.isNotBlank()) tokens.success else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (preset.supportsVision) {
                    ObsidianStatusChip(label = stringResource(R.string.models_vision_badge), accentColor = tokens.codeText)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isActive) {
                    ObsidianPrimaryButton(text = stringResource(R.string.models_use_preset), onClick = onUse)
                }
                ObsidianSecondaryButton(
                    text = stringResource(R.string.action_edit),
                    onClick = onEdit,
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) }
                )
                ObsidianSecondaryButton(
                    text = stringResource(R.string.action_delete),
                    onClick = onDelete,
                    contentColor = tokens.danger,
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) }
                )
            }
        }
    }
}
