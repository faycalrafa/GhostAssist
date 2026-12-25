package com.ghostassist.app.llm

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.ghostassist.app.domain.EngineType
import com.ghostassist.app.domain.LocalModelInfo
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Progress metadata for copying external SAF models into `filesDir/models/`.
 */
data class ModelImportProgress(
    val isImporting: Boolean = false,
    val fileName: String = "",
    val bytesCopied: Long = 0L,
    val totalBytes: Long = 0L
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesCopied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages installed local models exclusively inside app internal storage (`filesDir/models/`).
 */
class ModelStorageRepository(private val context: Context) {

    private val TAG = "ModelStorageRepository"
    val internalStorageManager = InternalModelStorageManager(context)

    private val _installedModels = MutableStateFlow<List<LocalModelInfo>>(emptyList())
    val installedModels: StateFlow<List<LocalModelInfo>> = _installedModels.asStateFlow()

    private val _mmprojFiles = MutableStateFlow<List<File>>(emptyList())
    val mmprojFiles: StateFlow<List<File>> = _mmprojFiles.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _importProgress = MutableStateFlow(ModelImportProgress())
    val importProgress: StateFlow<ModelImportProgress> = _importProgress.asStateFlow()

    suspend fun refreshModels(): List<LocalModelInfo> = withContext(Dispatchers.IO) {
        _isScanning.value = true
        try {
            val mmprojs = internalStorageManager.listInternalMmprojFiles()
            _mmprojFiles.value = mmprojs

            val models = internalStorageManager.listInternalModelFiles().map { file ->
                val detected = ModelFileType.detect(file.name)
                val engineType = if (detected == ModelFileType.GGUF) {
                    EngineType.LLAMA_CPP
                } else {
                    EngineType.LITERT_LM
                }
                val vision = engineType == EngineType.LITERT_LM ||
                    file.name.contains("vision", ignoreCase = true)
                LocalModelInfo(
                    name = file.name,
                    filePath = file.absolutePath,
                    engineType = engineType,
                    sizeBytes = file.length(),
                    supportsVision = vision
                )
            }
            _installedModels.value = models
            AppLogger.i(TAG, "Scanned internal storage: ${models.size} models, ${mmprojs.size} mmproj files.")
            models
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed scanning internal models: ${t.message}", t)
            _installedModels.value
        } finally {
            _isScanning.value = false
        }
    }

    suspend fun importSafModel(uri: Uri): LocalModelInfo? = withContext(Dispatchers.IO) {
        try {
            var displayName = "imported_model.litertlm"
            var size = 0L
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIdx != -1) displayName = cursor.getString(nameIdx) ?: displayName
                        if (sizeIdx != -1) size = cursor.getLong(sizeIdx)
                    }
                }
            } catch (t: Throwable) {
                AppLogger.d(TAG, "Querying SAF model metadata failed: ${t.message}")
            }

            val headerBytes = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buf = ByteArray(16)
                    if (stream.read(buf) >= 4) buf else null
                }
            } catch (t: Throwable) {
                AppLogger.d(TAG, "Header read skipped for $uri: ${t.message}")
                null
            }

            val detected = ModelFileType.detect(displayName, headerBytes)
            if (detected == ModelFileType.GGUF && !displayName.endsWith(".gguf", ignoreCase = true)) {
                displayName = "$displayName.gguf"
            } else if (detected == ModelFileType.LITERT_LM && !displayName.endsWith(".litertlm", ignoreCase = true)) {
                displayName = "$displayName.litertlm"
            }

            _importProgress.value = ModelImportProgress(true, displayName, 0L, size)
            val result = internalStorageManager.copyFromUri(uri, displayName) { copied, total ->
                _importProgress.value = ModelImportProgress(
                    isImporting = true,
                    fileName = displayName,
                    bytesCopied = copied,
                    totalBytes = if (total > 0L) total else size
                )
            }
            _importProgress.value = ModelImportProgress(isImporting = false)

            result.fold(
                onSuccess = { destFile ->
                    refreshModels()
                    val engineType = if (detected == ModelFileType.GGUF) {
                        EngineType.LLAMA_CPP
                    } else {
                        EngineType.LITERT_LM
                    }
                    LocalModelInfo(
                        name = destFile.name,
                        filePath = destFile.absolutePath,
                        engineType = engineType,
                        sizeBytes = destFile.length(),
                        supportsVision = engineType == EngineType.LITERT_LM ||
                            destFile.name.contains("vision", ignoreCase = true)
                    )
                },
                onFailure = { err ->
                    AppLogger.e(TAG, "SAF model import failed: ${err.message}", err)
                    null
                }
            )
        } catch (t: Throwable) {
            _importProgress.value = ModelImportProgress(isImporting = false)
            AppLogger.e(TAG, "Exception importing SAF model: ${t.message}", t)
            null
        }
    }

    suspend fun importSafMmproj(uri: Uri): File? = withContext(Dispatchers.IO) {
        try {
            var displayName = "mmproj.gguf"
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (cursor.moveToFirst() && nameIdx != -1) {
                        displayName = cursor.getString(nameIdx) ?: displayName
                    }
                }
            } catch (t: Throwable) {
                AppLogger.d(TAG, "Querying mmproj metadata failed: ${t.message}")
            }
            if (!displayName.startsWith("mmproj", ignoreCase = true)) {
                displayName = "mmproj_$displayName"
            }
            val file = internalStorageManager.copyFromUri(uri, displayName).getOrNull()
            refreshModels()
            file
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Exception importing mmproj: ${t.message}", t)
            null
        }
    }

    fun startDownload(modelId: String, fileName: String, downloadUrl: String, expectedBytes: Long = 0L) {
        if (downloadUrl.isBlank()) {
            AppLogger.e(TAG, "Cannot download model '$fileName': URL is blank.")
            return
        }
        val workData = Data.Builder()
            .putString(DownloadWorker.KEY_MODEL_ID, modelId)
            .putString(DownloadWorker.KEY_MODEL_NAME, fileName)
            .putString(DownloadWorker.KEY_DOWNLOAD_URL, downloadUrl)
            .putLong(DownloadWorker.KEY_TOTAL_BYTES, expectedBytes)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workData)
            .addTag("model_download")
            .addTag(modelId)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "download_$modelId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelDownload(modelId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("download_$modelId")
    }

    fun observeDownload(modelId: String): Flow<WorkInfo?> =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow("download_$modelId")
            .map { it.firstOrNull() }

    suspend fun deleteModel(fileName: String): Boolean = withContext(Dispatchers.IO) {
        val deleted = internalStorageManager.deleteInternalModel(fileName)
        refreshModels()
        deleted
    }

    companion object {
        @Volatile
        private var instance: ModelStorageRepository? = null

        fun getInstance(context: Context): ModelStorageRepository =
            instance ?: synchronized(this) {
                instance ?: ModelStorageRepository(context.applicationContext).also { instance = it }
            }
    }
}
