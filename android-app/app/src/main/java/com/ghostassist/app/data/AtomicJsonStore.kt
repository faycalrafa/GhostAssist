package com.ghostassist.app.data

import android.util.AtomicFile
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

/**
 * Thread-safe UTF-8 JSON file store backed by [AtomicFile] with a temp-write + fsync + rename
 * fallback for pure JVM unit tests where Android framework stubs are unavailable.
 */
class AtomicJsonStore(
    val file: File,
    val json: Json = defaultJson
) {
    private val mutex = Mutex()

    suspend fun readTextOrNull(): String? = withContext(Dispatchers.IO) {
        mutex.withLock { readTextLocked() }
    }

    suspend fun writeText(content: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock { writeTextLocked(content) }
    }

    suspend fun <T> readOrDefault(
        serializer: KSerializer<T>,
        defaultValue: () -> T
    ): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val raw = readTextLocked() ?: return@withLock defaultValue()
            try {
                json.decodeFromString(serializer, raw)
            } catch (t: Throwable) {
                logDataError(
                    TAG,
                    "Failed decoding JSON from ${file.name}; using default: ${t.message}",
                    t
                )
                defaultValue()
            }
        }
    }

    suspend fun <T> write(serializer: KSerializer<T>, value: T): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val encoded = try {
                    json.encodeToString(serializer, value)
                } catch (t: Throwable) {
                    logDataError(TAG, "Failed encoding JSON for ${file.name}: ${t.message}", t)
                    return@withLock false
                }
                writeTextLocked(encoded)
            }
        }

    suspend fun delete(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            try {
                if (!file.exists()) return@withLock true
                val deleted = file.delete()
                if (!deleted) {
                    logDataWarn(TAG, "Could not delete ${file.absolutePath}")
                }
                deleted
            } catch (t: Throwable) {
                logDataError(TAG, "Failed deleting ${file.name}: ${t.message}", t)
                false
            }
        }
    }

    private fun readTextLocked(): String? {
        if (!file.exists() || file.length() == 0L) {
            return null
        }

        // Try Android AtomicFile first (handles interrupted writes via backup file).
        try {
            val atomicBytes = AtomicFile(file).readFully()
            if (atomicBytes != null && atomicBytes.isNotEmpty()) {
                return String(atomicBytes, Charsets.UTF_8)
            }
        } catch (t: Throwable) {
            logDataWarn(
                TAG,
                "AtomicFile read failed for ${file.name}, falling back to direct read: ${t.message}",
                t
            )
        }

        return try {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) null else String(bytes, Charsets.UTF_8)
        } catch (t: Throwable) {
            logDataError(TAG, "Direct read failed for ${file.name}: ${t.message}", t)
            null
        }
    }

    private fun writeTextLocked(content: String): Boolean {
        val parent = file.parentFile
        if (parent != null && !parent.exists()) {
            try {
                if (!parent.mkdirs() && !parent.exists()) {
                    logDataError(TAG, "Failed creating directory ${parent.absolutePath}")
                    return false
                }
            } catch (t: Throwable) {
                logDataError(TAG, "Error creating directory ${parent.absolutePath}: ${t.message}", t)
                return false
            }
        }

        val bytes = content.toByteArray(Charsets.UTF_8)

        // Try Android AtomicFile first; on JVM test stubs startWrite() returns null.
        var atomicFile: AtomicFile? = null
        var stream: FileOutputStream? = null
        try {
            atomicFile = AtomicFile(file)
            stream = atomicFile.startWrite()
            if (stream != null) {
                stream.write(bytes)
                stream.flush()
                try {
                    stream.fd?.sync()
                } catch (syncError: Throwable) {
                    logDataWarn(
                        TAG,
                        "fd.sync() failed during AtomicFile write for ${file.name}: ${syncError.message}",
                        syncError
                    )
                }
                atomicFile.finishWrite(stream)
                return true
            }
        } catch (t: Throwable) {
            logDataError(
                TAG,
                "AtomicFile write failed for ${file.name}, falling back to temp rename: ${t.message}",
                t
            )
            if (atomicFile != null && stream != null) {
                try {
                    atomicFile.failWrite(stream)
                } catch (cleanup: Throwable) {
                    logDataError(
                        TAG,
                        "AtomicFile failWrite cleanup failed for ${file.name}: ${cleanup.message}",
                        cleanup
                    )
                }
            }
        }

        return writeViaTempRename(bytes)
    }

    private fun writeViaTempRename(bytes: ByteArray): Boolean {
        val parent = file.parentFile ?: File(".")
        val tmpFile = File(parent, "${file.name}.tmp")
        return try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (syncError: Throwable) {
                    logDataWarn(
                        TAG,
                        "fd.sync() failed for temp file ${tmpFile.name}: ${syncError.message}",
                        syncError
                    )
                }
            }
            if (!tmpFile.renameTo(file)) {
                if (file.exists() && !file.delete()) {
                    logDataWarn(TAG, "Failed removing previous ${file.name} before rename")
                }
                if (!tmpFile.renameTo(file)) {
                    tmpFile.copyTo(file, overwrite = true)
                    if (!tmpFile.delete()) {
                        logDataWarn(TAG, "Failed removing temp file ${tmpFile.name} after copy")
                    }
                }
            }
            true
        } catch (t: Throwable) {
            logDataError(TAG, "Fallback atomic write failed for ${file.name}: ${t.message}", t)
            try {
                if (tmpFile.exists() && !tmpFile.delete()) {
                    logDataWarn(TAG, "Failed cleaning up temp file ${tmpFile.name}")
                }
            } catch (cleanup: Throwable) {
                logDataError(
                    TAG,
                    "Error cleaning up temp file ${tmpFile.name}: ${cleanup.message}",
                    cleanup
                )
            }
            false
        }
    }

    companion object {
        private const val TAG = "AtomicJsonStore"

        val defaultJson: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
            isLenient = true
            coerceInputValues = true
        }
    }
}

internal fun logDataInfo(tag: String, message: String) {
    try {
        AppLogger.i(tag, message)
    } catch (t: Throwable) {
        System.err.println("I/$tag: $message (AppLogger unavailable: ${t.message})")
    }
}

internal fun logDataWarn(tag: String, message: String, throwable: Throwable? = null) {
    try {
        AppLogger.w(tag, message, throwable)
    } catch (t: Throwable) {
        System.err.println("W/$tag: $message (AppLogger unavailable: ${t.message})")
        throwable?.printStackTrace(System.err)
    }
}

internal fun logDataError(tag: String, message: String, throwable: Throwable? = null) {
    try {
        AppLogger.e(tag, message, throwable)
    } catch (t: Throwable) {
        System.err.println("E/$tag: $message (AppLogger unavailable: ${t.message})")
        throwable?.printStackTrace(System.err)
    }
}
