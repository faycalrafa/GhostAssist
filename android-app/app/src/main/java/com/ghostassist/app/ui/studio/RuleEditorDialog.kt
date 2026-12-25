package com.ghostassist.app.ui.studio

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import com.ghostassist.app.R
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton

/**
 * Obsidian modal editor for creating or updating an [IcmRule].
 */
@Composable
fun RuleEditorDialog(
    initial: IcmRule?,
    defaultOrder: Int,
    onDismiss: () -> Unit,
    onSave: (IcmRule) -> Unit
) {
    val isEdit = initial != null
    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var body by remember(initial) { mutableStateOf(initial?.content.orEmpty()) }
    var orderText by remember(initial) { mutableStateOf((initial?.order ?: defaultOrder).toString()) }

    ObsidianDialog(
        title = stringResource(if (isEdit) R.string.studio_edit_rule else R.string.studio_add_rule),
        onDismissRequest = onDismiss,
        buttons = {
            ObsidianSecondaryButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_save),
                enabled = title.isNotBlank(),
                onClick = {
                    val safeId = initial?.id ?: sanitizeSlug(title, fallback = "rule-$defaultOrder")
                    val order = orderText.toIntOrNull()?.coerceAtLeast(0) ?: defaultOrder
                    onSave(
                        IcmRule(
                            id = safeId,
                            title = title.trim(),
                            content = body.trim(),
                            order = order
                        )
                    )
                }
            )
        }
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.studio_rule_title_label)) },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = orderText,
            onValueChange = { value -> orderText = value.filter { it.isDigit() } },
            label = { Text(stringResource(R.string.studio_rule_order_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            label = { Text(stringResource(R.string.studio_rule_body_label)) },
            minLines = 4,
            maxLines = 8,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
