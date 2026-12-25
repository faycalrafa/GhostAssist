package com.ghostassist.app.ui.selection

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.ghostassist.app.R
import com.ghostassist.app.companion.input.InputIntentResolver
import com.ghostassist.app.companion.overlay.ScreenSummarizeCoordinator
import com.ghostassist.app.data.CommandRepository
import com.ghostassist.app.data.SettingsRepository
import com.ghostassist.app.domain.QuickCommand
import com.ghostassist.app.theme.GhostAssistTheme
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.ClipboardHelper
import kotlinx.coroutines.launch

/**
 * Obsidian modal dialog invoked via Android's native text-selection menu
 * ("Transform with GhostAssist" / `ACTION_PROCESS_TEXT`).
 */
class ProcessTextActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sourceText = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        val isReadOnly = intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) ?: false

        if (sourceText.isBlank()) {
            AppLogger.w(TAG, "ProcessTextActivity opened with empty EXTRA_PROCESS_TEXT")
            finish()
            return
        }

        val settingsRepo = SettingsRepository.getInstance(this)
        val commandRepo = CommandRepository.getInstance(this)
        val coordinator = ScreenSummarizeCoordinator(this)

        lifecycleScope.launch {
            try {
                settingsRepo.load()
                commandRepo.load()
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed loading repos in ProcessTextActivity: ${t.message}", t)
            }
        }

        setContent {
            val settings by settingsRepo.settings.collectAsState()
            val commands by commandRepo.commands.collectAsState()
            GhostAssistTheme(themeMode = settings.themeMode) {
                ProcessTextDialogContent(
                    sourceText = sourceText,
                    isReadOnly = isReadOnly,
                    commands = commands,
                    coordinator = coordinator,
                    onReplace = { transformed ->
                        val resultIntent = Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, transformed)
                        setResult(RESULT_OK, resultIntent)
                        finish()
                    },
                    onCopy = { text ->
                        ClipboardHelper.copyText(
                            this,
                            text,
                            showToast = true,
                            toastMessage = getString(R.string.logs_copied)
                        )
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    companion object {
        private const val TAG = "ProcessTextActivity"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProcessTextDialogContent(
    sourceText: String,
    isReadOnly: Boolean,
    commands: List<QuickCommand>,
    coordinator: ScreenSummarizeCoordinator,
    onReplace: (String) -> Unit,
    onCopy: (String) -> Unit,
    onClose: () -> Unit
) {
    val tokens = LocalAppTokens.current
    val scope = rememberCoroutineScope()
    var customPrompt by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var outputText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun runCommand(command: QuickCommand) {
        isLoading = true
        errorText = null
        outputText = null
        scope.launch {
            val intent = InputIntentResolver.resolve("${command.normalizedTrigger} $sourceText", commands)
            val res = coordinator.executeIntent(intent)
            isLoading = false
            if (res.success) outputText = res.outputText else errorText = res.errorMessage
        }
    }

    fun runCustom() {
        val instruction = customPrompt.trim()
        if (instruction.isEmpty()) return
        isLoading = true
        errorText = null
        outputText = null
        scope.launch {
            val res = coordinator.executeCustomTransform(sourceText, instruction)
            isLoading = false
            if (res.success) outputText = res.outputText else errorText = res.errorMessage
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onClose)
            .padding(horizontal = 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, tokens.hairline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.process_text_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(
                        onClick = onClose,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_close),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, tokens.hairline)
                ) {
                    Text(
                        text = sourceText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (cmd in commands) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = tokens.codeBackground,
                            border = BorderStroke(1.dp, tokens.hairline),
                            modifier = Modifier.clickable(enabled = !isLoading) { runCommand(cmd) }
                        ) {
                            Text(
                                text = cmd.normalizedTrigger,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = tokens.codeText,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = customPrompt,
                        onValueChange = { customPrompt = it },
                        placeholder = { Text(stringResource(R.string.process_text_custom_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { runCustom() },
                        enabled = !isLoading && customPrompt.isNotBlank(),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
                    ) {
                        Text(stringResource(R.string.action_run))
                    }
                }

                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = stringResource(R.string.state_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (!errorText.isNullOrBlank()) {
                    Text(
                        text = errorText.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (!outputText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, tokens.hairline)
                    ) {
                        Text(
                            text = outputText.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!isReadOnly) {
                            Button(
                                onClick = { onReplace(outputText.orEmpty()) },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
                            ) {
                                Text(stringResource(R.string.process_text_replace))
                            }
                        }
                        OutlinedButton(
                            onClick = { onCopy(outputText.orEmpty()) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, tokens.hairline)
                        ) {
                            Text(
                                text = stringResource(R.string.action_copy),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
