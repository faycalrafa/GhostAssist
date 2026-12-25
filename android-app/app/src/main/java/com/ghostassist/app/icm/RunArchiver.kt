package com.ghostassist.app.icm

import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.domain.ArchivedRunEntry
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.sanitizeSlug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Enforces the One-Active-Run invariant per ICM factory and archives completed `pass` runs
 * into `_archive/runs/YYYY-MM-DD-<run-slug>/` while cleaning `specs/<stage>/output/` (keeping `.gitkeep`).
 */
class RunArchiver(private val workspaceStore: IcmWorkspaceStore) {

    private val mutex = Mutex()

    suspend fun getActiveRun(factorySlug: String): IcmRun? =
        workspaceStore.readActiveRun(factorySlug)

    suspend fun startRun(
        factory: IcmFactory,
        requestText: String,
        gatePolicy: GatePolicy = GatePolicy.HUMAN_APPROVAL,
        runSlug: String? = null,
        runId: String? = null
    ): Result<IcmRun> = mutex.withLock {
        val safeFactorySlug = factory.safeSlug
        val existing = workspaceStore.readActiveRun(safeFactorySlug)
        if (existing != null && existing.status in IcmWorkspaceStore.ACTIVE_RUN_STATUSES) {
            return@withLock Result.failure(
                IllegalStateException(
                    "Factory '$safeFactorySlug' already has an active run '${existing.runSlug}' (${existing.status})"
                )
            )
        }

        val now = System.currentTimeMillis()
        val slugSource = runSlug?.takeIf { it.isNotBlank() } ?: requestText.take(48)
        val safeRunSlug = sanitizeSlug(slugSource, fallback = "run")
        val run = IcmRun(
            runId = runId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            runSlug = safeRunSlug,
            factorySlug = safeFactorySlug,
            requestText = requestText,
            gatePolicy = gatePolicy,
            status = RunStatus.PENDING,
            currentStageIndex = 0,
            currentSliceIndex = null,
            totalSlices = 0,
            statusMessage = "Run created",
            startedAtMs = now,
            updatedAtMs = now
        )

        val ok = workspaceStore.writeActiveRun(run)
        if (!ok) {
            return@withLock Result.failure(
                IllegalStateException("Failed persisting active run for '$safeFactorySlug'")
            )
        }
        Result.success(run)
    }

    suspend fun updateRun(run: IcmRun): Result<IcmRun> = mutex.withLock {
        val updated = run.copy(updatedAtMs = System.currentTimeMillis())
        val ok = workspaceStore.writeActiveRun(updated)
        if (!ok) {
            return@withLock Result.failure(
                IllegalStateException("Failed updating run '${run.runSlug}'")
            )
        }
        Result.success(updated)
    }

    suspend fun clearNonActiveRun(factorySlug: String): Result<Unit> = mutex.withLock {
        val safeSlug = sanitizeSlug(factorySlug)
        val existing = workspaceStore.readActiveRun(safeSlug) ?: return@withLock Result.success(Unit)
        if (existing.status in IcmWorkspaceStore.ACTIVE_RUN_STATUSES) {
            return@withLock Result.failure(
                IllegalStateException("Cannot clear active run '${existing.runSlug}' (${existing.status})")
            )
        }
        val ok = workspaceStore.clearActiveRun(safeSlug)
        if (!ok) {
            Result.failure(IllegalStateException("Failed clearing run metadata for '$safeSlug'"))
        } else {
            Result.success(Unit)
        }
    }

    suspend fun archiveCompletedRun(
        factory: IcmFactory,
        run: IcmRun,
        summary: String = "",
        dateStamp: String? = null
    ): Result<ArchivedRunEntry> = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (run.status != RunStatus.PASSED) {
                return@withContext Result.failure(
                    IllegalStateException("Only PASSED runs can be archived (got ${run.status})")
                )
            }

            val safeFactorySlug = factory.safeSlug
            val date = dateStamp?.takeIf { it.isNotBlank() } ?: formatTodayDate()
            val safeRunSlug = sanitizeSlug(run.runSlug, fallback = "run")
            val archiveRunsDir = workspaceStore.archiveRunsDir(safeFactorySlug)
            if (!workspaceStore.ensureDir(archiveRunsDir)) {
                return@withContext Result.failure(
                    IllegalStateException("Cannot create archive directory: ${archiveRunsDir.path}")
                )
            }

            val folderName = nextArchiveFolderName(archiveRunsDir, "$date-$safeRunSlug")
            val archiveDir = File(archiveRunsDir, folderName)
            val relativeArchiveDir =
                "${IcmWorkspaceStore.ARCHIVE_DIR_NAME}/${IcmWorkspaceStore.RUNS_DIR_NAME}/$folderName"

            if (!workspaceStore.ensureDir(archiveDir)) {
                return@withContext Result.failure(
                    IllegalStateException("Cannot create run archive folder: ${archiveDir.path}")
                )
            }

            try {
                moveStageOutputsToArchive(factory, archiveDir)
                archiveAuditLogIfPresent(safeFactorySlug, archiveDir)

                val archivedRun = run.copy(
                    status = RunStatus.ARCHIVED,
                    archivedPath = relativeArchiveDir,
                    updatedAtMs = System.currentTimeMillis()
                )
                AtomicJsonStore(File(archiveDir, ARCHIVED_RUN_JSON)).write(IcmRun.serializer(), archivedRun)

                val effectiveSummary = summary.trim().ifBlank {
                    run.statusMessage.trim().ifBlank { "Completed successfully" }
                }
                val entry = ArchivedRunEntry(
                    date = date,
                    runSlug = safeRunSlug,
                    factorySlug = safeFactorySlug,
                    summary = effectiveSummary,
                    relativeArchiveDir = relativeArchiveDir
                )

                val indexFile = workspaceStore.archiveIndexFile(safeFactorySlug)
                val existingIndex = AtomicJsonStore(indexFile).readTextOrNull().orEmpty()
                val updatedIndex = IcmMarkdownCodec.appendArchiveIndexEntry(
                    existingMarkdown = existingIndex,
                    entry = entry,
                    factoryName = factory.name
                )
                if (!workspaceStore.writeAbsoluteAtomic(indexFile, updatedIndex)) {
                    return@withContext Result.failure(
                        IllegalStateException("Failed updating archive INDEX.md")
                    )
                }

                workspaceStore.clearActiveRun(safeFactorySlug)
                Result.success(entry)
            } catch (t: Throwable) {
                logIcmError(TAG, "Failed archiving run '$safeRunSlug': ${t.message}", t)
                Result.failure(t)
            }
        }
    }

    suspend fun listArchivedRuns(factorySlug: String): List<ArchivedRunEntry> =
        withContext(Dispatchers.IO) {
            val indexFile = workspaceStore.archiveIndexFile(factorySlug)
            val content = AtomicJsonStore(indexFile).readTextOrNull() ?: return@withContext emptyList()
            IcmMarkdownCodec.parseArchiveIndex(content)
        }

    private suspend fun moveStageOutputsToArchive(factory: IcmFactory, archiveDir: File) {
        val stagesRoot = File(archiveDir, STAGES_DIR_NAME)
        for (stage in factory.stages.sortedBy { it.order }) {
            val outDir = workspaceStore.stageOutputDir(factory.safeSlug, stage)
            if (!outDir.exists() || !outDir.isDirectory) continue

            val files = outDir.listFiles().orEmpty()
                .filter { it.name != IcmWorkspaceStore.GITKEEP_NAME }

            if (files.isNotEmpty()) {
                val stageArchiveDir = File(stagesRoot, stage.folderName)
                workspaceStore.ensureDir(stageArchiveDir)
                for (file in files) {
                    val dest = File(stageArchiveDir, file.name)
                    moveEntry(file, dest)
                }
            }

            val gitkeep = File(outDir, IcmWorkspaceStore.GITKEEP_NAME)
            if (!gitkeep.exists()) {
                workspaceStore.writeAbsoluteAtomic(gitkeep, "")
            }
        }
    }

    private fun archiveAuditLogIfPresent(factorySlug: String, archiveDir: File) {
        val auditFile = File(workspaceStore.specsDir(factorySlug), AUDIT_JSON_NAME)
        if (auditFile.exists() && auditFile.isFile) {
            moveEntry(auditFile, File(archiveDir, AUDIT_JSON_NAME))
        }
    }

    private fun moveEntry(source: File, dest: File) {
        dest.parentFile?.let { if (!it.exists()) it.mkdirs() }
        if (dest.exists()) dest.deleteRecursively()
        if (!source.renameTo(dest)) {
            if (source.isDirectory) {
                source.copyRecursively(dest, overwrite = true)
            } else {
                source.copyTo(dest, overwrite = true)
            }
            if (!source.deleteRecursively()) {
                logIcmWarn(TAG, "Failed removing source after copy: ${source.path}")
            }
        }
    }

    private fun nextArchiveFolderName(archiveRunsDir: File, baseName: String): String {
        if (!File(archiveRunsDir, baseName).exists()) return baseName
        var suffix = 2
        while (File(archiveRunsDir, "$baseName-$suffix").exists()) {
            suffix++
        }
        return "$baseName-$suffix"
    }

    private fun formatTodayDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    companion object {
        private const val TAG = "RunArchiver"
        private const val STAGES_DIR_NAME = "stages"
        private const val ARCHIVED_RUN_JSON = "run.json"
        private const val AUDIT_JSON_NAME = "audit.json"
    }
}
