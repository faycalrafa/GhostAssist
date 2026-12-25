package com.ghostassist.app.llm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Manages GhostAssist's private internal storage directory (`filesDir/models/`).
 * Eliminates direct loading from external Download directories or stale SAF descriptors.
 */
class InternalModelStorageManager(private val context: Context) {

    private val TAG = "InternalModelStorage"

    val modelsDir: File
        get() = File(context.filesDir, "models").apply {
            if (!exists()) mkdirs()
        }

    fun listInternalModelFiles(): List<File> {
        val dir = modelsDir
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles { file ->
            file.isFile && (
                file.name.endsWith(".litertlm", ignoreCase = true) ||
                    (file.name.endsWith(".gguf", ignoreCase = true) &&
                        !file.name.startsWith("mmproj", ignoreCase = true))
                )
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }

    fun listInternalMmprojFiles(): List<File> {
        val dir = modelsDir
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles { file ->
            file.isFile &&
                file.name.startsWith("mmproj", ignoreCase = true) &&
                file.name.endsWith(".gguf", ignoreCase = true)
        }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }

    suspend fun copyFromUri(
        uri: Uri,
        targetFileName: String,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val safeName = sanitizeFileName(targetFileName)
        val destFile = File(modelsDir, safeName)
        val tempFile = File(modelsDir, "$safeName.tmp_${System.currentTimeMillis()}")

        var inputStream: InputStream? = null
        var outputStream: FileOutputStream? = null

        try {
            var totalBytes = -1L
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx != -1) totalBytes = cursor.getLong(sizeIdx)
                    }
                }
            } catch (t: Throwable) {
                AppLogger.d(TAG, "Could not query total size for $uri: ${t.message}")
            }

            inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalStateException("Cannot open input stream for $uri"))
            outputStream = FileOutputStream(tempFile)

            val buffer = ByteArray(256 * 1024)
            var bytesCopied = 0L
            var read: Int

            AppLogger.i(TAG, "Importing model to internal storage: $safeName (expected=$totalBytes bytes)")
            while (inputStream.read(buffer).also { read = it } != -1) {
                outputStream.write(buffer, 0, read)
                bytesCopied += read
                onProgress(bytesCopied, totalBytes)
            }
            outputStream.flush()
            outputStream.fd.sync()

            closeQuietly(outputStream)
            outputStream = null
            closeQuietly(inputStream)
            inputStream = null

            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tempFile.renameTo(destFile)) {
                FileInputStream(tempFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }
                tempFile.delete()
            }

            AppLogger.i(TAG, "Imported ${destFile.name} (${destFile.length()} bytes) to internal storage.")
            Result.success(destFile)
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed importing model to internal storage: ${t.message}", t)
            try {
                if (tempFile.exists()) tempFile.delete()
            } catch (cleanupErr: Throwable) {
                AppLogger.w(TAG, "Failed removing temp model file: ${cleanupErr.message}", cleanupErr)
            }
            Result.failure(t)
        } finally {
            closeQuietly(inputStream)
            closeQuietly(outputStream)
        }
    }

    suspend fun deleteInternalModel(fileName: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val safeName = sanitizeFileName(fileName)
            val file = File(modelsDir, safeName)
            val deleted = if (file.exists()) file.delete() else true
            AppLogger.i(TAG, "Deleted internal model $safeName: success=$deleted")
            deleted
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed deleting internal model $fileName: ${t.message}", t)
            false
        }
    }

    fun hasModel(fileName: String): Boolean = File(modelsDir, sanitizeFileName(fileName)).exists()

    private fun sanitizeFileName(raw: String): String {
        val base = File(raw).name.trim()
        return base.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "model.bin" }
    }

    private fun closeQuietly(stream: java.io.Closeable?) {
        if (stream == null) return
        try {
            stream.close()
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Stream close notice: ${t.message}")
        }
    }
}
