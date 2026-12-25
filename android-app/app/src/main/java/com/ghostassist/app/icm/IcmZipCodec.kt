package com.ghostassist.app.icm

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

sealed class ZipImportResult {
    data class Success(val extractedDir: File, val filesExtracted: Int) : ZipImportResult()
    data class Failure(
        val reason: String,
        val isSecurityViolation: Boolean = false
    ) : ZipImportResult()
}

/**
 * Safe pure-JVM ZIP exporter/importer for ICM factory workspaces.
 *
 * Enforces strict Zip-Slip path traversal protection by validating every entry name
 * and canonical target path, staging extraction into a temporary sibling directory,
 * and applying entry-count / byte-size limits against zip bombs.
 */
class IcmZipCodec(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
    private val maxSingleEntryBytes: Long = DEFAULT_MAX_SINGLE_ENTRY_BYTES
) {

    fun exportDirectory(sourceDir: File, destZip: File): Result<File> {
        if (!sourceDir.exists() || !sourceDir.isDirectory) {
            return Result.failure(IllegalArgumentException("Source directory does not exist: ${sourceDir.path}"))
        }
        return try {
            destZip.parentFile?.let { parent ->
                if (!parent.exists()) parent.mkdirs()
            }
            val tmpZip = File(destZip.parentFile ?: File("."), "${destZip.name}.tmp")
            val sourceCanonical = sourceDir.canonicalFile
            val basePrefix = sourceCanonical.path + File.separator

            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpZip))).use { zos ->
                sourceCanonical.walkTopDown()
                    .filter { it.isFile }
                    .sortedBy { it.path }
                    .forEach { file ->
                        val canonicalPath = file.canonicalPath
                        if (!canonicalPath.startsWith(basePrefix)) {
                            throw SecurityException("Refusing to zip file outside source root: ${file.name}")
                        }
                        val relPath = canonicalPath.removePrefix(basePrefix).replace(File.separatorChar, '/')
                        val entry = ZipEntry(relPath)
                        zos.putNextEntry(entry)
                        FileInputStream(file).use { fis ->
                            fis.copyTo(zos, BUFFER_SIZE)
                        }
                        zos.closeEntry()
                    }
            }

            if (!tmpZip.renameTo(destZip)) {
                if (destZip.exists()) destZip.delete()
                if (!tmpZip.renameTo(destZip)) {
                    tmpZip.copyTo(destZip, overwrite = true)
                    tmpZip.delete()
                }
            }
            Result.success(destZip)
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed exporting ZIP from ${sourceDir.name}: ${t.message}", t)
            Result.failure(t)
        }
    }

    fun importZip(zipFile: File, targetDir: File): ZipImportResult {
        if (!zipFile.exists() || !zipFile.isFile) {
            return ZipImportResult.Failure("ZIP file not found: ${zipFile.path}")
        }

        val stagingParent = targetDir.parentFile ?: File(".")
        if (!stagingParent.exists() && !stagingParent.mkdirs()) {
            return ZipImportResult.Failure("Cannot create staging parent directory: ${stagingParent.path}")
        }
        val stagingDir = File(stagingParent, ".${targetDir.name}-import-${System.nanoTime()}")

        try {
            if (!stagingDir.mkdirs()) {
                return ZipImportResult.Failure("Cannot create staging directory: ${stagingDir.path}")
            }
            val stagingCanonical = stagingDir.canonicalFile
            val stagingPrefix = stagingCanonical.path + File.separator
            var entryCount = 0
            var totalBytes = 0L
            var filesExtracted = 0
            val buffer = ByteArray(BUFFER_SIZE)

            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > maxEntries) {
                        return failAndClean(
                            stagingDir,
                            "ZIP exceeds maximum entry count ($maxEntries)",
                            isSecurityViolation = true
                        )
                    }

                    val validationError = validateEntryName(entry.name)
                    if (validationError != null) {
                        return failAndClean(
                            stagingDir,
                            "Zip-Slip protection rejected entry '${entry.name}': $validationError",
                            isSecurityViolation = true
                        )
                    }

                    val normalizedName = entry.name.replace('\\', '/')
                    val outFile = File(stagingCanonical, normalizedName).canonicalFile
                    if (outFile.path != stagingCanonical.path && !outFile.path.startsWith(stagingPrefix)) {
                        return failAndClean(
                            stagingDir,
                            "Zip-Slip protection blocked traversal outside target: '${entry.name}'",
                            isSecurityViolation = true
                        )
                    }

                    if (entry.isDirectory) {
                        if (!outFile.exists() && !outFile.mkdirs()) {
                            return failAndClean(stagingDir, "Failed creating directory '${normalizedName}'")
                        }
                    } else {
                        outFile.parentFile?.let { parent ->
                            if (!parent.exists() && !parent.mkdirs()) {
                                return failAndClean(stagingDir, "Failed creating parent for '${normalizedName}'")
                            }
                        }
                        var entryBytes = 0L
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val read = zis.read(buffer)
                                if (read <= 0) break
                                entryBytes += read
                                totalBytes += read
                                if (entryBytes > maxSingleEntryBytes) {
                                    return failAndClean(
                                        stagingDir,
                                        "Entry '${entry.name}' exceeds size limit ($maxSingleEntryBytes bytes)",
                                        isSecurityViolation = true
                                    )
                                }
                                if (totalBytes > maxTotalBytes) {
                                    return failAndClean(
                                        stagingDir,
                                        "ZIP exceeds total uncompressed limit ($maxTotalBytes bytes)",
                                        isSecurityViolation = true
                                    )
                                }
                                fos.write(buffer, 0, read)
                            }
                        }
                        filesExtracted++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (targetDir.exists() && !targetDir.deleteRecursively()) {
                return failAndClean(stagingDir, "Failed replacing existing directory: ${targetDir.path}")
            }
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
                stagingDir.deleteRecursively()
            }
            return ZipImportResult.Success(extractedDir = targetDir, filesExtracted = filesExtracted)
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed importing ZIP ${zipFile.name}: ${t.message}", t)
            cleanupDir(stagingDir)
            return ZipImportResult.Failure(
                reason = t.message ?: "Unknown ZIP import error",
                isSecurityViolation = t is SecurityException
            )
        }
    }

    internal fun validateEntryName(rawName: String?): String? {
        if (rawName.isNullOrBlank()) return "blank entry name"
        if (rawName.contains('\u0000')) return "null byte in entry name"
        if (rawName.startsWith("/") || rawName.startsWith("\\")) return "absolute path"
        if (WINDOWS_DRIVE_REGEX.containsMatchIn(rawName)) return "drive prefix"
        val normalized = rawName.replace('\\', '/')
        if (normalized.split('/').any { it == ".." }) return "parent directory traversal"
        return null
    }

    private fun failAndClean(
        stagingDir: File,
        reason: String,
        isSecurityViolation: Boolean = false
    ): ZipImportResult.Failure {
        logIcmWarn(TAG, reason)
        cleanupDir(stagingDir)
        return ZipImportResult.Failure(reason = reason, isSecurityViolation = isSecurityViolation)
    }

    private fun cleanupDir(dir: File) {
        try {
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed cleaning staging directory ${dir.path}: ${t.message}", t)
        }
    }

    companion object {
        private const val TAG = "IcmZipCodec"
        private const val BUFFER_SIZE = 8192
        const val DEFAULT_MAX_ENTRIES = 500
        const val DEFAULT_MAX_TOTAL_BYTES = 25L * 1024L * 1024L
        const val DEFAULT_MAX_SINGLE_ENTRY_BYTES = 5L * 1024L * 1024L
        private val WINDOWS_DRIVE_REGEX = Regex("""^[A-Za-z]:""")
    }
}
