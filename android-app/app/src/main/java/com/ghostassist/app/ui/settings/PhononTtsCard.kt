package com.ghostassist.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ghostassist.app.R
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.AppSettings
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.ltr
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.voice.GhostTtsManager
import com.ghostassist.app.voice.PhononEngineManager
import com.ghostassist.app.voice.PhononEngineStatus
import kotlinx.coroutines.launch
import java.util.Locale

/** Settings card to install, update, toggle, manage, and test the Phonon Voices companion TTS app. */
@Composable
fun PhononTtsCard(
    settings: AppSettings,
    settingsRepository: SettingsRepository,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokens = LocalAppTokens.current
    val status by PhononEngineManager.status.collectAsState()
    val ttsManager = remember(context) { GhostTtsManager.getInstance(context) }
    val testSample = stringResource(R.string.phonon_silent_mode_hint)

    var sliderRate by remember(settings.ttsSpeechRate) { mutableFloatStateOf(settings.ttsSpeechRate) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { PhononEngineManager.refresh(context) }
    }

    val isInstalled = status is PhononEngineStatus.Installed || status is PhononEngineStatus.UpdateAvailable
    val isActive = isInstalled && settings.ttsEnginePackage == PhononEngineManager.PACKAGE

    val chipLabel = when {
        isActive -> stringResource(R.string.state_active)
        isInstalled -> stringResource(R.string.state_enabled)
        else -> stringResource(R.string.state_missing)
    }
    val chipColor = when {
        isActive -> tokens.success
        isInstalled -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ObsidianCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.phonon_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                ObsidianStatusChip(
                    label = chipLabel,
                    accentColor = chipColor,
                    showDot = true
                )
            }

            Text(
                text = stringResource(R.string.phonon_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (val current = status) {
                is PhononEngineStatus.NotInstalled -> {
                    val label = current.release?.let {
                        stringResource(R.string.phonon_get_size, "${megabytes(it.size)} MB")
                    } ?: stringResource(R.string.phonon_get)
                    ObsidianPrimaryButton(
                        text = label,
                        onClick = { PhononEngineManager.download(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is PhononEngineStatus.Downloading -> {
                    LinearProgressIndicator(
                        progress = { current.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${(current.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall.ltr(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ObsidianSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { PhononEngineManager.cancel(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is PhononEngineStatus.ReadyToInstall -> {
                    ObsidianPrimaryButton(
                        text = stringResource(R.string.about_download_install),
                        onClick = { PhononEngineManager.install(context, current.file) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is PhononEngineStatus.Failed -> {
                    Text(
                        text = stringResource(current.messageRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.danger
                    )
                    ObsidianSecondaryButton(
                        text = stringResource(R.string.action_retry),
                        onClick = { PhononEngineManager.download(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is PhononEngineStatus.Installed -> {
                    InstalledPhononActions(
                        isActive = isActive,
                        onToggleUse = { usePhonon ->
                            scope.launch {
                                settingsRepository.setTtsEnginePackage(
                                    if (usePhonon) PhononEngineManager.PACKAGE else null
                                )
                            }
                        },
                        onManageVoices = { PhononEngineManager.openPhononApp(context) },
                        onTestVoice = {
                            val enginePkg = if (isActive) PhononEngineManager.PACKAGE else settings.ttsEnginePackage
                            ttsManager.speak(testSample, enginePkg, sliderRate)
                        }
                    )
                }

                is PhononEngineStatus.UpdateAvailable -> {
                    InstalledPhononActions(
                        isActive = isActive,
                        onToggleUse = { usePhonon ->
                            scope.launch {
                                settingsRepository.setTtsEnginePackage(
                                    if (usePhonon) PhononEngineManager.PACKAGE else null
                                )
                            }
                        },
                        onManageVoices = { PhononEngineManager.openPhononApp(context) },
                        onTestVoice = {
                            val enginePkg = if (isActive) PhononEngineManager.PACKAGE else settings.ttsEnginePackage
                            ttsManager.speak(testSample, enginePkg, sliderRate)
                        }
                    )
                    ObsidianPrimaryButton(
                        text = stringResource(R.string.phonon_update),
                        onClick = { PhononEngineManager.download(context) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.phonon_speech_rate),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = String.format(Locale.US, "%.2fx", sliderRate),
                        style = MaterialTheme.typography.bodySmall.ltr(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Slider(
                    value = sliderRate,
                    onValueChange = { sliderRate = it },
                    valueRange = 0.5f..2.0f,
                    onValueChangeFinished = {
                        scope.launch { settingsRepository.setTtsSpeechRate(sliderRate) }
                    }
                )
            }

            Text(
                text = stringResource(R.string.phonon_silent_mode_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstalledPhononActions(
    isActive: Boolean,
    onToggleUse: (Boolean) -> Unit,
    onManageVoices: () -> Unit,
    onTestVoice: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isActive) {
            Text(
                text = stringResource(R.string.phonon_active),
                style = MaterialTheme.typography.bodySmall,
                color = LocalAppTokens.current.success
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isActive) {
                ObsidianPrimaryButton(
                    text = stringResource(R.string.phonon_use),
                    onClick = { onToggleUse(true) }
                )
            } else {
                ObsidianSecondaryButton(
                    text = stringResource(R.string.phonon_disable),
                    onClick = { onToggleUse(false) }
                )
            }
            ObsidianSecondaryButton(
                text = stringResource(R.string.phonon_manage_voices),
                onClick = onManageVoices
            )
            ObsidianSecondaryButton(
                text = stringResource(R.string.phonon_test_voice),
                onClick = onTestVoice
            )
        }
    }
}

private fun megabytes(bytes: Long): Long = ((bytes + 512 * 1024) / (1024 * 1024)).coerceAtLeast(1L)
