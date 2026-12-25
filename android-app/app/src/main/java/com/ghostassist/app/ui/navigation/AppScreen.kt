package com.ghostassist.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import com.ghostassist.app.R

/**
 * Top-level routes for GhostAssist navigation.
 */
enum class AppScreen(
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val showInDrawer: Boolean,
    val isSystemSection: Boolean = false,
    val sectionKey: String
) {
    FACTORIES(
        titleRes = R.string.nav_factories,
        icon = Icons.Outlined.Build,
        showInDrawer = true,
        sectionKey = "factories"
    ),
    FACTORY_STUDIO(
        titleRes = R.string.studio_title,
        icon = Icons.Outlined.Description,
        showInDrawer = false,
        sectionKey = "studio"
    ),
    RUN_INSPECTOR(
        titleRes = R.string.nav_runs,
        icon = Icons.Outlined.PlayCircle,
        showInDrawer = true,
        sectionKey = "runs"
    ),
    GHOST_PLAYGROUND(
        titleRes = R.string.nav_ghost,
        icon = Icons.Outlined.AutoAwesome,
        showInDrawer = true,
        sectionKey = "ghost"
    ),
    VOICE_ACTIONS(
        titleRes = R.string.nav_voice_actions,
        icon = Icons.Outlined.RecordVoiceOver,
        showInDrawer = true,
        sectionKey = "voice_actions"
    ),
    MODEL_HUB(
        titleRes = R.string.nav_models,
        icon = Icons.Outlined.Memory,
        showInDrawer = true,
        sectionKey = "models"
    ),
    SETTINGS(
        titleRes = R.string.nav_settings,
        icon = Icons.Outlined.Settings,
        showInDrawer = true,
        isSystemSection = true,
        sectionKey = "settings"
    ),
    PERMISSIONS(
        titleRes = R.string.nav_permissions,
        icon = Icons.Outlined.Security,
        showInDrawer = true,
        isSystemSection = true,
        sectionKey = "permissions"
    ),
    DEV_LOGS(
        titleRes = R.string.nav_logs,
        icon = Icons.Outlined.Terminal,
        showInDrawer = true,
        isSystemSection = true,
        sectionKey = "logs"
    ),
    ABOUT(
        titleRes = R.string.nav_about,
        icon = Icons.Outlined.Info,
        showInDrawer = true,
        isSystemSection = true,
        sectionKey = "about"
    ),
    CHANGELOG(
        titleRes = R.string.nav_changelog,
        icon = Icons.Outlined.History,
        showInDrawer = true,
        isSystemSection = true,
        sectionKey = "changelog"
    )
}
