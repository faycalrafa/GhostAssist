package com.ghostassist.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class ReleaseAsset(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val size: Long = 0L
)

@Serializable
data class GitHubRelease(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url")
    val htmlUrl: String = "",
    val assets: List<ReleaseAsset> = emptyList()
)

@Serializable
data class UpdateCheckResult(
    val hasUpdate: Boolean,
    val currentVersion: String,
    val latestVersion: String,
    val releaseName: String,
    val changelog: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long = 0L
)

/**
 * Checks GitHub releases for `faycalrafa/GhostAssist`, downloads the APK into cache storage,
 * and launches the system installer safely via [FileProvider].
 */
class UpdateRepository(
    private val latestReleaseUrl: String = LATEST_RELEASE_URL,
    private val json: Json = AtomicJsonStore.defaultJson
) {
    suspend fun checkForUpdate(currentVersion: String): Result<UpdateCheckResult> =
        withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(latestReleaseUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = METADATA_READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                val status = connection.responseCode
                if (status !in 200..299) {
                    val errorBody = try {
                        connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    } catch (readErr: Throwable) {
                        logDataWarn(TAG, "Unable to read error stream: ${readErr.message}", readErr)
                        null
                    }
                    val message = "GitHub release check failed (HTTP $status)" +
                        (if (!errorBody.isNullOrBlank()) ": ${errorBody.take(180)}" else "")
                    logDataWarn(TAG, message)
                    return@withContext Result.failure(IllegalStateException(message))
                }

                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val release = json.decodeFromString(GitHubRelease.serializer(), body)
                val latestVersion = release.tagName.trim().removePrefix("v").removePrefix("V")
                val apkAsset = release.assets.firstOrNull { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true) &&
                        asset.browserDownloadUrl.isNotBlank()
                }
                val hasUpdate = latestVersion.isNotBlank() &&
                    isVersionNewer(latestVersion, currentVersion)

                Result.success(
                    UpdateCheckResult(
                        hasUpdate = hasUpdate,
                        currentVersion = currentVersion,
                        latestVersion = latestVersion.ifBlank { release.tagName },
                        releaseName = release.name.ifBlank { release.tagName },
                        changelog = release.body,
                        releaseUrl = release.htmlUrl,
                        apkDownloadUrl = apkAsset?.browserDownloadUrl,
                        apkSizeBytes = apkAsset?.size ?: 0L
                    )
                )
            } catch (t: Throwable) {
                logDataError(TAG, "Failed checking GitHub release: ${t.message}", t)
                Result.failure(t)
            } finally {
                try {
                    connection?.disconnect()
                } catch (t: Throwable) {
                    logDataWarn(TAG, "Error disconnecting release check connection: ${t.message}", t)
                }
            }
        }

    suspend fun downloadApk(
        downloadUrl: String,
        cacheDir: File,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        val targetFile = File(cacheDir, APK_FILE_NAME)
        val tmpFile = File(cacheDir, "$APK_FILE_NAME.tmp")
        try {
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = DOWNLOAD_READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                val message = "APK download failed with HTTP $status"
                logDataError(TAG, message)
                return@withContext Result.failure(IllegalStateException(message))
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: -1L
            var downloadedBytes = 0L
            val buffer = ByteArray(16 * 1024)

            connection.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    output.flush()
                }
            }

            if (!tmpFile.exists() || tmpFile.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("Downloaded APK is empty"))
            }

            if (targetFile.exists() && !targetFile.delete()) {
                logDataWarn(TAG, "Failed removing old cached APK before rename")
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                if (!tmpFile.delete()) {
                    logDataWarn(TAG, "Failed removing temp APK file after copy")
                }
            }

            onProgress(1f)
            logDataInfo(TAG, "Downloaded update APK (${targetFile.length()} bytes) to ${targetFile.absolutePath}")
            Result.success(targetFile)
        } catch (t: Throwable) {
            logDataError(TAG, "APK download failed: ${t.message}", t)
            try {
                if (tmpFile.exists() && !tmpFile.delete()) {
                    logDataWarn(TAG, "Failed cleaning temp APK file after failure")
                }
            } catch (cleanup: Throwable) {
                logDataError(TAG, "Error deleting temp APK file: ${cleanup.message}", cleanup)
            }
            Result.failure(t)
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                logDataWarn(TAG, "Error disconnecting APK download connection: ${t.message}", t)
            }
        }
    }

    /**
     * Launches the Android package installer for a downloaded APK using [FileProvider].
     */
    fun triggerInstall(context: Context, apkFile: File): Result<Unit> {
        return try {
            require(apkFile.exists() && apkFile.length() > 0L) {
                "APK file does not exist or is empty: ${apkFile.absolutePath}"
            }
            val authority = "${context.packageName}.fileprovider"
            val apkUri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            logDataInfo(TAG, "Launched APK installer for ${apkFile.name}")
            Result.success(Unit)
        } catch (t: Throwable) {
            logDataError(TAG, "Failed launching APK installer: ${t.message}", t)
            Result.failure(t)
        }
    }

    companion object {
        private const val TAG = "UpdateRepository"
        const val REPO_OWNER = "faycalrafa"
        const val REPO_NAME = "GhostAssist"
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
        const val APK_FILE_NAME = "update-latest.apk"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val USER_AGENT = "GhostAssist-Android"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val METADATA_READ_TIMEOUT_MS = 15_000
        private const val DOWNLOAD_READ_TIMEOUT_MS = 60_000

        @Volatile
        private var instance: UpdateRepository? = null

        fun getInstance(): UpdateRepository =
            instance ?: synchronized(this) {
                instance ?: UpdateRepository().also { instance = it }
            }

        fun isVersionNewer(latest: String, current: String): Boolean {
            val latestParts = parseVersionParts(latest)
            val currentParts = parseVersionParts(current)
            val maxLen = maxOf(latestParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val l = latestParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (l != c) return l > c
            }
            return false
        }

        private fun parseVersionParts(raw: String): List<Int> {
            val core = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            if (core.isBlank()) return emptyList()
            return core.split('.').map { segment ->
                segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
        }
    }
}
