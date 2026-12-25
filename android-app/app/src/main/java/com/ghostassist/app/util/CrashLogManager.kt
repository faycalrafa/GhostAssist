package com.ghostassist.app.util

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Serializable
data class CrashReport(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val crashTimeFormatted: String,
    val crashType: String = "UNCAUGHT_EXCEPTION",
    val exceptionClass: String,
    val message: String,
    val stackTrace: String,
    val threadName: String,
    val deviceModel: String,
    val androidVersion: String,
    val memoryUsageMb: String,
    val activeModelName: String? = null,
    val activeBackend: String? = null,
    val recentLogs: List<String> = emptyList()
)

class CrashLogManager(private val context: Context) {

    private val tag = "CrashLogManager"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val maxCrashReports = 10

    private val crashesDir: File
        get() = File(context.filesDir, "crashes").apply {
            if (!exists()) mkdirs()
        }

    @Synchronized
    fun recordCrash(
        thread: Thread,
        throwable: Throwable,
        crashType: String = "UNCAUGHT_EXCEPTION",
        activeModelName: String? = null,
        activeBackend: String? = null
    ): CrashReport {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stackTrace = sw.toString()

        val now = System.currentTimeMillis()
        val timeFormatted = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(now))

        val recentLogStrings = try {
            AppLogger.logsState.value.takeLast(40).map { item ->
                "[${item.formattedTime}] ${item.level.name.first()}/${item.tag}: ${item.message}"
            }
        } catch (t: Throwable) {
            Log.w(tag, "Failed collecting recent logs for crash report: ${t.message}", t)
            emptyList()
        }

        val report = CrashReport(
            timestamp = now,
            crashTimeFormatted = timeFormatted,
            crashType = crashType,
            exceptionClass = throwable.javaClass.name,
            message = throwable.message ?: "No error message provided",
            stackTrace = stackTrace,
            threadName = thread.name,
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            memoryUsageMb = formatMemoryUsage(),
            activeModelName = activeModelName,
            activeBackend = activeBackend,
            recentLogs = recentLogStrings
        )

        saveCrashReport(report)
        pruneOldReports()
        return report
    }

    @Synchronized
    fun recordSyntheticCrash(
        title: String,
        message: String,
        crashType: String = "NATIVE_CRASH_OR_KILL",
        activeModelName: String? = null,
        activeBackend: String? = null
    ): CrashReport {
        val now = System.currentTimeMillis()
        val timeFormatted = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(now))

        val report = CrashReport(
            timestamp = now,
            crashTimeFormatted = timeFormatted,
            crashType = crashType,
            exceptionClass = title,
            message = message,
            stackTrace = "Synthetic crash captured from native flight recorder:\n$message",
            threadName = "NativeEngineThread",
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            memoryUsageMb = formatMemoryUsage(),
            activeModelName = activeModelName,
            activeBackend = activeBackend,
            recentLogs = emptyList()
        )

        saveCrashReport(report)
        pruneOldReports()
        return report
    }

    private fun formatMemoryUsage(): String {
        val runtime = Runtime.getRuntime()
        val usedMem = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMem = runtime.maxMemory() / (1024 * 1024)
        return "${usedMem}MB / ${maxMem}MB"
    }

    private fun saveCrashReport(report: CrashReport) {
        try {
            val file = File(crashesDir, "crash_${report.timestamp}.json")
            val content = json.encodeToString(report)
            FileOutputStream(file).use { fos ->
                fos.write(content.toByteArray(Charsets.UTF_8))
                fos.flush()
                fos.fd.sync()
            }
            AppLogger.i(tag, "Crash report recorded successfully to: ${file.name}")
        } catch (t: Throwable) {
            Log.e(tag, "Failed to persist crash report to disk: ${t.message}", t)
        }
    }

    @Synchronized
    fun getCrashReports(): List<CrashReport> {
        val reports = mutableListOf<CrashReport>()
        try {
            val files = crashesDir.listFiles { _, name ->
                name.startsWith("crash_") && name.endsWith(".json")
            } ?: return emptyList()

            files.sortedByDescending { it.lastModified() }.forEach { file ->
                try {
                    val content = file.readText()
                    reports.add(json.decodeFromString<CrashReport>(content))
                } catch (t: Throwable) {
                    AppLogger.w(tag, "Failed parsing crash file ${file.name}: ${t.message}", t)
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(tag, "Error listing crash reports: ${t.message}", t)
        }
        return reports
    }

    @Synchronized
    fun clearCrashes() {
        try {
            val files = crashesDir.listFiles { _, name ->
                name.startsWith("crash_") && name.endsWith(".json")
            }
            files?.forEach { it.delete() }
            AppLogger.i(tag, "All stored crash reports cleared.")
        } catch (t: Throwable) {
            AppLogger.e(tag, "Failed clearing crash reports: ${t.message}", t)
        }
    }

    private fun pruneOldReports() {
        try {
            val files = crashesDir.listFiles { _, name ->
                name.startsWith("crash_") && name.endsWith(".json")
            } ?: return
            if (files.size > maxCrashReports) {
                files.sortedBy { it.lastModified() }
                    .take(files.size - maxCrashReports)
                    .forEach { it.delete() }
            }
        } catch (t: Throwable) {
            AppLogger.w(tag, "Failed pruning old crash reports: ${t.message}", t)
        }
    }

    fun formatCrashForExport(report: CrashReport): String = buildString {
        append("=== GhostAssist Crash Report ===\n")
        append("Crash ID: ${report.id}\n")
        append("Time: ${report.crashTimeFormatted}\n")
        append("Crash Type: ${report.crashType}\n")
        append("Exception: ${report.exceptionClass}\n")
        append("Message: ${report.message}\n")
        append("Thread: ${report.threadName}\n")
        append("Device: ${report.deviceModel} (${report.androidVersion})\n")
        append("Memory at Crash: ${report.memoryUsageMb}\n")
        if (!report.activeModelName.isNullOrBlank()) {
            append("Active Model: ${report.activeModelName} (Backend: ${report.activeBackend ?: "Unknown"})\n")
        }
        append("\n--- Stack Trace ---\n")
        append(report.stackTrace)
        if (report.recentLogs.isNotEmpty()) {
            append("\n--- Recent Logs Leading to Crash ---\n")
            report.recentLogs.forEach { append(it).append("\n") }
        }
        append("==============================\n")
    }

    companion object {
        @Volatile
        private var instance: CrashLogManager? = null

        fun getInstance(context: Context): CrashLogManager {
            return instance ?: synchronized(this) {
                instance ?: CrashLogManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
