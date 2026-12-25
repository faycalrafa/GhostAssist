package com.ghostassist.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ghostassist.app.data.CommandRepository
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.data.VoiceActionRepository
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.runtime.IcmRunnerUiState
import com.ghostassist.app.llm.EngineCoordinator
import com.ghostassist.app.llm.ModelStorageRepository
import com.ghostassist.app.ui.ghost.GhostPlaygroundScreen
import com.ghostassist.app.ui.home.FactoriesHubScreen
import com.ghostassist.app.ui.models.ModelHubScreen
import com.ghostassist.app.ui.runs.RunInspectorScreen
import com.ghostassist.app.ui.settings.AboutScreen
import com.ghostassist.app.ui.settings.ChangelogScreen
import com.ghostassist.app.ui.settings.DevLogsScreen
import com.ghostassist.app.ui.settings.SettingsScreen
import com.ghostassist.app.ui.settings.SetupPermissionsScreen
import com.ghostassist.app.ui.studio.FactoryStudioScreen
import com.ghostassist.app.ui.voice.VoiceActionsScreen

/**
 * Central navigation host dispatching across all GhostAssist screens.
 */
@Composable
fun AppNavHost(
    currentScreen: AppScreen,
    selectedFactorySlug: String?,
    factoryRepository: FactoryRepository,
    runnerState: IcmRunnerUiState,
    canDrawOverlays: Boolean,
    isAccessibilityEnabled: Boolean,
    onOpenDrawer: () -> Unit,
    onNavigate: (AppScreen) -> Unit,
    onOpenStudio: (String) -> Unit,
    onStartRun: (factorySlug: String, requestText: String, gatePolicy: GatePolicy) -> Unit,
    modifier: Modifier = Modifier
) {
    val appContext = LocalContext.current.applicationContext
    val settingsRepository = remember(appContext) { SettingsRepository.getInstance(appContext) }
    val commandRepository = remember(appContext) { CommandRepository.getInstance(appContext) }
    val voiceActionRepository = remember(appContext) { VoiceActionRepository.getInstance(appContext) }
    val engineCoordinator = remember(appContext) { EngineCoordinator.getInstance(appContext) }
    val modelStorageRepository = remember(appContext) { ModelStorageRepository.getInstance(appContext) }

    Box(modifier = modifier.fillMaxSize()) {
        when (currentScreen) {
            AppScreen.FACTORIES -> FactoriesHubScreen(
                factoryRepository = factoryRepository,
                runnerState = runnerState,
                canDrawOverlays = canDrawOverlays,
                isAccessibilityEnabled = isAccessibilityEnabled,
                onOpenDrawer = onOpenDrawer,
                onEditFactory = onOpenStudio,
                onOpenRunInspector = { onNavigate(AppScreen.RUN_INSPECTOR) },
                onOpenPermissions = { onNavigate(AppScreen.PERMISSIONS) },
                onStartRun = onStartRun
            )

            AppScreen.FACTORY_STUDIO -> {
                val slug = selectedFactorySlug
                if (slug.isNullOrBlank()) {
                    FactoriesHubScreen(
                        factoryRepository = factoryRepository,
                        runnerState = runnerState,
                        canDrawOverlays = canDrawOverlays,
                        isAccessibilityEnabled = isAccessibilityEnabled,
                        onOpenDrawer = onOpenDrawer,
                        onEditFactory = onOpenStudio,
                        onOpenRunInspector = { onNavigate(AppScreen.RUN_INSPECTOR) },
                        onOpenPermissions = { onNavigate(AppScreen.PERMISSIONS) },
                        onStartRun = onStartRun
                    )
                } else {
                    FactoryStudioScreen(
                        factorySlug = slug,
                        factoryRepository = factoryRepository,
                        onNavigateBack = { onNavigate(AppScreen.FACTORIES) }
                    )
                }
            }

            AppScreen.RUN_INSPECTOR -> RunInspectorScreen(
                factoryRepository = factoryRepository,
                runnerState = runnerState,
                onOpenDrawer = onOpenDrawer
            )

            AppScreen.GHOST_PLAYGROUND -> GhostPlaygroundScreen(
                settingsRepository = settingsRepository,
                commandRepository = commandRepository,
                canDrawOverlays = canDrawOverlays,
                onOpenPermissions = { onNavigate(AppScreen.PERMISSIONS) },
                onOpenDrawer = onOpenDrawer
            )

            AppScreen.VOICE_ACTIONS -> VoiceActionsScreen(
                voiceActionRepository = voiceActionRepository,
                onOpenDrawer = onOpenDrawer
            )

            AppScreen.MODEL_HUB -> ModelHubScreen(
                settingsRepository = settingsRepository,
                engineCoordinator = engineCoordinator,
                modelStorageRepository = modelStorageRepository,
                onOpenDrawer = onOpenDrawer
            )

            AppScreen.SETTINGS -> SettingsScreen(
                settingsRepository = settingsRepository,
                factoryRepository = factoryRepository,
                engineCoordinator = engineCoordinator,
                onOpenDrawer = onOpenDrawer,
                onNavigate = onNavigate
            )

            AppScreen.PERMISSIONS -> SetupPermissionsScreen(
                onOpenDrawer = onOpenDrawer
            )

            AppScreen.DEV_LOGS -> DevLogsScreen(
                onOpenDrawer = onOpenDrawer
            )

            AppScreen.ABOUT -> AboutScreen(
                onOpenDrawer = onOpenDrawer,
                onOpenChangelog = { onNavigate(AppScreen.CHANGELOG) }
            )

            AppScreen.CHANGELOG -> ChangelogScreen(
                onOpenDrawer = onOpenDrawer
            )
        }
    }
}
