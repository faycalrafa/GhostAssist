package com.ghostassist.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ghostassist.app.R
import com.ghostassist.app.companion.GhostVectorCanvas
import com.ghostassist.app.data.UpdateCheckResult
import com.ghostassist.app.data.UpdateRepository
import com.ghostassist.app.domain.GhostMood
import com.ghostassist.app.theme.LocalAppTokens
import com.ghostassist.app.theme.readingColumn
import com.ghostassist.app.ui.common.ObsidianCard
import com.ghostassist.app.ui.common.ObsidianPrimaryButton
import com.ghostassist.app.ui.common.ObsidianSecondaryButton
import com.ghostassist.app.ui.common.ObsidianStatusChip
import com.ghostassist.app.ui.common.ObsidianTopBar
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(
    onOpenDrawer: () -> Unit,
    onOpenChangelog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tokens = LocalAppTokens.current
    val versionName = remember(context) { readAppVersionName(context) }
    val updateRepository = remember { UpdateRepository.getInstance() }

    var isChecking by remember { mutableStateOf(false) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadFraction by remember { mutableFloatStateOf(0f) }
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        ObsidianTopBar(
            title = stringResource(R.string.about_title),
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
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GhostVectorCanvas(
                            mood = GhostMood.CALM,
                            timeSec = 0f,
                            modifier = Modifier.size(72.dp)
                        )
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ObsidianStatusChip(
                                label = stringResource(R.string.about_version, versionName),
                                accentColor = tokens.codeText,
                                isCode = true
                            )
                            ObsidianStatusChip(
                                label = stringResource(R.string.about_repo_label),
                                accentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                isCode = true
                            )
                        }
                        Text(
                            text = stringResource(R.string.about_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            item {
                ObsidianCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ObsidianPrimaryButton(
                                text = if (isChecking) {
                                    stringResource(R.string.state_loading)
                                } else {
                                    stringResource(R.string.about_check_updates)
                                },
                                enabled = !isChecking && !isDownloading,
                                onClick = {
                                    isChecking = true
                                    isError = false
                                    statusText = null
                                    scope.launch {
                                        updateRepository.checkForUpdate(versionName).fold(
                                            onSuccess = { res ->
                                                updateResult = res
                                                statusText = if (res.hasUpdate) {
                                                    context.getString(R.string.about_update_available, res.latestVersion)
                                                } else {
                                                    context.getString(R.string.about_up_to_date)
                                                }
                                                isError = false
                                            },
                                            onFailure = { err ->
                                                AppLogger.w("AboutScreen", "Update check failed: ${err.message}", err)
                                                statusText = context.getString(R.string.about_update_failed)
                                                isError = true
                                            }
                                        )
                                        isChecking = false
                                    }
                                }
                            )
                            ObsidianSecondaryButton(
                                text = stringResource(R.string.about_open_changelog),
                                onClick = onOpenChangelog,
                                leadingIcon = { Icon(Icons.Outlined.History, contentDescription = null) }
                            )
                        }

                        val available = updateResult
                        if (available != null && available.hasUpdate && !available.apkDownloadUrl.isNullOrBlank()) {
                            ObsidianSecondaryButton(
                                text = if (isDownloading) {
                                    stringResource(R.string.about_downloading, (downloadFraction * 100f).roundToInt())
                                } else {
                                    stringResource(R.string.about_download_install)
                                },
                                enabled = !isDownloading,
                                onClick = {
                                    isDownloading = true
                                    downloadFraction = 0f
                                    scope.launch {
                                        updateRepository.downloadApk(
                                            downloadUrl = available.apkDownloadUrl,
                                            cacheDir = context.cacheDir,
                                            onProgress = { downloadFraction = it }
                                        ).fold(
                                            onSuccess = { apk ->
                                                updateRepository.triggerInstall(context, apk).onFailure { installErr ->
                                                    AppLogger.e("AboutScreen", "Install launch failed: ${installErr.message}", installErr)
                                                    statusText = context.getString(R.string.about_install_failed)
                                                    isError = true
                                                }
                                            },
                                            onFailure = { dlErr ->
                                                AppLogger.e("AboutScreen", "APK download failed: ${dlErr.message}", dlErr)
                                                statusText = context.getString(R.string.about_update_failed)
                                                isError = true
                                            }
                                        )
                                        isDownloading = false
                                    }
                                }
                            )
                        }

                        if (!statusText.isNullOrBlank()) {
                            ObsidianStatusChip(
                                label = statusText.orEmpty(),
                                accentColor = when {
                                    isError -> tokens.danger
                                    updateResult?.hasUpdate == true -> tokens.warning
                                    else -> tokens.success
                                },
                                showDot = true
                            )
                        }
                    }
                }
            }
        }
    }
}
