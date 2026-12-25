package com.ghostassist.app.util

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel {
    DEBUG, INFO, WARN, ERROR
}

data class LogItem(
    val id: Long = System.nanoTime(),
    val timestamp: Long = System.currentTimeMillis(),
    val level: LogLevel,
    val tag: String,
    val message: String,
    val stackTrace: String? = null
) {
    val formattedTime: String
        get() = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestamp))
}

object AppLogger {
    private const val TAG = "AppLogger"
    private const val MAX_LOGS = 1000
    private const val MAX_LOG_FILE_SIZE = 1024 * 1024L // 1 MB cap
    private val idCounter = AtomicLong(0)
    private val logs = mutableListOf<LogItem>()
    private val _logsState = MutableStateFlow<List<LogItem>>(emptyList())
    val logsState: StateFlow<List<LogItem>> = _logsState.asStateFlow()

    @Volatile
    private var logFile: File? = null
    private val diskExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "AppLogger-DiskWriter").apply { isDaemon = true }
    }

    /**
     * Initializes disk-buffered logging so logs survive app exits and crashes.
     */
    fun init(context: Context) {
        try {
            val logsDir = File(context.filesDir, "logs").apply {
                if (!exists()) mkdirs()
            }
            val file = File(logsDir, "app_logs.log")
            logFile = file

            if (file.exists() && file.length() > 0) {
                try {
                    val lines = file.readLines().takeLast(100)
                    val restoredItems = mutableListOf<LogItem>()
                    val now = System.currentTimeMillis()
                    for (line in lines) {
                        if (line.isBlank()) continue
                        restoredItems.add(
                            LogItem(
                                id = idCounter.incrementAndGet(),
                                timestamp = now,
                                level = parseLineLevel(line),
                                tag = "SavedLog",
                                message = line
                            )
                        )
                    }
                    synchronized(this) {
                        logs.addAll(restoredItems)
                        _logsState.value = logs.toList()
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed reading previous logs from disk: ${t.message}", t)
                }
            }
            i(TAG, "Persistent disk logger initialized: ${file.absolutePath}")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed initializing persistent logger: ${t.message}", t)
        }
    }

    private fun parseLineLevel(line: String): LogLevel = when {
        line.contains(" E/") || line.contains(" E ") -> LogLevel.ERROR
        line.contains(" W/") || line.contains(" W ") -> LogLevel.WARN
        line.contains(" I/") || line.contains(" I ") -> LogLevel.INFO
        else -> LogLevel.DEBUG
    }

    @Synchronized
    private fun addLog(level: LogLevel, tag: String, message: String, throwable: Throwable? = null) {
        val stackTrace = throwable?.let {
            val sw = StringWriter()
            it.printStackTrace(PrintWriter(sw))
            sw.toString()
        }
        val threadName = Thread.currentThread().name
        val enrichedMessage = if (threadName != "main") "[$threadName] $message" else message

        val item = LogItem(
            id = idCounter.incrementAndGet(),
            level = level,
            tag = tag,
            message = enrichedMessage,
            stackTrace = stackTrace
        )
        logs.add(item)
        if (logs.size > MAX_LOGS) {
            logs.removeAt(0)
        }
        _logsState.value = logs.toList()

        val currentFile = logFile ?: return
        diskExecutor.execute {
            try {
                if (currentFile.exists() && currentFile.length() > MAX_LOG_FILE_SIZE) {
                    val backup = File(currentFile.parentFile, "app_logs.1.log")
                    if (backup.exists()) backup.delete()
                    currentFile.renameTo(backup)
                }
                val line = buildString {
                    append("[${item.formattedTime}] ${item.level.name.first()}/${item.tag}: ${item.message}\n")
                    if (!item.stackTrace.isNullOrBlank()) {
                        append(item.stackTrace).append("\n")
                    }
                }
                FileOutputStream(currentFile, true).use { fos ->
                    fos.write(line.toByteArray(Charsets.UTF_8))
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed appending log to disk: ${t.message}", t)
            }
        }
    }

    fun d(tag: String, message: String, throwable: Throwable? = null) {
        Log.d(tag, message, throwable)
        addLog(LogLevel.DEBUG, tag, message, throwable)
    }

    fun i(tag: String, message: String) {
        Log.i(tag, message)
        addLog(LogLevel.INFO, tag, message)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        Log.w(tag, message, throwable)
        addLog(LogLevel.WARN, tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        Log.e(tag, message, throwable)
        addLog(LogLevel.ERROR, tag, message, throwable)
    }

    @Synchronized
    fun clear() {
        logs.clear()
        _logsState.value = emptyList()
    }

    /**
     * Dumps the device system logcat entries for the current app PID.
     */
    suspend fun dumpSystemLogcat(): Int = withContext(Dispatchers.IO) {
        var addedCount = 0
        try {
            val pid = Process.myPid().toString()
            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "--pid=$pid"))
            val lines = BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
            process.destroy()

            val now = System.currentTimeMillis()
            val newItems = lines.takeLast(300)
                .filter { it.isNotBlank() }
                .map { line ->
                    addedCount++
                    LogItem(
                        id = idCounter.incrementAndGet(),
                        timestamp = now,
                        level = parseLineLevel(line),
                        tag = "SystemLogcat",
                        message = line
                    )
                }

            synchronized(this@AppLogger) {
                logs.addAll(newItems)
                while (logs.size > MAX_LOGS) {
                    logs.removeAt(0)
                }
                _logsState.value = logs.toList()
            }
            i(TAG, "Dumped $addedCount system logcat lines for PID $pid")
        } catch (t: Throwable) {
            e(TAG, "Failed to dump system logcat: ${t.message}", t)
        }
        addedCount
    }

    fun formatForExport(versionName: String): String {
        val runtime = Runtime.getRuntime()
        val usedMemMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMemMb = runtime.maxMemory() / (1024 * 1024)

        return buildString {
            append("=== GhostAssist Diagnostic Logs ===\n")
            append("App Version: $versionName\n")
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})\n")
            append("Memory Usage: ${usedMemMb}MB / ${maxMemMb}MB\n")
            append("Export Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}\n")
            append("Total Entries: ${_logsState.value.size}\n")
            append("------------------------------------\n\n")
            _logsState.value.forEach { item ->
                append("[${item.formattedTime}] ${item.level.name.first()}/${item.tag}: ${item.message}\n")
                if (!item.stackTrace.isNullOrBlank()) {
                    append("${item.stackTrace}\n")
                }
            }
        }
    }
}
