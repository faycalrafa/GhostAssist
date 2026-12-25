package com.ghostassist.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.AppLanguage
import com.ghostassist.app.domain.AppSettings
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.runtime.IcmRunnerForegroundService
import com.ghostassist.app.theme.GhostAssistTheme
import com.ghostassist.app.theme.applyThemedSystemBars
import com.ghostassist.app.ui.common.applyLocale
import com.ghostassist.app.ui.navigation.AppNavHost
import com.ghostassist.app.ui.navigation.AppScreen
import com.ghostassist.app.ui.navigation.GhostAssistDrawer
import com.ghostassist.app.ui.onboarding.FirstBootOnboardingScreen
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.PermissionUtils
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private var resumeTick = mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        val language = readSavedLanguage(newBase)
        super.attachBaseContext(applyLocale(newBase, language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appContext = applicationContext
        val settingsRepository = SettingsRepository.getInstance(appContext)
        val factoryRepository = rememberOrCreateFactoryRepo(appContext)

        setContent {
            val settings by settingsRepository.settings.collectAsState()
            val runnerState by IcmRunnerForegroundService.uiState.collectAsState()
            val scope = rememberCoroutineScope()
            val drawerState = rememberDrawerState(DrawerValue.Closed)

            var currentScreen by rememberSaveable { mutableStateOf(AppScreen.FACTORIES) }
            var selectedFactorySlug by rememberSaveable { mutableStateOf<String?>(null) }
            var settingsLoaded by remember { mutableStateOf(false) }

            val tick by resumeTick
            val canDrawOverlays = remember(tick) { PermissionUtils.canDrawOverlays(appContext) }
            val isAccessibilityEnabled = remember(tick) {
                PermissionUtils.isAccessibilityServiceEnabled(appContext)
            }

            LaunchedEffect(Unit) {
                try {
                    settingsRepository.load()
                    factoryRepository.initializeIfEmpty()
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Failed initializing MainActivity state: ${t.message}", t)
                } finally {
                    settingsLoaded = true
                }
            }

            LaunchedEffect(settings.themeMode) {
                applyThemedSystemBars(settings.themeMode)
            }

            BackHandler(enabled = drawerState.isOpen || currentScreen != AppScreen.FACTORIES) {
                when {
                    drawerState.isOpen -> scope.launch { drawerState.close() }
                    currentScreen == AppScreen.FACTORY_STUDIO -> currentScreen = AppScreen.FACTORIES
                    currentScreen != AppScreen.FACTORIES -> currentScreen = AppScreen.FACTORIES
                }
            }

            GhostAssistTheme(themeMode = settings.themeMode) {
                if (settingsLoaded && !settings.hasCompletedOnboarding) {
                    FirstBootOnboardingScreen(
                        initialOverlayEnabled = settings.ghostPet.overlayEnabled,
                        onComplete = { enableCompanion ->
                            scope.launch {
                                try {
                                    settingsRepository.updateGhostPet {
                                        it.copy(overlayEnabled = enableCompanion, tucked = false)
                                    }
                                    settingsRepository.setOnboardingCompleted(true)
                                } catch (t: Throwable) {
                                    AppLogger.e(TAG, "Failed completing onboarding: ${t.message}", t)
                                }
                            }
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        ModalNavigationDrawer(
                            drawerState = drawerState,
                            drawerContent = {
                                GhostAssistDrawer(
                                    currentScreen = currentScreen,
                                    runnerState = runnerState,
                                    onSelectScreen = { target ->
                                        currentScreen = target
                                        scope.launch { drawerState.close() }
                                    }
                                )
                            }
                        ) {
                            AppNavHost(
                                currentScreen = currentScreen,
                                selectedFactorySlug = selectedFactorySlug,
                                factoryRepository = factoryRepository,
                                runnerState = runnerState,
                                canDrawOverlays = canDrawOverlays,
                                isAccessibilityEnabled = isAccessibilityEnabled,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onNavigate = { target -> currentScreen = target },
                                onOpenStudio = { slug ->
                                    selectedFactorySlug = slug
                                    currentScreen = AppScreen.FACTORY_STUDIO
                                },
                                onStartRun = { slug, requestText, gatePolicy ->
                                    IcmRunnerForegroundService.startRun(
                                        context = appContext,
                                        factorySlug = slug,
                                        requestText = requestText,
                                        gatePolicy = gatePolicy
                                    )
                                    currentScreen = AppScreen.RUN_INSPECTOR
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }

    private fun readSavedLanguage(context: Context): AppLanguage {
        return try {
            val file = File(context.filesDir, SettingsRepository.SETTINGS_FILE_NAME)
            if (!file.exists()) return AppLanguage.SYSTEM
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) return AppLanguage.SYSTEM
            AtomicJsonStore(file).json.decodeFromString(AppSettings.serializer(), raw).language
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed reading saved locale, defaulting to SYSTEM: ${t.message}", t)
            AppLanguage.SYSTEM
        }
    }

    private fun rememberOrCreateFactoryRepo(context: Context): FactoryRepository {
        val rootDir = File(context.filesDir, IcmRunnerForegroundService.WORKSPACES_DIR_NAME)
        return sharedFactoryRepository ?: synchronized(MainActivity::class.java) {
            sharedFactoryRepository ?: FactoryRepository(rootDir).also { sharedFactoryRepository = it }
        }
    }

    companion object {
        private const val TAG = "MainActivity"

        @Volatile
        private var sharedFactoryRepository: FactoryRepository? = null
    }
}
