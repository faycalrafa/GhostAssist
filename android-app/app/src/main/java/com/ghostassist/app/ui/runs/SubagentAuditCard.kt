package com.ghostassist.app.ui.runs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.theme.CodeTextStyle
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianStatusChip

/**
 * Immutable flat card showing context-isolation proof for a single zero-history subagent call.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubagentAuditCard(
    record: SubagentAuditRecord,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppTokens.current
    val statusColor = if (record.passed) tokens.success else tokens.danger
    val statusLabel = stringResource(if (record.passed) R.string.state_passed else R.string.state_failed)
    val budgetRatio = if (record.maxContextTokens > 0) {
        (record.estimatedTokens.toFloat() / record.maxContextTokens.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val barColor = when {
        budgetRatio >= 0.95f -> tokens.danger
        budgetRatio >= 0.75f -> tokens.warning
        else -> tokens.codeText
    }

    ObsidianCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ObsidianStatusChip(
                        label = record.stageId,
                        accentColor = tokens.codeText,
                        isCode = true
                    )
                    if (record.sliceIndex != null) {
                        ObsidianStatusChip(
                            label = stringResource(R.string.runs_slice_label, record.sliceIndex),
                            accentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    ObsidianStatusChip(
                        label = stringResource(R.string.runs_isolated_badge),
                        accentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ObsidianStatusChip(
                    label = statusLabel,
                    accentColor = statusColor,
                    showDot = true
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.runs_audit_session)}: ${record.sessionId.take(18)}",
                    style = CodeTextStyle,
                    color = tokens.codeText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.runs_audit_duration, record.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        R.string.runs_audit_tokens,
                        record.estimatedTokens,
                        record.maxContextTokens
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(tokens.codeBackground)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(budgetRatio)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(barColor)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.runs_audit_files),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (record.loadedInputs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.runs_no_files),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        record.loadedInputs.forEach { filePath ->
                            ObsidianStatusChip(
                                label = filePath,
                                accentColor = MaterialTheme.colorScheme.onSurface,
                                isCode = true
                            )
                        }
                    }
                }
            }

            if (record.verdictSummary.isNotBlank()) {
                Text(
                    text = record.verdictSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
