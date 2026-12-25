package com.ghostassist.app.companion.overlay

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.ghostassist.app.R
import com.ghostassist.app.util.AppLogger
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder

/**
 * Launches Google Lens visual search by sharing the cropped lasso JPEG through
 * [FileProvider], falling back to Google web search when no crop is available
 * or image sharing fails.
 */
object CircleSearchLensLauncher {

    private const val TAG = "CircleSearchLens"
    const val CROP_FILE_NAME = "circle_search_crop.jpg"

    private val TARGET_PACKAGES = listOf(
        "com.google.ar.lens",
        "com.google.android.googlequicksearchbox"
    )

    /** Pure JVM-testable helper building an encoded Google web search fallback URL. */
    fun buildGoogleWebSearchUrl(text: String): String {
        val query = text.trim().ifBlank { "search" }
        return "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
    }

    /**
     * Shares [croppedJpegBytes] to Google Lens / Google App (or system chooser).
     * Falls back to a Google web search URL using [fallbackText] if empty or on error.
     */
    fun launch(context: Context, croppedJpegBytes: ByteArray?, fallbackText: String) {
        if (croppedJpegBytes != null && croppedJpegBytes.isNotEmpty()) {
            try {
                val cropFile = writeCropAtomically(context.cacheDir, croppedJpegBytes)
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    cropFile
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(CROP_FILE_NAME, uri)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
                    )
                }
                val pm = context.packageManager
                val targetPkg = TARGET_PACKAGES.firstOrNull { pkg ->
                    val probe = Intent(shareIntent).setPackage(pkg)
                    probe.resolveActivity(pm) != null
                }
                if (targetPkg != null) {
                    shareIntent.setPackage(targetPkg)
                    context.startActivity(shareIntent)
                    AppLogger.i(TAG, "Launched visual search via $targetPkg")
                } else {
                    val chooser = Intent.createChooser(
                        shareIntent,
                        context.getString(R.string.circle_action_lens)
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(chooser)
                    AppLogger.i(TAG, "Launched visual search via chooser")
                }
                return
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Lens share failed, falling back to web search: ${t.message}", t)
            }
        }
        launchWebFallback(context, fallbackText)
    }

    private fun writeCropAtomically(cacheDir: File, bytes: ByteArray): File {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val target = File(cacheDir, CROP_FILE_NAME)
        val tmp = File(cacheDir, "$CROP_FILE_NAME.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            tmp.delete()
        }
        return target
    }

    private fun launchWebFallback(context: Context, fallbackText: String) {
        try {
            val url = buildGoogleWebSearchUrl(fallbackText)
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Fallback web search failed: ${t.message}", t)
        }
    }
}
