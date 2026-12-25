package com.ghostassist.app.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.icm.runtime.IcmRunnerUiState
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.ui.common.ObsidianStatusChip

/**
 * Flat Linear/Obsidian navigation drawer with the GhostAssist vector icon header.
 */
@Composable
fun GhostAssistDrawer(
    currentScreen: AppScreen,
    runnerState: IcmRunnerUiState,
    onSelectScreen: (AppScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAppTokens.current
    val mainItems = AppScreen.entries.filter { it.showInDrawer && !it.isSystemSection }
    val systemItems = AppScreen.entries.filter { it.showInDrawer && it.isSystemSection }

    ModalDrawerSheet(
        modifier = modifier
            .widthIn(max = 304.dp)
            .fillMaxHeight()
            .border(BorderStroke(1.dp, tokens.panelDivider), RectangleShape),
        drawerShape = RectangleShape,
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        drawerTonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.background)
                        .border(BorderStroke(1.dp, tokens.hairline), MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_ghost_launcher),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier.size(34.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.nav_drawer_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.nav_drawer_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (runnerState.isRunning || runnerState.status == RunStatus.AWAITING_GATE) {
                Spacer(modifier = Modifier.height(8.dp))
                val chipColor = if (runnerState.status == RunStatus.AWAITING_GATE) tokens.warning else tokens.success
                val chipLabel = if (runnerState.status == RunStatus.AWAITING_GATE) {
                    stringResource(R.string.runs_awaiting_gate)
                } else {
                    stringResource(R.string.state_running)
                }
                ObsidianStatusChip(
                    label = "${runnerState.factorySlug.orEmpty()} · $chipLabel".trimStart(' ', '·'),
                    accentColor = chipColor,
                    showDot = true,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .clickable { onSelectScreen(AppScreen.RUN_INSPECTOR) }
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = tokens.panelDivider)
            Spacer(modifier = Modifier.height(12.dp))

            mainItems.forEach { screen ->
                val isSelected = currentScreen == screen ||
                    (currentScreen == AppScreen.FACTORY_STUDIO && screen == AppScreen.FACTORIES)
                DrawerNavRow(
                    screen = screen,
                    selected = isSelected,
                    onClick = { onSelectScreen(screen) }
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 1.dp, color = tokens.panelDivider)
            Spacer(modifier = Modifier.height(12.dp))

            systemItems.forEach { screen ->
                DrawerNavRow(
                    screen = screen,
                    selected = currentScreen == screen,
                    onClick = { onSelectScreen(screen) }
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun DrawerNavRow(
    screen: AppScreen,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalAppTokens.current
    val shape = MaterialTheme.shapes.small
    val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val contentColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) tokens.hairline else Color.Transparent,
                shape = shape
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = screen.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = stringResource(screen.titleRes),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
