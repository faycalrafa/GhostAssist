package com.ghostassist.app.llm

import android.content.Context
import android.os.ParcelFileDescriptor
import com.ghostassist.app.util.AppLogger
import java.io.File

/**
 * File path and descriptor helper for llama.cpp GGUF models located in internal storage.
 */
object LlamaCppFileResolver {
    private const val TAG = "LlamaCppFileResolver"

    fun resolveInternalModelPath(context: Context, modelPath: String?): String? {
        if (modelPath.isNullOrBlank() || modelPath.startsWith("/proc/self/fd/")) {
            return null
        }
        val file = File(modelPath)
        if (!file.exists() || !file.canRead()) {
            AppLogger.w(TAG, "Model file does not exist or is unreadable: $modelPath")
            return null
        }
        val internalRoot = try {
            File(context.filesDir, "models").canonicalPath
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed resolving canonical internal models dir: ${t.message}", t)
            File(context.filesDir, "models").absolutePath
        }
        val canonicalModel = try {
            file.canonicalPath
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed resolving canonical model path: ${t.message}", t)
            file.absolutePath
        }
        if (!canonicalModel.startsWith(internalRoot)) {
            AppLogger.w(TAG, "Rejecting model outside internal storage ($internalRoot): $canonicalModel")
            return null
        }
        return canonicalModel
    }

    fun resolveMmprojPath(context: Context, mmprojPath: String?): String? {
        if (mmprojPath.isNullOrBlank()) return null
        return resolveInternalModelPath(context, mmprojPath)
    }

    fun openDetachedFd(path: String?): Int {
        if (path.isNullOrBlank()) return -1
        return try {
            val file = File(path)
            if (file.exists() && file.canRead()) {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val fd = pfd.detachFd()
                AppLogger.d(TAG, "Opened detached FD $fd from file: $path")
                fd
            } else {
                -1
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed opening detached FD from path $path: ${t.message}", t)
            -1
        }
    }

    fun safelyCloseDetachedFd(fd: Int) {
        if (fd < 0) return
        try {
            val procFd = File("/proc/self/fd/$fd")
            if (!procFd.exists()) {
                AppLogger.d(TAG, "Detached FD $fd already closed by native runtime, skipping close.")
                return
            }
            ParcelFileDescriptor.adoptFd(fd).close()
            AppLogger.d(TAG, "Safely closed detached FD $fd")
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Detached FD $fd already closed or invalid: ${t.message}")
        }
    }

    fun inspectFileHeader(filePath: String): ModelFileType {
        return try {
            val file = File(filePath)
            if (file.exists() && file.canRead()) {
                val buffer = ByteArray(16)
                file.inputStream().use { it.read(buffer) }
                ModelFileType.detect(file.name, buffer)
            } else {
                ModelFileType.detect(filePath)
            }
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Header inspection error for $filePath: ${t.message}", t)
            ModelFileType.detect(filePath)
        }
    }
}
