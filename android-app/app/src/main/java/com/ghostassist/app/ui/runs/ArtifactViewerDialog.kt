package com.ghostassist.app.ui.runs

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.theme.CodeTextStyle
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.util.ClipboardHelper

/**
 * Full-width Obsidian Markdown artifact viewer dialog with copy support.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArtifactViewerDialog(
    state: ArtifactViewerState,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalAppTokens.current
    val copiedToast = stringResource(R.string.runs_copied_artifact)
    val emptyText = stringResource(R.string.runs_artifact_empty)
    val displayText = state.content.ifBlank { emptyText }

    ObsidianDialog(
        title = state.title.ifBlank { stringResource(R.string.runs_artifact_title) },
        subtitle = state.relativePath,
        onDismissRequest = onDismiss,
        buttons = {
            if (state.content.isNotBlank()) {
                ObsidianSecondaryButton(
                    text = stringResource(R.string.action_copy),
                    onClick = {
                        ClipboardHelper.copyText(
                            context = context,
                            text = state.content,
                            label = state.title,
                            showToast = true,
                            toastMessage = copiedToast
                        )
                    }
                )
            }
            ObsidianPrimaryButton(
                text = stringResource(R.string.action_close),
                onClick = onDismiss
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .background(tokens.codeBackground)
                .border(1.dp, tokens.hairline, MaterialTheme.shapes.small)
                .padding(12.dp)
        ) {
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = displayText,
                        style = CodeTextStyle,
                        color = if (state.content.isNotBlank()) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
