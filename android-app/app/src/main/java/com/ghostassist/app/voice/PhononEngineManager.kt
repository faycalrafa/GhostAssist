package com.ghostassist.app.voice

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import com.ghostassist.app.R
import com.ghostassist.app.data.UpdateRepository
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Published build descriptor for the Phonon Voices companion TTS app (`phonon-engine.json`). */
data class EngineRelease(
    val versionName: String,
    val versionCode: Long,
    val size: Long,
    val sha256: String,
    val downloadUrl: String
)

sealed interface PhononEngineStatus {
    data class NotInstalled(val release: EngineRelease?) : PhononEngineStatus
    data class Installed(val versionName: String) : PhononEngineStatus
    data class UpdateAvailable(val release: EngineRelease) : PhononEngineStatus
    data class Downloading(val progress: Float) : PhononEngineStatus
    data class ReadyToInstall(val file: File) : PhononEngineStatus
    data class Failed(@StringRes val messageRes: Int) : PhononEngineStatus
}

@Serializable
private data class EngineReleaseDto(
    val versionName: String = "",
    val versionCode: Long = 0L,
    val size: Long = 0L,
    val sha256: String = "",
    val apk: String = ""
)

/** Discovers, downloads, verifies, and launches installation for the Phonon Voices TTS engine. */
object PhononEngineManager {
    private const val TAG = "PhononEngineManager"
    const val PACKAGE = "com.novelarrow.phonon"
    const val INFO_URL =
        "https://github.com/faycalrafa/free-novel-reader-tts-android/releases/latest/download/phonon-engine.json"
    private const val CACHE_SUBDIR = "phonon"
    private const val CHECK_INTERVAL_MS = 60 * 60 * 1000L
    private const val USER_AGENT = "GhostAssist-Android"

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow<PhononEngineStatus>(PhononEngineStatus.NotInstalled(null))
    val status: StateFlow<PhononEngineStatus> = _status.asStateFlow()

    @Volatile private var release: EngineRelease? = null
    @Volatile private var checkedAt = 0L
    @Volatile private var downloadedCode = 0L
    private var downloadJob: Job? = null

    fun parseRelease(rawJson: String): EngineRelease? = try {
        val dto = json.decodeFromString(EngineReleaseDto.serializer(), rawJson)
        val versionName = dto.versionName.trim()
        val sha256 = dto.sha256.trim()
        val apk = dto.apk.trim()
        val safeApkName = apk.isNotEmpty() && !apk.contains('/') && !apk.contains('\\') && !apk.contains("..")
        if (versionName.isEmpty() || dto.versionCode <= 0L || dto.size <= 0L || sha256.isEmpty() || !safeApkName) {
            AppLogger.w(TAG, "Phonon release descriptor is incomplete or unsafe")
            null
        } else {
            val downloadUrl = "${INFO_URL.substringBeforeLast('/')}/$apk"
            EngineRelease(versionName, dto.versionCode, dto.size, sha256, downloadUrl)
        }
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Could not parse Phonon release descriptor: ${t.message}", t)
        null
    }

    fun resolve(installedCode: Long?, installedName: String?, release: EngineRelease?): PhononEngineStatus = when {
        installedCode == null -> PhononEngineStatus.NotInstalled(release)
        release != null && release.versionCode > installedCode -> PhononEngineStatus.UpdateAvailable(release)
        else -> PhononEngineStatus.Installed(installedName.orEmpty())
    }

    fun isInstalled(context: Context): Boolean = installedInfo(context) != null

    suspend fun refresh(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        publish(installedInfo(appContext))
        val now = System.currentTimeMillis()
        if (!force && now - checkedAt < CHECK_INTERVAL_MS) return@withContext
        fetchRelease()?.let {
            checkedAt = now
            release = it
            publish(installedInfo(appContext))
        }
    }

    @Synchronized
    fun download(context: Context) {
        if (downloadJob?.isActive == true) return
        val appContext = context.applicationContext
        val previous = downloadJob
        _status.value = PhononEngineStatus.Downloading(0f)
        downloadJob = scope.launch {
            previous?.join()
            try {
                val target = fetchRelease()?.also { release = it }
                if (target == null) {
                    finish(PhononEngineStatus.Failed(R.string.phonon_unavailable))
                    return@launch
                }
                val cacheDir = File(appContext.cacheDir, CACHE_SUBDIR)
                val downloadResult = UpdateRepository.getInstance().downloadApk(
                    downloadUrl = target.downloadUrl,
                    cacheDir = cacheDir
                ) { fraction ->
                    progress(this, fraction)
                }
                val file = downloadResult.getOrElse { err ->
                    AppLogger.e(TAG, "Phonon APK download failed: ${err.message}", err)
                    finish(PhononEngineStatus.Failed(R.string.phonon_download_failed))
                    return@launch
                }
                val actualHash = sha256Of(file)
                if (!actualHash.equals(target.sha256, ignoreCase = true)) {
                    AppLogger.w(TAG, "Phonon APK checksum mismatch (expected=${target.sha256}, actual=$actualHash)")
                    try {
                        if (file.exists() && !file.delete()) {
                            AppLogger.w(TAG, "Failed deleting corrupted Phonon APK")
                        }
                    } catch (t: Throwable) {
                        AppLogger.w(TAG, "Error deleting corrupted Phonon APK: ${t.message}", t)
                    }
                    finish(PhononEngineStatus.Failed(R.string.phonon_checksum_failed))
                    return@launch
                }
                downloadedCode = target.versionCode
                finish(PhononEngineStatus.ReadyToInstall(file))
                withContext(Dispatchers.Main) { install(appContext, file) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Phonon Voices download flow failed: ${t.message}", t)
                finish(PhononEngineStatus.Failed(R.string.phonon_download_failed))
            }
        }
    }

    fun cancel(context: Context) {
        synchronized(this) {
            if (_status.value !is PhononEngineStatus.Downloading) return
            downloadJob?.cancel()
            _status.value = PhononEngineStatus.NotInstalled(release)
        }
        val appContext = context.applicationContext
        scope.launch { publish(installedInfo(appContext)) }
    }

    fun install(context: Context, file: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            }
            val result = UpdateRepository.getInstance().triggerInstall(context, file)
            if (result.isFailure) {
                _status.value = PhononEngineStatus.Failed(R.string.phonon_install_failed)
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Could not start Phonon installer: ${t.message}", t)
            _status.value = PhononEngineStatus.Failed(R.string.phonon_install_failed)
        }
    }

    fun openPhononApp(context: Context): Boolean = try {
        val intent = context.packageManager.getLaunchIntentForPackage(PACKAGE)
        if (intent == null) {
            AppLogger.w(TAG, "Phonon Voices has no launch intent")
            false
        } else {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Could not open Phonon Voices: ${t.message}", t)
        false
    }

    @Synchronized
    private fun publish(info: PackageInfo?) {
        val code = info?.let(::versionCodeOf)
        when (_status.value) {
            is PhononEngineStatus.Downloading -> return
            is PhononEngineStatus.ReadyToInstall -> if (code == null || code < downloadedCode) return
            else -> Unit
        }
        _status.value = resolve(code, info?.versionName, release)
    }

    @Synchronized
    private fun CoroutineScope.finish(state: PhononEngineStatus) {
        ensureActive()
        _status.value = state
    }

    @Synchronized
    private fun progress(job: CoroutineScope, fraction: Float) {
        job.ensureActive()
        _status.value = PhononEngineStatus.Downloading(fraction.coerceIn(0f, 1f))
    }

    private fun installedInfo(context: Context): PackageInfo? = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
    } catch (t: PackageManager.NameNotFoundException) {
        AppLogger.d(TAG, "Phonon Voices is not installed: ${t.message}")
        null
    } catch (t: Throwable) {
        AppLogger.w(TAG, "Failed querying Phonon Voices package: ${t.message}", t)
        null
    }

    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()

    private fun fetchRelease(): EngineRelease? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(INFO_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("User-Agent", USER_AGENT)
            }
            if (connection.responseCode !in 200..299) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            parseRelease(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Could not fetch Phonon release metadata: ${t.message}", t)
            null
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Error disconnecting Phonon metadata connection: ${t.message}", t)
            }
        }
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
