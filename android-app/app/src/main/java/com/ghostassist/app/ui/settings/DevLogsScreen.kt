package com.ghostassist.app.ui.settings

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.theme.CodeTextStyle
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianSegmentedControl
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.util.AppLogger
import com.ghostassist.app.util.ClipboardHelper
import com.ghostassist.app.util.LogItem
import com.ghostassist.app.util.LogLevel
import kotlinx.coroutines.launch

private enum class LogFilter {
    ALL, INFO, WARN, ERROR
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DevLogsScreen(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logs by AppLogger.logsState.collectAsState()
    var filter by remember { mutableStateOf(LogFilter.ALL) }
    val copiedMsg = stringResource(R.string.logs_copied)
    val filterLabels = mapOf(
        LogFilter.ALL to stringResource(R.string.logs_filter_all),
        LogFilter.INFO to stringResource(R.string.logs_filter_info),
        LogFilter.WARN to stringResource(R.string.logs_filter_warn),
        LogFilter.ERROR to stringResource(R.string.logs_filter_error)
    )

    val filtered = remember(logs, filter) {
        when (filter) {
            LogFilter.ALL -> logs
            LogFilter.INFO -> logs.filter { it.level == LogLevel.INFO }
            LogFilter.WARN -> logs.filter { it.level == LogLevel.WARN || it.level == LogLevel.ERROR }
            LogFilter.ERROR -> logs.filter { it.level == LogLevel.ERROR }
        }.asReversed()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.logs_title),
            subtitle = stringResource(R.string.logs_count, filtered.size),
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = stringResource(R.string.cd_open_menu))
                }
            },
            actions = {
                IconButton(
                    onClick = {
                        val version = readAppVersionName(context)
                        ClipboardHelper.copyText(
                            context = context,
                            text = AppLogger.formatForExport(version),
                            label = "GhostAssist Logs",
                            showToast = true,
                            toastMessage = copiedMsg
                        )
                    }
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.action_copy))
                }
                IconButton(onClick = { AppLogger.clear() }) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.action_clear))
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .readingColumn()
        ) {
            ObsidianSegmentedControl(
                options = listOf(LogFilter.ALL, LogFilter.INFO, LogFilter.WARN, LogFilter.ERROR),
                selectedOption = filter,
                onOptionSelected = { filter = it },
                labelProvider = { filterLabels.getValue(it) },
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
            )

            FlowRow(
                modifier = Modifier.padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ObsidianSecondaryButton(
                    text = stringResource(R.string.logs_dump_logcat),
                    onClick = { scope.launch { AppLogger.dumpSystemLogcat() } }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        ObsidianCard {
                            Text(
                                text = stringResource(R.string.logs_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        LogRowCard(item = item)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogRowCard(item: LogItem) {
    val tokens = LocalAppTokens.current
    var showTrace by remember(item.id) { mutableStateOf(false) }
    val levelColor = when (item.level) {
        LogLevel.ERROR -> tokens.danger
        LogLevel.WARN -> tokens.warning
        LogLevel.INFO -> tokens.codeText
        LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    ObsidianCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    ObsidianStatusChip(label = item.level.name, accentColor = levelColor, isCode = true)
                    Text(
                        text = item.tag,
                        style = CodeTextStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                Text(
                    text = item.formattedTime,
                    style = CodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SelectionContainer {
                Text(
                    text = item.message,
                    style = CodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (!item.stackTrace.isNullOrBlank()) {
                ObsidianSecondaryButton(
                    text = stringResource(
                        if (showTrace) R.string.logs_stacktrace_hide else R.string.logs_stacktrace_show
                    ),
                    onClick = { showTrace = !showTrace }
                )
                if (showTrace) {
                    SelectionContainer {
                        Text(
                            text = item.stackTrace,
                            style = CodeTextStyle,
                            color = tokens.danger
                        )
                    }
                }
            }
        }
    }
}

internal fun readAppVersionName(context: android.content.Context): String {
    return try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName?.takeIf { it.isNotBlank() } ?: "1.0.0"
    } catch (t: Throwable) {
        AppLogger.w("AppVersion", "Failed reading package versionName: ${t.message}", t)
        "1.0.0"
    }
}
