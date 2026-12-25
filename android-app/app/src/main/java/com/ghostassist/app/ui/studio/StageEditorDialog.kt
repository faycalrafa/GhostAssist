package com.ghostassist.app.ui.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.theme.appSwitchColors
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSegmentedControl

/**
 * Obsidian modal editor for creating or updating an [IcmStage].
 */
@Composable
fun StageEditorDialog(
    initial: IcmStage?,
    defaultOrder: Int,
    onDismiss: () -> Unit,
    onSave: (IcmStage) -> Unit
) {
    val isEdit = initial != null
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var stageId by remember(initial) { mutableStateOf(initial?.id.orEmpty()) }
    var idEdited by remember(initial) { mutableStateOf(isEdit) }
    var instructions by remember(initial) { mutableStateOf(initial?.instructions.orEmpty()) }
    var outputFile by remember(initial) { mutableStateOf(initial?.outputFileName ?: "output.md") }
    var declaredInputs by remember(initial) {
        mutableStateOf(initial?.declaredInputs?.joinToString(", ").orEmpty())
    }
    var executionMode by remember(initial) {
        mutableStateOf(initial?.executionMode ?: StageExecutionMode.SINGLE_PASS)
    }
    var gatePolicy by remember(initial) {
        mutableStateOf(initial?.gatePolicy ?: GatePolicy.HUMAN_APPROVAL)
    }
    var checkMode by remember(initial) {
        mutableStateOf(initial?.checkMode ?: CheckMode.SCHEMA_REGEX)
    }
    var checkPattern by remember(initial) { mutableStateOf(initial?.checkPattern.orEmpty()) }
    var maxTokensText by remember(initial) { mutableStateOf((initial?.maxContextTokens ?: 8000).toString()) }
    var forceNoThinking by remember(initial) { mutableStateOf(initial?.forceNoThinking ?: true) }

    val singleLabel = stringResource(R.string.studio_mode_single)
    val fanoutLabel = stringResource(R.string.studio_mode_fanout)
    val humanGateLabel = stringResource(R.string.factories_gate_human)
    val autoGateLabel = stringResource(R.string.factories_gate_auto)
    val checkHumanLabel = stringResource(R.string.studio_check_human)
    val checkRegexLabel = stringResource(R.string.studio_check_regex)
    val checkJudgeLabel = stringResource(R.string.studio_check_judge)

    ObsidianDialog(
        title = stringResource(if (isEdit) R.string.studio_edit_stage else R.string.studio_add_stage),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_save),
                enabled = title.isNotBlank(),
                onClick = {
                    val safeId = sanitizeSlug(stageId.ifBlank { title }, fallback = "stage-$defaultOrder")
                    val parsedInputs = declaredInputs
                        .split(',', '\n')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val tokenCap = maxTokensText.toIntOrNull()?.coerceIn(512, 128000) ?: 8000
                    onSave(
                        IcmStage(
                            id = safeId,
                            order = initial?.order ?: defaultOrder,
                            title = title.trim(),
                            instructions = instructions.trim(),
                            declaredInputs = parsedInputs,
                            outputFileName = outputFile.trim().ifBlank { "output.md" },
                            executionMode = executionMode,
                            gatePolicy = gatePolicy,
                            checkMode = checkMode,
                            checkPattern = checkPattern.trim().ifBlank { null },
                            maxContextTokens = tokenCap,
                            forceNoThinking = forceNoThinking
                        )
                    )
                }
            )
        }
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                if (!idEdited) stageId = sanitizeSlug(it, fallback = "")
            },
            label = { Text(stringResource(R.string.studio_stage_title_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = stageId,
            onValueChange = {
                idEdited = true
                stageId = it
            },
            label = { Text(stringResource(R.string.studio_stage_id_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = instructions,
            onValueChange = { instructions = it },
            label = { Text(stringResource(R.string.studio_stage_prompt_label)) },
            minLines = 3,
            maxLines = 6,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = declaredInputs,
            onValueChange = { declaredInputs = it },
            label = { Text(stringResource(R.string.studio_inputs_label)) },
            placeholder = { Text(stringResource(R.string.studio_inputs_hint)) },
            minLines = 1,
            maxLines = 3,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = outputFile,
            onValueChange = { outputFile = it },
            label = { Text(stringResource(R.string.studio_output_file_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.studio_stage_mode_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ObsidianSegmentedControl(
                options = listOf(StageExecutionMode.SINGLE_PASS, StageExecutionMode.SLICE_FANOUT),
                selectedOption = executionMode,
                onOptionSelected = { executionMode = it },
                labelProvider = { if (it == StageExecutionMode.SINGLE_PASS) singleLabel else fanoutLabel }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.studio_gate_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ObsidianSegmentedControl(
                options = listOf(GatePolicy.HUMAN_APPROVAL, GatePolicy.AUTO_PROCEED),
                selectedOption = gatePolicy,
                onOptionSelected = { gatePolicy = it },
                labelProvider = { if (it == GatePolicy.HUMAN_APPROVAL) humanGateLabel else autoGateLabel }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.studio_check_mode_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ObsidianSegmentedControl(
                options = listOf(CheckMode.HUMAN_CHECK, CheckMode.SCHEMA_REGEX, CheckMode.MODEL_JUDGE),
                selectedOption = checkMode,
                onOptionSelected = { checkMode = it },
                labelProvider = {
                    when (it) {
                        CheckMode.HUMAN_CHECK -> checkHumanLabel
                        CheckMode.SCHEMA_REGEX -> checkRegexLabel
                        CheckMode.MODEL_JUDGE -> checkJudgeLabel
                    }
                }
            )
        }

        if (checkMode == CheckMode.SCHEMA_REGEX) {
            OutlinedTextField(
                value = checkPattern,
                onValueChange = { checkPattern = it },
                label = { Text(stringResource(R.string.studio_check_pattern_label)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            )
        }

        OutlinedTextField(
            value = maxTokensText,
            onValueChange = { value -> maxTokensText = value.filter { it.isDigit() } },
            label = { Text(stringResource(R.string.studio_token_cap_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.studio_force_no_thinking_label),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Switch(
                checked = forceNoThinking,
                onCheckedChange = { forceNoThinking = it },
                colors = appSwitchColors()
            )
        }
    }
}
