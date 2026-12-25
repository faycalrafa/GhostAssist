package com.ghostassist.app.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.AppLanguage
import com.ghostassist.app.domain.ThemeMode
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.llm.EngineCoordinator
import com.ghostassist.app.server.LocalHttpServer
import com.ghostassist.app.server.LocalServerConfig
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.appSwitchColors
import com.ghostassist.app.theme.ltr
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSectionHeader
import com.ghostassist.app.ui.common.ObsidianSegmentedControl
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.ui.navigation.AppScreen
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.PermissionUtils
import com.ghostassist.app.voice.WakeWordForegroundService
import kotlinx.coroutines.launch

/** Lightweight process-local holder so toggling the Ktor server survives recomposition. */
private object LocalServerHost {
    @Volatile
    private var server: LocalHttpServer? = null

    val isRunning: Boolean get() = server?.isRunning == true
    val activePort: Int? get() = server?.boundPort

    @Synchronized
    fun start(
        sessionFactory: com.ghostassist.app.llm.LlmSessionFactory,
        factoryRepository: FactoryRepository,
        port: Int
    ): Boolean {
        stop()
        val safePort = LocalServerConfig.sanitizePort(port)
        val instance = LocalHttpServer(
            sessionFactory = sessionFactory,
            port = safePort,
            factoryRepository = factoryRepository
        )
        return if (instance.start()) {
            server = instance
            true
        } else {
            false
        }
    }

    @Synchronized
    fun stop() {
        try {
            server?.stop()
        } catch (t: Throwable) {
            AppLogger.e("LocalServerHost", "Failed stopping local server: ${t.message}", t)
        } finally {
            server = null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    factoryRepository: FactoryRepository,
    engineCoordinator: EngineCoordinator,
    onOpenDrawer: () -> Unit,
    onNavigate: (AppScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settings.collectAsState()
    val tokens = LocalAppTokens.current

    var portText by remember(settings.localServerPort) { mutableStateOf(settings.localServerPort.toString()) }
    var serverRunning by remember { mutableStateOf(LocalServerHost.isRunning) }
    var serverMessage by remember { mutableStateOf<String?>(null) }
    var isServerError by remember { mutableStateOf(false) }
    var wakeMessage by remember { mutableStateOf<String?>(null) }

    val portInvalidMsg = stringResource(R.string.settings_port_invalid)
    val wakeMicNeededMsg = stringResource(R.string.settings_wake_mic_needed)
    val themeLabels = mapOf(
        ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light)
    )
    val langLabels = mapOf(
        AppLanguage.SYSTEM to stringResource(R.string.settings_lang_system),
        AppLanguage.EN to stringResource(R.string.settings_lang_en),
        AppLanguage.FR to stringResource(R.string.settings_lang_fr),
        AppLanguage.AR to stringResource(R.string.settings_lang_ar)
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.settings_title),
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
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ObsidianSectionHeader(title = stringResource(R.string.settings_appearance_section))

                        Text(
                            text = stringResource(R.string.settings_theme_label),
                            style = MaterialTheme.typography.titleSmall
                        )
                        ObsidianSegmentedControl(
                            options = listOf(ThemeMode.DARK, ThemeMode.LIGHT),
                            selectedOption = settings.themeMode,
                            onOptionSelected = { mode ->
                                scope.launch { settingsRepository.setThemeMode(mode) }
                            },
                            labelProvider = { themeLabels.getValue(it) }
                        )

                        Text(
                            text = stringResource(R.string.settings_language_label),
                            style = MaterialTheme.typography.titleSmall
                        )
                        ObsidianSegmentedControl(
                            options = listOf(AppLanguage.SYSTEM, AppLanguage.EN, AppLanguage.FR, AppLanguage.AR),
                            selectedOption = settings.language,
                            onOptionSelected = { lang ->
                                if (lang != settings.language) {
                                    scope.launch {
                                        settingsRepository.setLanguage(lang)
                                        activity?.recreate()
                                    }
                                }
                            },
                            labelProvider = { langLabels.getValue(it) }
                        )
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ObsidianSectionHeader(title = stringResource(R.string.settings_services_section))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_local_server),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.settings_local_server_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.localServerEnabled,
                                onCheckedChange = { enabled ->
                                    val port = portText.toIntOrNull()?.takeIf { it in LocalServerConfig.MIN_PORT..LocalServerConfig.MAX_PORT }
                                        ?: settings.localServerPort
                                    scope.launch {
                                        settingsRepository.setLocalServer(enabled, port)
                                        if (enabled) {
                                            val ok = LocalServerHost.start(engineCoordinator.sessionFactory, factoryRepository, port)
                                            serverRunning = ok
                                            isServerError = !ok
                                            serverMessage = if (ok) {
                                                context.getString(R.string.settings_server_running, port)
                                            } else {
                                                context.getString(R.string.settings_server_start_error, port)
                                            }
                                        } else {
                                            LocalServerHost.stop()
                                            serverRunning = false
                                            isServerError = false
                                            serverMessage = context.getString(R.string.settings_server_stopped)
                                        }
                                    }
                                },
                                colors = appSwitchColors()
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                                label = { Text(stringResource(R.string.settings_server_port)) },
                                placeholder = { Text(stringResource(R.string.settings_port_hint)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = MaterialTheme.typography.bodyMedium.ltr(),
                                modifier = Modifier.fillMaxWidth(0.55f)
                            )
                            ObsidianSecondaryButton(
                                text = stringResource(R.string.settings_apply_port),
                                onClick = {
                                    val parsed = portText.toIntOrNull()
                                    if (parsed == null || parsed !in LocalServerConfig.MIN_PORT..LocalServerConfig.MAX_PORT) {
                                        isServerError = true
                                        serverMessage = portInvalidMsg
                                    } else {
                                        scope.launch {
                                            settingsRepository.setLocalServer(settings.localServerEnabled, parsed)
                                            if (settings.localServerEnabled) {
                                                val ok = LocalServerHost.start(engineCoordinator.sessionFactory, factoryRepository, parsed)
                                                serverRunning = ok
                                                isServerError = !ok
                                                serverMessage = if (ok) {
                                                    context.getString(R.string.settings_server_running, parsed)
                                                } else {
                                                    context.getString(R.string.settings_server_start_error, parsed)
                                                }
                                            } else {
                                                isServerError = false
                                                serverMessage = null
                                            }
                                        }
                                    }
                                }
                            )
                        }

                        val statusText = serverMessage ?: if (serverRunning) {
                            stringResource(R.string.settings_server_running, LocalServerHost.activePort ?: settings.localServerPort)
                        } else {
                            stringResource(R.string.settings_server_stopped)
                        }
                        ObsidianStatusChip(
                            label = statusText,
                            accentColor = when {
                                isServerError -> tokens.danger
                                serverRunning -> tokens.success
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            showDot = true
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_wake_word),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.settings_wake_word_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.wakeWordEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !PermissionUtils.hasRecordAudioPermission(context)) {
                                        wakeMessage = wakeMicNeededMsg
                                        onNavigate(AppScreen.PERMISSIONS)
                                    } else {
                                        wakeMessage = null
                                        scope.launch { settingsRepository.setWakeWordEnabled(enabled) }
                                        if (enabled) {
                                            WakeWordForegroundService.startService(context)
                                        } else {
                                            WakeWordForegroundService.stopService(context)
                                        }
                                    }
                                },
                                colors = appSwitchColors()
                            )
                        }
                        if (!wakeMessage.isNullOrBlank()) {
                            Text(
                                text = wakeMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.warning
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(R.string.settings_vision_assist),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.settings_vision_assist_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.screenAssistVisionEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch { settingsRepository.setScreenAssistVisionEnabled(enabled) }
                                },
                                colors = appSwitchColors()
                            )
                        }
                    }
                }
            }

            item {
                PhononTtsCard(
                    settings = settings,
                    settingsRepository = settingsRepository
                )
            }

            item {
                ObsidianSectionHeader(title = stringResource(R.string.settings_system_section))
            }
            item {
                SystemLinkCard(
                    icon = Icons.Outlined.Security,
                    title = stringResource(R.string.nav_permissions),
                    description = stringResource(R.string.settings_system_permissions_desc),
                    onClick = { onNavigate(AppScreen.PERMISSIONS) }
                )
            }
            item {
                SystemLinkCard(
                    icon = Icons.Outlined.Terminal,
                    title = stringResource(R.string.nav_logs),
                    description = stringResource(R.string.settings_system_logs_desc),
                    onClick = { onNavigate(AppScreen.DEV_LOGS) }
                )
            }
            item {
                SystemLinkCard(
                    icon = Icons.Outlined.Info,
                    title = stringResource(R.string.nav_about),
                    description = stringResource(R.string.settings_system_about_desc),
                    onClick = { onNavigate(AppScreen.ABOUT) }
                )
            }
            item {
                SystemLinkCard(
                    icon = Icons.Outlined.History,
                    title = stringResource(R.string.nav_changelog),
                    description = stringResource(R.string.settings_system_changelog_desc),
                    onClick = { onNavigate(AppScreen.CHANGELOG) }
                )
            }
        }
    }
}

@Composable
private fun SystemLinkCard(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    ObsidianCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(text = description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
