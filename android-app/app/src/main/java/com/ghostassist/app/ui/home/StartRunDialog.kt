package com.ghostassist.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSegmentedControl
import com.ghostassist.app.ui.common.ObsidianStatusChip

/**
 * Dialog for launching a new isolated ICM Factory run with gate policy selection.
 */
@Composable
fun StartRunDialog(
    factory: IcmFactory,
    onDismiss: () -> Unit,
    onStart: (requestText: String, gatePolicy: GatePolicy) -> Unit
) {
    val tokens = LocalAppTokens.current
    var requestText by remember(factory.safeSlug) { mutableStateOf("") }
    var gatePolicy by remember(factory.safeSlug) { mutableStateOf(GatePolicy.HUMAN_APPROVAL) }
    var showError by remember { mutableStateOf(false) }

    val humanLabel = stringResource(R.string.factories_gate_human)
    val autoLabel = stringResource(R.string.factories_gate_auto)

    ObsidianDialog(
        title = stringResource(R.string.factories_start_run_title),
        subtitle = stringResource(R.string.factories_start_run_subtitle),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_start),
                onClick = {
                    val trimmed = requestText.trim()
                    if (trimmed.isEmpty()) {
                        showError = true
                    } else {
                        onStart(trimmed, gatePolicy)
                    }
                }
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = factory.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            ObsidianStatusChip(
                label = factory.effectiveTrigger,
                accentColor = tokens.codeText,
                isCode = true
            )
        }

        OutlinedTextField(
            value = requestText,
            onValueChange = {
                requestText = it
                if (showError && it.isNotBlank()) showError = false
            },
            label = { Text(stringResource(R.string.factories_start_run_hint)) },
            isError = showError,
            supportingText = if (showError) {
                { Text(stringResource(R.string.factories_request_required)) }
            } else {
                null
            },
            minLines = 3,
            maxLines = 6,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.factories_gate_policy_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ObsidianSegmentedControl(
                options = listOf(GatePolicy.HUMAN_APPROVAL, GatePolicy.AUTO_PROCEED),
                selectedOption = gatePolicy,
                onOptionSelected = { gatePolicy = it },
                labelProvider = { policy ->
                    if (policy == GatePolicy.HUMAN_APPROVAL) humanLabel else autoLabel
                }
            )
        }
    }
}
