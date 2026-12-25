package com.ghostassist.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianSectionHeader
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar

@Composable
fun ChangelogScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppTokens.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.changelog_title),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                }
            }
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .readingColumn(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ObsidianStatusChip(
                            label = "v1.1.0",
                            accentColor = tokens.codeText,
                            isCode = true
                        )
                        Text(
                            text = stringResource(R.string.changelog_v110_heading),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.changelog_v110_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.changelog_v110_details),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ObsidianStatusChip(
                            label = "v1.0.0",
                            accentColor = tokens.codeText,
                            isCode = true
                        )
                        Text(
                            text = stringResource(R.string.changelog_v100_heading),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.changelog_v100_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ObsidianSectionHeader(title = stringResource(R.string.changelog_added_title))
                        Text(
                            text = stringResource(R.string.changelog_added_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ObsidianSectionHeader(title = stringResource(R.string.changelog_changed_title))
                        Text(
                            text = stringResource(R.string.changelog_changed_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ObsidianSectionHeader(title = stringResource(R.string.changelog_security_title))
                        Text(
                            text = stringResource(R.string.changelog_security_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
