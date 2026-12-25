package com.ghostassist.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ghostassist.app.R
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.util.PermissionUtils

@Composable
fun SetupPermissionsScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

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

    val callPhoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    val contactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { refreshTick++ }

    val accessibilityGranted = remember(refreshTick) { PermissionUtils.isAccessibilityServiceEnabled(context) }
    val overlayGranted = remember(refreshTick) { PermissionUtils.canDrawOverlays(context) }
    val notificationsGranted = remember(refreshTick) { PermissionUtils.hasNotificationPermission(context) }
    val batteryIgnored = remember(refreshTick) { PermissionUtils.isIgnoringBatteryOptimizations(context) }
    val micGranted = remember(refreshTick) { PermissionUtils.hasRecordAudioPermission(context) }
    val callPhoneGranted = remember(refreshTick) { PermissionUtils.hasCallPhonePermission(context) }
    val contactsGranted = remember(refreshTick) { PermissionUtils.hasReadContactsPermission(context) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.perm_title),
            subtitle = stringResource(R.string.perm_subtitle),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                }
            },
            actions = {
                IconButton(onClick = { refreshTick++ }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_refresh))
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
                PermissionCard(
                    title = stringResource(R.string.perm_accessibility_title),
                    description = stringResource(R.string.perm_accessibility_desc),
                    granted = accessibilityGranted,
                    optional = false,
                    actionLabel = stringResource(R.string.action_open_settings),
                    onAction = { PermissionUtils.openAccessibilitySettings(context) }
                )
            }
            item {
                PermissionCard(
                    title = stringResource(R.string.perm_overlay_title),
                    description = stringResource(R.string.perm_overlay_desc),
                    granted = overlayGranted,
                    optional = false,
                    actionLabel = stringResource(R.string.action_open_settings),
                    onAction = { PermissionUtils.requestOverlayPermission(context) }
                )
            }
            item {
                PermissionCard(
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
                PermissionCard(
                    title = stringResource(R.string.perm_battery_title),
                    description = stringResource(R.string.perm_battery_desc),
                    granted = batteryIgnored,
                    optional = false,
                    actionLabel = stringResource(R.string.action_open_settings),
                    onAction = { PermissionUtils.requestIgnoreBatteryOptimizations(context) }
                )
            }
            item {
                PermissionCard(
                    title = stringResource(R.string.perm_mic_title),
                    description = stringResource(R.string.perm_mic_desc),
                    granted = micGranted,
                    optional = true,
                    actionLabel = stringResource(R.string.perm_request_permission),
                    onAction = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                )
            }
            item {
                PermissionCard(
                    title = stringResource(R.string.perm_call_phone_title),
                    description = stringResource(R.string.perm_call_phone_desc),
                    granted = callPhoneGranted,
                    optional = true,
                    actionLabel = stringResource(R.string.perm_request_permission),
                    onAction = { callPhoneLauncher.launch(Manifest.permission.CALL_PHONE) }
                )
            }
            item {
                PermissionCard(
                    title = stringResource(R.string.perm_contacts_title),
                    description = stringResource(R.string.perm_contacts_desc),
                    granted = contactsGranted,
                    optional = true,
                    actionLabel = stringResource(R.string.perm_request_permission),
                    onAction = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionCard(
    title: String,
    description: String,
    granted: Boolean,
    optional: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val tokens = LocalAppTokens.current
    ObsidianCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ObsidianSecondaryButton(text = stringResource(R.string.action_open_settings), onClick = onAction)
                }
            }
        }
    }
}
