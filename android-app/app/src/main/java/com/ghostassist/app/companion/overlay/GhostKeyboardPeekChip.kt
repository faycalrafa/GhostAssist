package com.ghostassist.app.companion.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostassist.app.R
import com.ghostassist.app.theme.LocalAppTokens

/**
 * Compact pill rendered directly above the Ghost in Keyboard Mode.
 * Displays the detected `:cmd` badge (e.g. `:fix`, `:fr`, `:icm:feature`) when present
 * or busy, and an Undo chip right after an in-place replacement.
 */
@Composable
fun GhostKeyboardPeekChip(
    badgeText: String?,
    canUndo: Boolean,
    isBusy: Boolean,
    onExecute: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showCommand = !badgeText.isNullOrBlank() || isBusy
    if (!showCommand && !canUndo) return
    val tokens = LocalAppTokens.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (canUndo) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = tokens.warning,
                border = BorderStroke(1.dp, tokens.hairline),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.clickable(onClick = onUndo)
            ) {
                Text(
                    text = stringResource(R.string.action_undo),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }

        if (showCommand) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = tokens.codeText,
                border = BorderStroke(1.dp, tokens.hairline),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier.clickable(enabled = !isBusy, onClick = onExecute)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.6.dp,
                            color = tokens.codeText
                        )
                    }
                    if (!badgeText.isNullOrBlank()) {
                        Text(
                            text = badgeText,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

/**
 * Long-press quick `:cmd` strip for Keyboard Mode (`:fix`, `:fr`, `:en`, `:ar`, plus `Undo`).
 */
@Composable
fun GhostQuickCommandStrip(
    canUndo: Boolean,
    onSelectCommand: (String) -> Unit,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppTokens.current
    val quickTriggers = listOf(":fix", ":fr", ":en", ":ar")

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, tokens.hairline),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (trigger in quickTriggers) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = tokens.codeBackground,
                    border = BorderStroke(1.dp, tokens.hairline),
                    modifier = Modifier.clickable {
                        onSelectCommand(trigger)
                        onDismiss()
                    }
                ) {
                    Text(
                        text = trigger,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = tokens.codeText,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            if (canUndo) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, tokens.hairline),
                    modifier = Modifier.clickable {
                        onUndo()
                        onDismiss()
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_undo),
                        fontSize = 12.sp,
                        color = tokens.warning,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Text(
                text = "×",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
