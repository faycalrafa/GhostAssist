package com.ghostassist.app.ui.ghost

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.companion.GhostBrainEvent
import com.ghostassist.app.companion.GhostCompanionBrain
import com.ghostassist.app.companion.GhostDialogueBank
import com.ghostassist.app.companion.GhostThunderEffect
import com.ghostassist.app.companion.GhostVectorCanvas
import com.ghostassist.app.data.CommandRepository
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.appSwitchColors
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianDialog
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSectionHeader
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GhostPlaygroundScreen(
    settingsRepository: SettingsRepository,
    commandRepository: CommandRepository,
    canDrawOverlays: Boolean,
    onOpenPermissions: () -> Unit,
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by settingsRepository.settings.collectAsState()
    val pet = settings.ghostPet
    val viewModel = remember(commandRepository) { GhostPlaygroundViewModel(commandRepository) }
    val commands by viewModel.commands.collectAsState()
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val context = androidx.compose.ui.platform.LocalContext.current
    val dialogueBank = remember(context) { GhostDialogueBank(context) }
    var activeLine by remember { mutableStateOf<String?>(null) }
    val brain = remember { GhostCompanionBrain(320f, 220f, isRtl = isRtl, reducedMotion = pet.reducedMotion) }
    var snapshot by remember { mutableStateOf(brain.step(0f)) }

    LaunchedEffect(pet.reducedMotion, pet.freeRoaming, pet.keyboardPeekEnabled, isRtl) {
        brain.updateSettings(reducedMotion = pet.reducedMotion, freeRoaming = pet.freeRoaming, keyboardPeekEnabled = pet.keyboardPeekEnabled, tucked = false)
        brain.updateViewport(brain.viewportWidth, brain.viewportHeight, isRtl = isRtl)
    }
    LaunchedEffect(Unit) {
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = ns
                snapshot = brain.step(dt)
                for (event in brain.drainEvents()) {
                    if (event is GhostBrainEvent.SpeakKey) activeLine = dialogueBank.forEventKey(event.key)
                }
            }
        }
    }
    fun updatePet(transform: (com.ghostassist.app.domain.GhostPetSettings) -> com.ghostassist.app.domain.GhostPetSettings) {
        scope.launch {
            try {
                settingsRepository.updateGhostPet(transform)
            } catch (t: Throwable) {
                AppLogger.e("GhostPlayground", "Failed updating ghost settings: ${t.message}", t)
            }
        }
    }

    val moods = listOf(
        GhostMood.CALM to R.string.ghost_mood_calm,
        GhostMood.READ to R.string.ghost_mood_read,
        GhostMood.HAPPY to R.string.ghost_mood_happy,
        GhostMood.BOO to R.string.ghost_mood_boo,
        GhostMood.UMBRELLA to R.string.ghost_mood_umbrella,
        GhostMood.POOF to R.string.ghost_mood_poof,
        GhostMood.SLEEP to R.string.ghost_mood_sleep,
        GhostMood.PEEK_KEYBOARD to R.string.ghost_mood_peek,
        GhostMood.WORKING to R.string.ghost_mood_working
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.ghost_title),
            subtitle = stringResource(R.string.ghost_subtitle),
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
                GhostSandboxCard(
                    brain = brain,
                    snapshot = snapshot,
                    sizeScale = pet.sizeScale,
                    reducedMotion = pet.reducedMotion,
                    activeLine = activeLine,
                    onPetTap = {
                        brain.triggerMood(GhostMood.HAPPY)
                    },
                    onDoubleTap = {
                        brain.triggerNextTrick()
                    }
                )
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ObsidianSectionHeader(
                            title = stringResource(R.string.ghost_moods_section),
                            trailing = {
                                ObsidianSecondaryButton(
                                    text = stringResource(R.string.ghost_trigger_trick),
                                    onClick = { brain.triggerNextTrick() }
                                )
                            }
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            moods.forEach { (mood, labelRes) ->
                                val isActive = snapshot.mood == mood
                                if (isActive) {
                                    ObsidianPrimaryButton(
                                        text = stringResource(labelRes),
                                        onClick = { brain.triggerMood(mood) }
                                    )
                                } else {
                                    ObsidianSecondaryButton(
                                        text = stringResource(labelRes),
                                        onClick = { brain.triggerMood(mood) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ObsidianSectionHeader(title = stringResource(R.string.ghost_behavior_section))
                        ToggleRow(
                            title = stringResource(R.string.ghost_toggle_overlay),
                            checked = pet.overlayEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && !canDrawOverlays) {
                                    onOpenPermissions()
                                } else {
                                    updatePet { it.copy(overlayEnabled = enabled, tucked = false) }
                                }
                            }
                        )
                        if (!canDrawOverlays) {
                            Text(
                                text = stringResource(R.string.ghost_overlay_permission_needed),
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalAppTokens.current.warning
                            )
                        }
                        ToggleRow(stringResource(R.string.ghost_toggle_roaming), pet.freeRoaming) { v -> updatePet { it.copy(freeRoaming = v) } }
                        ToggleRow(stringResource(R.string.ghost_toggle_quiet), pet.quietMode) { v -> updatePet { it.copy(quietMode = v) } }
                        ToggleRow(stringResource(R.string.ghost_toggle_keyboard_peek), pet.keyboardPeekEnabled) { v -> updatePet { it.copy(keyboardPeekEnabled = v) } }
                        ToggleRow(stringResource(R.string.ghost_toggle_reduced_motion), pet.reducedMotion) { v -> updatePet { it.copy(reducedMotion = v) } }

                        var sliderValue by remember(pet.sizeScale) { mutableFloatStateOf(pet.sizeScale.coerceIn(0.6f, 1.6f)) }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.ghost_size_label),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = stringResource(R.string.ghost_size_percent, (sliderValue * 100).roundToInt()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Slider(
                                value = sliderValue,
                                onValueChange = { sliderValue = it },
                                onValueChangeFinished = {
                                    updatePet { it.copy(sizeScale = sliderValue.coerceIn(0.6f, 1.6f)) }
                                },
                                valueRange = 0.6f..1.6f
                            )
                        }
                    }
                }
            }

            item {
                ObsidianSectionHeader(
                    title = stringResource(R.string.ghost_commands_section),
                    trailing = {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ObsidianSecondaryButton(
                                text = stringResource(R.string.ghost_reset_commands),
                                onClick = viewModel::resetDefaults
                            )
                            ObsidianPrimaryButton(
                                text = stringResource(R.string.ghost_add_command),
                                onClick = viewModel::openAddCommand,
                                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) }
                            )
                        }
                    }
                )
            }

            if (commands.isEmpty()) {
                item {
                    ObsidianCard {
                        Text(
                            text = stringResource(R.string.ghost_cmd_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(commands, key = { it.id }) { cmd ->
                    CommandCard(
                        command = cmd,
                        onEdit = { viewModel.openEditCommand(cmd) },
                        onDelete = { viewModel.requestDeleteCommand(cmd) }
                    )
                }
            }
        }
    }

    if (uiState.showCommandDialog) {
        CommandEditorDialog(
            initialCommand = uiState.editingCommand,
            externalError = uiState.errorMessage,
            onDismiss = viewModel::dismissCommandDialog,
            onSave = { trigger, label, instruction, guard ->
                viewModel.saveCommand(uiState.editingCommand, trigger, label, instruction, guard)
            }
        )
    }

    uiState.pendingDeleteCommand?.let { pending ->
        ObsidianDialog(
            title = stringResource(R.string.action_delete),
            onDismissRequest = viewModel::dismissDeleteCommand,
            buttons = {
                ObsidianSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = viewModel::dismissDeleteCommand
                )
                ObsidianPrimaryButton(
                    text = stringResource(R.string.action_delete),
                    onClick = viewModel::confirmDeleteCommand
                )
            }
        ) {
            Text(
                text = stringResource(R.string.ghost_cmd_delete_confirm, pending.normalizedTrigger),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun GhostSandboxCard(
    brain: GhostCompanionBrain,
    snapshot: com.ghostassist.app.companion.GhostSnapshot,
    sizeScale: Float,
    reducedMotion: Boolean,
    activeLine: String?,
    onPetTap: () -> Unit,
    onDoubleTap: () -> Unit
) {
    val tokens = LocalAppTokens.current
    val density = LocalDensity.current
    val ghostSizeDp = (64f * sizeScale.coerceIn(0.6f, 1.6f)).dp
    val ghostHalfPx = with(density) { (ghostSizeDp / 2f).toPx() }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.ghost_sandbox_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                ObsidianStatusChip(
                    label = stringResource(R.string.ghost_mood_active_label, snapshot.mood.name),
                    accentColor = tokens.codeText,
                    isCode = true
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, tokens.hairline, MaterialTheme.shapes.small)
            ) {
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }
                LaunchedEffect(widthPx, heightPx, isRtl) {
                    if (widthPx > 1f && heightPx > 1f) {
                        brain.updateViewport(widthPx, heightPx, isRtl = isRtl)
                    }
                }

                GhostThunderEffect(
                    pulseId = snapshot.thunderPulseId,
                    originX = snapshot.thunderOriginX,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.matchParentSize()
                )

                val drawX = (snapshot.x - ghostHalfPx).roundToInt()
                val drawY = (snapshot.y + snapshot.bob - ghostHalfPx).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(drawX, drawY) }
                        .size(ghostSizeDp)
                        .graphicsLayer { rotationZ = snapshot.tiltDeg }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onPetTap() },
                                onDoubleTap = { onDoubleTap() }
                            )
                        }
                        .pointerInput(widthPx, heightPx) {
                            var dragX = snapshot.x
                            var dragY = snapshot.y
                            detectDragGestures(
                                onDragStart = {
                                    dragX = brain.x
                                    dragY = brain.y
                                    brain.onDragStart(dragX, dragY)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragX = (dragX + amount.x).coerceIn(ghostHalfPx, (widthPx - ghostHalfPx).coerceAtLeast(ghostHalfPx))
                                    dragY = (dragY + amount.y).coerceIn(ghostHalfPx, (heightPx - ghostHalfPx).coerceAtLeast(ghostHalfPx))
                                    brain.onDragMove(dragX, dragY)
                                },
                                onDragEnd = { brain.onDragEnd(dragX, dragY) },
                                onDragCancel = { brain.onDragEnd(dragX, dragY) }
                            )
                        }
                ) {
                    GhostVectorCanvas(
                        mood = snapshot.mood,
                        timeSec = snapshot.timeSec,
                        moodElapsedSec = snapshot.moodElapsedSec,
                        waveAmp = snapshot.waveAmp,
                        gazeX = snapshot.gazeX,
                        gazeY = snapshot.gazeY,
                        workProgress = snapshot.workProgress,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (!activeLine.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(8.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, tokens.hairline, MaterialTheme.shapes.small)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = activeLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange, colors = appSwitchColors())
    }
}
