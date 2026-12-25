package com.ghostassist.app.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ghostassist.app.R
import com.ghostassist.app.companion.GhostVectorCanvas
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.util.PermissionUtils

@Composable
fun FirstBootOnboardingScreen(
    initialOverlayEnabled: Boolean,
    onComplete: (enableCompanion: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshTick by remember { mutableIntStateOf(0) }
    var enableCompanion by remember(initialOverlayEnabled) { mutableStateOf(initialOverlayEnabled) }
    var timeSec by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val startNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                timeSec = (now - startNanos) / 1_000_000_000f
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    val accessibilityGranted = remember(refreshTick) { PermissionUtils.isAccessibilityServiceEnabled(context) }
    val overlayGranted = remember(refreshTick) { PermissionUtils.canDrawOverlays(context) }
    val notificationsGranted = remember(refreshTick) { PermissionUtils.hasNotificationPermission(context) }
    val batteryIgnored = remember(refreshTick) { PermissionUtils.isIgnoringBatteryOptimizations(context) }
    val micGranted = remember(refreshTick) { PermissionUtils.hasRecordAudioPermission(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .readingColumn(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        GhostVectorCanvas(
                            mood = GhostMood.HAPPY,
                            timeSec = timeSec,
                            paddedCanvas = true,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.onboarding_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.onboarding_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            item {
                ObsidianCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_enable_companion),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.onboarding_enable_companion_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = enableCompanion,
                            onCheckedChange = { enableCompanion = it }
                        )
                    }
                }
            }

            item {
                OnboardingPermissionCard(
                    title = stringResource(R.string.perm_accessibility_title),
                    description = stringResource(R.string.perm_accessibility_desc),
                    granted = accessibilityGranted,
                    optional = false,
                    actionLabel = stringResource(R.string.action_open_settings),
                    onAction = { PermissionUtils.openAccessibilitySettings(context) }
                )
            }
            item {
                OnboardingPermissionCard(
                    title = stringResource(R.string.perm_overlay_title),
                    description = stringResource(R.string.perm_overlay_desc),
                    granted = overlayGranted,
                    optional = false,
                    actionLabel = stringResource(R.string.action_open_settings),
                    onAction = { PermissionUtils.requestOverlayPermission(context) }
                )
            }
            item {
                OnboardingPermissionCard(
                    title = stringResource(R.string.perm_notifications_title),
                    description = stringResource(R.string.perm_notifications_desc),
                    granted = notificationsGranted,
                    optional = false,
                    actionLabel = stringResource(R.string.perm_request_permission),
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            PermissionUtils.openAppSettings(context)
                        }
                    }
                )
            }
            item {
                OnboardingPermissionCard(
                    title = stringResource(R.string.perm_battery_title),
                    description = stringResource(R.string.perm_battery_desc),
                    granted = batteryIgnored,
                    optional = false,
                    actionLabel = stringResource(R.string.action_open_settings),
                    onAction = { PermissionUtils.requestIgnoreBatteryOptimizations(context) }
                )
            }
            item {
                OnboardingPermissionCard(
                    title = stringResource(R.string.perm_mic_title),
                    description = stringResource(R.string.perm_mic_desc),
                    granted = micGranted,
                    optional = true,
                    actionLabel = stringResource(R.string.perm_request_permission),
                    onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .readingColumn(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ObsidianSecondaryButton(
                text = stringResource(R.string.onboarding_skip),
                onClick = { onComplete(enableCompanion) },
                modifier = Modifier.weight(1f)
            )
            ObsidianPrimaryButton(
                text = stringResource(R.string.onboarding_continue),
                onClick = { onComplete(enableCompanion) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingPermissionCard(
    title: String,
    description: String,
    granted: Boolean,
    optional: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val tokens = LocalAppTokens.current
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                ObsidianStatusChip(
                    label = stringResource(if (granted) R.string.state_granted else R.string.state_missing),
                    accentColor = if (granted) tokens.success else if (optional) MaterialTheme.colorScheme.onSurfaceVariant else tokens.warning,
                    showDot = true
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ObsidianStatusChip(
                    label = stringResource(if (optional) R.string.perm_optional_badge else R.string.perm_required_badge),
                    accentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!granted) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianPrimaryButton(text = actionLabel, onClick = onAction)
                }
            }
        }
    }
}
