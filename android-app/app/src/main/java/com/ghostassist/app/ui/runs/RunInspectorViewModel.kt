package com.ghostassist.app.ui.runs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.domain.ArchivedRunEntry
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.RunArchiver
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

enum class RunInspectorTab {
    ACTIVE,
    ARCHIVE
}

data class StageArtifactGroup(
    val stage: IcmStage,
    val outputFiles: List<String>
)

data class ArtifactViewerState(
    val title: String,
    val relativePath: String,
    val content: String
)

data class ArchiveArtifactBrowserState(
    val entry: ArchivedRunEntry,
    val files: List<String>
)

data class RunInspectorState(
    val selectedTab: RunInspectorTab = RunInspectorTab.ACTIVE,
    val activeRun: IcmRun? = null,
    val activeFactory: IcmFactory? = null,
    val stageArtifacts: List<StageArtifactGroup> = emptyList(),
    val diskAuditRecords: List<SubagentAuditRecord> = emptyList(),
    val archivedRuns: List<ArchivedRunEntry> = emptyList(),
    val artifactViewer: ArtifactViewerState? = null,
    val archiveBrowser: ArchiveArtifactBrowserState? = null,
    val showRejectDialog: Boolean = false,
    val isRefreshing: Boolean = false
)

/**
 * ViewModel backing [RunInspectorScreen]. Holds no Context, Activity, or View references.
 */
class RunInspectorViewModel(
    private val factoryRepository: FactoryRepository,
    private val runArchiver: RunArchiver = RunArchiver(factoryRepository.workspaceStore)
) : ViewModel() {

    private val _state = MutableStateFlow(RunInspectorState())
    val state: StateFlow<RunInspectorState> = _state.asStateFlow()

    private val auditListSerializer = ListSerializer(SubagentAuditRecord.serializer())

    fun selectTab(tab: RunInspectorTab) {
        _state.update { it.copy(selectedTab = tab) }
    }

    fun setRejectDialogVisible(visible: Boolean) {
        _state.update { it.copy(showRejectDialog = visible) }
    }

    fun dismissArtifactViewer() {
        _state.update { it.copy(artifactViewer = null) }
    }

    fun dismissArchiveBrowser() {
        _state.update { it.copy(archiveBrowser = null) }
    }

    fun refresh(preferredFactorySlug: String? = null) {
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            try {
                val factories = factoryRepository.refresh()
                val store = factoryRepository.workspaceStore

                val resolvedPair = withContext(Dispatchers.IO) {
                    val preferred = preferredFactorySlug?.let { slug ->
                        val run = store.readActiveRun(slug)
                        val factory = factories.firstOrNull { it.safeSlug == slug }
                        if (run != null && factory != null) factory to run else null
                    }
                    preferred ?: factories.firstNotNullOfOrNull { factory ->
                        val run = store.readActiveRun(factory.safeSlug)
                        if (run != null) factory to run else null
                    }
                }

                val activeFactory = resolvedPair?.first
                    ?: preferredFactorySlug?.let { slug -> factories.firstOrNull { it.safeSlug == slug } }
                val activeRun = resolvedPair?.second

                val stageGroups = if (activeFactory != null) {
                    withContext(Dispatchers.IO) {
                        activeFactory.stages.sortedBy { it.order }.map { stage ->
                            val outDir = store.stageOutputDir(activeFactory.safeSlug, stage)
                            val files = outDir.listFiles()
                                ?.filter { it.isFile && it.name != ".gitkeep" }
                                ?.sortedBy { it.name.lowercase() }
                                ?.map { "specs/${stage.folderName}/output/${it.name}" }
                                .orEmpty()
                            StageArtifactGroup(stage = stage, outputFiles = files)
                        }
                    }
                } else {
                    emptyList()
                }

                val diskAudits = if (activeFactory != null) {
                    withContext(Dispatchers.IO) { readAuditRecords(activeFactory.safeSlug) }
                } else {
                    emptyList()
                }

                val allArchived = withContext(Dispatchers.IO) {
                    factories.flatMap { factory ->
                        runArchiver.listArchivedRuns(factory.safeSlug)
                    }.sortedByDescending { "${it.date}-${it.runSlug}" }
                }

                _state.update {
                    it.copy(
                        activeRun = activeRun,
                        activeFactory = activeFactory,
                        stageArtifacts = stageGroups,
                        diskAuditRecords = diskAudits,
                        archivedRuns = allArchived,
                        isRefreshing = false
                    )
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed refreshing Run Inspector state: ${t.message}", t)
                _state.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun openActiveArtifact(factorySlug: String, relativePath: String) {
        viewModelScope.launch {
            try {
                val content = factoryRepository.workspaceStore.readFileOrNull(factorySlug, relativePath).orEmpty()
                val title = relativePath.substringAfterLast('/')
                _state.update {
                    it.copy(artifactViewer = ArtifactViewerState(title, relativePath, content))
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed opening active artifact $relativePath: ${t.message}", t)
            }
        }
    }

    fun openArchiveBrowser(entry: ArchivedRunEntry) {
        viewModelScope.launch {
            try {
                val files = withContext(Dispatchers.IO) {
                    val store = factoryRepository.workspaceStore
                    val archiveDir = store.resolveSafeChild(
                        store.factoryDir(entry.factorySlug),
                        entry.relativeArchiveDir
                    ) ?: return@withContext emptyList()
                    if (!archiveDir.exists()) return@withContext emptyList()
                    archiveDir.walkTopDown()
                        .filter { it.isFile }
                        .map { it.relativeTo(archiveDir).invariantSeparatorsPath }
                        .sorted()
                        .toList()
                }
                _state.update {
                    it.copy(archiveBrowser = ArchiveArtifactBrowserState(entry, files))
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed listing archived files for ${entry.runSlug}: ${t.message}", t)
            }
        }
    }

    fun openArchivedArtifact(entry: ArchivedRunEntry, innerRelativePath: String) {
        viewModelScope.launch {
            try {
                val fullRel = "${entry.relativeArchiveDir.trimEnd('/')}/${innerRelativePath.trimStart('/')}"
                val content = factoryRepository.workspaceStore
                    .readFileOrNull(entry.factorySlug, fullRel)
                    .orEmpty()
                _state.update {
                    it.copy(
                        artifactViewer = ArtifactViewerState(
                            title = innerRelativePath.substringAfterLast('/'),
                            relativePath = fullRel,
                            content = content
                        )
                    )
                }
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Failed reading archived artifact $innerRelativePath: ${t.message}", t)
            }
        }
    }

    private suspend fun readAuditRecords(factorySlug: String): List<SubagentAuditRecord> {
        return try {
            val auditFile = File(factoryRepository.workspaceStore.specsDir(factorySlug), AUDIT_FILE_NAME)
            if (!auditFile.exists() || auditFile.length() == 0L) return emptyList()
            AtomicJsonStore(auditFile).readOrDefault(auditListSerializer) { emptyList() }
        } catch (t: Throwable) {
            AppLogger.w(TAG, "Failed reading audit.json for '$factorySlug': ${t.message}", t)
            emptyList()
        }
    }

    companion object {
        private const val TAG = "RunInspectorVM"
        private const val AUDIT_FILE_NAME = "audit.json"
    }
}
