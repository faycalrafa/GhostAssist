package com.ghostassist.app.llm

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.ghostassist.app.MainActivity
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Resumable WorkManager downloader saving `.litertlm` and `.gguf` models directly into
 * private internal storage (`filesDir/models/`).
 */
class DownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    private val TAG = "DownloadWorker"
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val notificationId: Int = params.id.hashCode()

    companion object {
        const val CHANNEL_ID = "ghostassist_model_download"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_MODEL_NAME = "model_name"
        const val KEY_DOWNLOAD_URL = "download_url"
        const val KEY_TOTAL_BYTES = "total_bytes"

        const val KEY_PROGRESS_PERCENT = "progress_percent"
        const val KEY_RECEIVED_BYTES = "received_bytes"
        const val KEY_DOWNLOAD_RATE = "download_rate"
        const val KEY_REMAINING_MS = "remaining_ms"
        const val KEY_ERROR_MESSAGE = "error_message"
        const val KEY_OUTPUT_PATH = "output_path"

        private const val TMP_EXTENSION = "tmp"
        private const val MAX_REDIRECTS = 5
    }

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "GhostAssist Model Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background downloading for on-device AI models."
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelName = inputData.getString(KEY_MODEL_NAME) ?: "AI Model"
        val downloadUrl = inputData.getString(KEY_DOWNLOAD_URL)
        val expectedTotalBytes = inputData.getLong(KEY_TOTAL_BYTES, 0L)

        if (downloadUrl.isNullOrBlank()) {
            AppLogger.e(TAG, "DownloadWorker aborted: blank URL for $modelName")
            return@withContext failure("Download URL not provided.")
        }

        val targetDir = File(applicationContext.filesDir, "models").apply { if (!exists()) mkdirs() }
        val safeName = File(modelName).name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFileName = when {
            safeName.endsWith(".litertlm", ignoreCase = true) -> safeName
            safeName.endsWith(".gguf", ignoreCase = true) -> safeName
            else -> "$safeName.litertlm"
        }
        val finalFile = File(targetDir, targetFileName)
        val tmpFile = File(targetDir, "$targetFileName.$TMP_EXTENSION")

        if (finalFile.exists() && finalFile.length() > 0L &&
            (expectedTotalBytes == 0L || finalFile.length() >= expectedTotalBytes)
        ) {
            AppLogger.i(TAG, "Model already present at ${finalFile.absolutePath}")
            return@withContext Result.success(
                Data.Builder()
                    .putString(KEY_OUTPUT_PATH, finalFile.absolutePath)
                    .putLong(KEY_RECEIVED_BYTES, finalFile.length())
                    .putInt(KEY_PROGRESS_PERCENT, 100)
                    .build()
            )
        }

        var connection: HttpURLConnection? = null
        try {
            setForeground(createForegroundInfo(0, targetFileName, 0L, expectedTotalBytes, 0L, 0L))
            var existingBytes = if (tmpFile.exists()) tmpFile.length() else 0L
            connection = openConnectionFollowingRedirects(downloadUrl, existingBytes)
            var responseCode = connection.responseCode

            if (responseCode == 416) {
                AppLogger.w(TAG, "Range not satisfiable; restarting download for $targetFileName.")
                tmpFile.delete()
                existingBytes = 0L
                connection.disconnect()
                connection = openConnectionFollowingRedirects(downloadUrl, 0L)
                responseCode = connection.responseCode
            }

            val isPartial = responseCode == HttpURLConnection.HTTP_PARTIAL
            if (!isPartial && responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP error $responseCode while downloading $targetFileName")
            }

            val serverLength = connection.contentLengthLong
            val totalBytes = if (serverLength > 0L) {
                if (isPartial) existingBytes + serverLength else serverLength
            } else {
                expectedTotalBytes
            }

            var downloadedBytes = if (isPartial) existingBytes else 0L
            var lastUpdateTs = System.currentTimeMillis()
            var deltaBytes = 0L
            val buffer = ByteArray(32 * 1024)

            connection.inputStream.use { input ->
                FileOutputStream(tmpFile, isPartial && existingBytes > 0L).use { output ->
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        coroutineContext.ensureActive()
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead
                        deltaBytes += bytesRead

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastUpdateTs
                        if (elapsed >= 300L) {
                            val bytesPerSec = (deltaBytes * 1000L) / elapsed.coerceAtLeast(1L)
                            val remainingMs = if (bytesPerSec > 0L && totalBytes > downloadedBytes) {
                                ((totalBytes - downloadedBytes) * 1000L) / bytesPerSec
                            } else {
                                0L
                            }
                            val pct = if (totalBytes > 0L) {
                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            setProgress(
                                Data.Builder()
                                    .putInt(KEY_PROGRESS_PERCENT, pct)
                                    .putLong(KEY_RECEIVED_BYTES, downloadedBytes)
                                    .putLong(KEY_TOTAL_BYTES, totalBytes)
                                    .putLong(KEY_DOWNLOAD_RATE, bytesPerSec)
                                    .putLong(KEY_REMAINING_MS, remainingMs)
                                    .build()
                            )
                            setForeground(
                                createForegroundInfo(pct, targetFileName, downloadedBytes, totalBytes, bytesPerSec, remainingMs)
                            )
                            deltaBytes = 0L
                            lastUpdateTs = now
                        }
                    }
                    output.flush()
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            AppLogger.i(TAG, "Download completed: ${finalFile.absolutePath} (${finalFile.length()} bytes)")
            Result.success(
                Data.Builder()
                    .putString(KEY_OUTPUT_PATH, finalFile.absolutePath)
                    .putLong(KEY_RECEIVED_BYTES, finalFile.length())
                    .putInt(KEY_PROGRESS_PERCENT, 100)
                    .build()
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Download failed for $targetFileName: ${t.message}", t)
            failure(t.message ?: "Unknown download failure")
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                AppLogger.d(TAG, "Disconnect notice: ${t.message}")
            }
        }
    }

    private fun openConnectionFollowingRedirects(rawUrl: String, existingBytes: Long): HttpURLConnection {
        var currentUrl = rawUrl
        var redirects = 0
        while (redirects <= MAX_REDIRECTS) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                if (existingBytes > 0L) {
                    setRequestProperty("Range", "bytes=$existingBytes-")
                    setRequestProperty("Accept-Encoding", "identity")
                }
            }
            conn.connect()
            val code = conn.responseCode
            val isRedirect = code in listOf(
                HttpURLConnection.HTTP_MOVED_PERM,
                HttpURLConnection.HTTP_MOVED_TEMP,
                HttpURLConnection.HTTP_SEE_OTHER,
                307,
                308
            )
            if (!isRedirect) return conn
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (location.isNullOrBlank()) throw IOException("Redirect without Location header from $currentUrl")
            currentUrl = URL(URL(currentUrl), location).toString()
            redirects++
        }
        throw IOException("Exceeded maximum redirects ($MAX_REDIRECTS) for $rawUrl")
    }

    private fun failure(message: String): Result =
        Result.failure(Data.Builder().putString(KEY_ERROR_MESSAGE, message).build())

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val modelName = inputData.getString(KEY_MODEL_NAME) ?: "AI Model"
        return createForegroundInfo(0, modelName, 0L, 0L, 0L, 0L)
    }

    @SuppressLint("PendingIntentMutability")
    private fun createForegroundInfo(
        progress: Int,
        modelName: String,
        receivedBytes: Long,
        totalBytes: Long,
        bytesPerSec: Long,
        remainingMs: Long
    ): ForegroundInfo {
        val speedMb = bytesPerSec / (1024.0 * 1024.0)
        val etaSec = remainingMs / 1000L
        val content = if (totalBytes > 0L) {
            val dlMb = receivedBytes / (1024 * 1024)
            val totMb = totalBytes / (1024 * 1024)
            "$progress% ($dlMb / $totMb MB) • %.1f MB/s • %ds left".format(speedMb, etaSec)
        } else {
            "Downloading..."
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            Intent(applicationContext, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Downloading $modelName")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setProgress(100, progress, totalBytes <= 0L)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }
}
