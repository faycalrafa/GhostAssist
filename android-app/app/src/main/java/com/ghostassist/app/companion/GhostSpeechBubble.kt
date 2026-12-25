package com.ghostassist.app.companion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghostassist.app.domain.GhostBubbleState
import com.ghostassist.app.theme.LocalAppTokens

/**
 * Obsidian elevated speech bubble matching `ghost.css`'s `.ghost-bubble`:
 * elevated `#1E1E21` surface, 1dp hairline border, 12dp radius, optional actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GhostSpeechBubble(
    state: GhostBubbleState,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 250.dp,
    onPrimaryAction: (() -> Unit)? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    val tokens = LocalAppTokens.current
    AnimatedVisibility(
        visible = state.isVisible && state.text.isNotBlank(),
        enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { 10 },
        exit = fadeOut(tween(180)),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.widthIn(max = maxWidth),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, tokens.hairline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = state.text,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                )
                val hasPrimary = !state.primaryActionLabel.isNullOrBlank() && onPrimaryAction != null
                val hasSecondary = !state.secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null
                if (hasPrimary || hasSecondary) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (hasPrimary) {
                            Button(
                                onClick = onPrimaryAction,
                                modifier = Modifier.defaultMinSize(minHeight = 32.dp),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
                            ) {
                                Text(
                                    text = state.primaryActionLabel,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        if (hasSecondary) {
                            OutlinedButton(
                                onClick = onSecondaryAction,
                                modifier = Modifier.defaultMinSize(minHeight = 32.dp),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
                                border = BorderStroke(1.dp, tokens.hairline)
                            ) {
                                Text(
                                    text = state.secondaryActionLabel,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
