package com.ghostassist.app.icm

import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.IcmTemplate
import com.ghostassist.app.domain.sanitizeSlug
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pure-JVM repository managing ICM factories on disk via [IcmWorkspaceStore] and [IcmZipCodec].
 */
class FactoryRepository(
    val workspaceStore: IcmWorkspaceStore,
    private val zipCodec: IcmZipCodec = IcmZipCodec()
) {
    constructor(rootDir: File) : this(IcmWorkspaceStore(rootDir))

    private val mutex = Mutex()
    private val _factories = MutableStateFlow<List<IcmFactory>>(emptyList())
    val factories: StateFlow<List<IcmFactory>> = _factories.asStateFlow()

    suspend fun initializeIfEmpty(): List<IcmFactory> = mutex.withLock {
        val existing = workspaceStore.listFactories()
        if (existing.isEmpty()) {
            BuiltInFactories.all.forEach { factory ->
                val saved = workspaceStore.saveFactoryWorkspace(factory)
                if (!saved) {
                    logIcmError(TAG, "Failed seeding built-in factory '${factory.safeSlug}'")
                }
            }
            val seeded = workspaceStore.listFactories()
            _factories.value = seeded
            seeded
        } else {
            _factories.value = existing
            existing
        }
    }

    suspend fun refresh(): List<IcmFactory> = mutex.withLock {
        val loaded = workspaceStore.listFactories()
        _factories.value = loaded
        loaded
    }

    suspend fun getFactory(slug: String): IcmFactory? = withContext(Dispatchers.IO) {
        workspaceStore.loadFactory(sanitizeSlug(slug))
    }

    suspend fun findByTrigger(trigger: String): IcmFactory? {
        val normalized = trigger.trim().lowercase()
        if (normalized.isEmpty()) return null
        val list = _factories.value.ifEmpty { refresh() }
        return list.firstOrNull {
            it.effectiveTrigger == normalized || ":icm:${it.safeSlug}" == normalized
        }
    }

    suspend fun saveFactory(factory: IcmFactory): Result<IcmFactory> = mutex.withLock {
        val safeSlug = factory.safeSlug
        val normalized = factory.copy(
            slug = safeSlug,
            stages = factory.stages
                .sortedBy { it.order }
                .mapIndexed { idx, stage -> stage.copy(order = idx + 1) },
            rules = factory.rules
                .sortedBy { it.order }
                .mapIndexed { idx, rule -> rule.copy(order = idx) },
            updatedAtMs = System.currentTimeMillis()
        )
        val ok = workspaceStore.saveFactoryWorkspace(normalized)
        if (!ok) {
            return@withLock Result.failure(IllegalStateException("Failed writing factory '$safeSlug'"))
        }
        _factories.value = workspaceStore.listFactories()
        Result.success(normalized)
    }

    suspend fun cloneFactory(
        sourceSlug: String,
        newName: String,
        newSlug: String? = null
    ): Result<IcmFactory> = mutex.withLock {
        val source = workspaceStore.loadFactory(sanitizeSlug(sourceSlug))
            ?: return@withLock Result.failure(NoSuchElementException("Factory not found: $sourceSlug"))

        val baseSlug = sanitizeSlug(newSlug ?: newName, fallback = "${source.safeSlug}-copy")
        val uniqueSlug = nextAvailableSlug(baseSlug)
        val cloned = source.copy(
            slug = uniqueSlug,
            name = newName.trim().ifBlank { "${source.name} Copy" },
            triggerCommand = ":icm:$uniqueSlug",
            builtIn = false,
            updatedAtMs = System.currentTimeMillis()
        )
        val ok = workspaceStore.saveFactoryWorkspace(cloned)
        if (!ok) {
            return@withLock Result.failure(IllegalStateException("Failed cloning factory to '$uniqueSlug'"))
        }
        _factories.value = workspaceStore.listFactories()
        Result.success(cloned)
    }

    suspend fun deleteFactory(slug: String): Result<Unit> = mutex.withLock {
        val safeSlug = sanitizeSlug(slug)
        if (workspaceStore.hasBlockingActiveRun(safeSlug)) {
            return@withLock Result.failure(
                IllegalStateException("Cannot delete factory '$safeSlug' while a run is active")
            )
        }
        val deleted = workspaceStore.deleteFactory(safeSlug)
        if (!deleted) {
            return@withLock Result.failure(IllegalStateException("Failed deleting factory '$safeSlug'"))
        }
        _factories.value = workspaceStore.listFactories()
        Result.success(Unit)
    }

    suspend fun upsertStage(factorySlug: String, stage: IcmStage): Result<IcmFactory> =
        mutateFactory(factorySlug) { factory ->
            val updated = factory.stages.toMutableList()
            val idx = updated.indexOfFirst { it.id == stage.id }
            if (idx >= 0) updated[idx] = stage else updated.add(stage)
            factory.copy(stages = updated)
        }

    suspend fun deleteStage(factorySlug: String, stageId: String): Result<IcmFactory> =
        mutateFactory(factorySlug) { factory ->
            factory.copy(stages = factory.stages.filterNot { it.id == stageId })
        }

    suspend fun reorderStages(
        factorySlug: String,
        orderedStageIds: List<String>
    ): Result<IcmFactory> = mutateFactory(factorySlug) { factory ->
        val byId = factory.stages.associateBy { it.id }
        val reordered = orderedStageIds.mapNotNull { byId[it] }
        val remaining = factory.stages.filterNot { it.id in orderedStageIds }
        factory.copy(stages = (reordered + remaining).mapIndexed { idx, s -> s.copy(order = idx + 1) })
    }

    suspend fun upsertRule(factorySlug: String, rule: IcmRule): Result<IcmFactory> =
        mutateFactory(factorySlug) { factory ->
            val updated = factory.rules.toMutableList()
            val idx = updated.indexOfFirst { it.id == rule.id }
            if (idx >= 0) updated[idx] = rule else updated.add(rule)
            factory.copy(rules = updated)
        }

    suspend fun deleteRule(factorySlug: String, ruleId: String): Result<IcmFactory> =
        mutateFactory(factorySlug) { factory ->
            factory.copy(rules = factory.rules.filterNot { it.id == ruleId })
        }

    suspend fun upsertTemplate(factorySlug: String, template: IcmTemplate): Result<IcmFactory> =
        mutateFactory(factorySlug) { factory ->
            val updated = factory.templates.toMutableList()
            val idx = updated.indexOfFirst { it.id == template.id }
            if (idx >= 0) updated[idx] = template else updated.add(template)
            factory.copy(templates = updated)
        }

    suspend fun deleteTemplate(factorySlug: String, templateId: String): Result<IcmFactory> =
        mutateFactory(factorySlug) { factory ->
            factory.copy(templates = factory.templates.filterNot { it.id == templateId })
        }

    suspend fun exportFactoryZip(slug: String, destFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            val safeSlug = sanitizeSlug(slug)
            val dir = workspaceStore.factoryDir(safeSlug)
            if (!dir.exists()) {
                return@withContext Result.failure(NoSuchElementException("Factory not found: $safeSlug"))
            }
            zipCodec.exportDirectory(dir, destFile)
        }

    suspend fun importFactoryZip(zipFile: File, overwrite: Boolean = false): Result<IcmFactory> =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val tempTarget = File(workspaceStore.rootDir, ".import-${System.nanoTime()}")
                try {
                    when (val outcome = zipCodec.importZip(zipFile, tempTarget)) {
                        is ZipImportResult.Failure -> {
                            val ex = if (outcome.isSecurityViolation) {
                                SecurityException(outcome.reason)
                            } else {
                                IllegalArgumentException(outcome.reason)
                            }
                            return@withContext Result.failure(ex)
                        }
                        is ZipImportResult.Success -> {
                            val metadataFile = File(outcome.extractedDir, IcmWorkspaceStore.FACTORY_JSON_NAME)
                            if (!metadataFile.exists()) {
                                return@withContext Result.failure(
                                    IllegalArgumentException("Imported ZIP is missing factory.json")
                                )
                            }
                            val store = com.ghostassist.app.data.AtomicJsonStore(metadataFile)
                            val raw = store.readTextOrNull()
                                ?: return@withContext Result.failure(
                                    IllegalArgumentException("Imported factory.json is empty")
                                )
                            val parsed = store.json.decodeFromString(IcmFactory.serializer(), raw)
                            val safeSlug = parsed.safeSlug
                            val finalDir = workspaceStore.factoryDir(safeSlug)

                            if (finalDir.exists()) {
                                if (!overwrite) {
                                    return@withContext Result.failure(
                                        IllegalStateException("Factory '$safeSlug' already exists")
                                    )
                                }
                                if (workspaceStore.hasBlockingActiveRun(safeSlug)) {
                                    return@withContext Result.failure(
                                        IllegalStateException("Cannot overwrite '$safeSlug' while a run is active")
                                    )
                                }
                                finalDir.deleteRecursively()
                            }

                            if (!outcome.extractedDir.renameTo(finalDir)) {
                                outcome.extractedDir.copyRecursively(finalDir, overwrite = true)
                                outcome.extractedDir.deleteRecursively()
                            }

                            val saved = parsed.copy(slug = safeSlug, updatedAtMs = System.currentTimeMillis())
                            workspaceStore.saveFactoryWorkspace(saved)
                            _factories.value = workspaceStore.listFactories()
                            Result.success(saved)
                        }
                    }
                } catch (t: Throwable) {
                    logIcmError(TAG, "Failed importing factory ZIP ${zipFile.name}: ${t.message}", t)
                    Result.failure(t)
                } finally {
                    try {
                        if (tempTarget.exists()) tempTarget.deleteRecursively()
                    } catch (cleanup: Throwable) {
                        logIcmWarn(TAG, "Failed removing temp import dir: ${cleanup.message}", cleanup)
                    }
                }
            }
        }

    private suspend fun mutateFactory(
        factorySlug: String,
        transform: (IcmFactory) -> IcmFactory
    ): Result<IcmFactory> = mutex.withLock {
        val safeSlug = sanitizeSlug(factorySlug)
        val current = workspaceStore.loadFactory(safeSlug)
            ?: return@withLock Result.failure(NoSuchElementException("Factory not found: $safeSlug"))
        val updated = transform(current).copy(
            slug = safeSlug,
            updatedAtMs = System.currentTimeMillis()
        ).let { f ->
            f.copy(
                stages = f.stages.sortedBy { it.order }.mapIndexed { idx, s -> s.copy(order = idx + 1) },
                rules = f.rules.sortedBy { it.order }.mapIndexed { idx, r -> r.copy(order = idx) }
            )
        }
        val ok = workspaceStore.saveFactoryWorkspace(updated)
        if (!ok) {
            return@withLock Result.failure(IllegalStateException("Failed saving factory '$safeSlug'"))
        }
        _factories.value = workspaceStore.listFactories()
        Result.success(updated)
    }

    private fun nextAvailableSlug(base: String): String {
        if (!workspaceStore.factoryDir(base).exists()) return base
        var suffix = 2
        while (workspaceStore.factoryDir("$base-$suffix").exists()) {
            suffix++
        }
        return "$base-$suffix"
    }

    companion object {
        private const val TAG = "FactoryRepository"
    }
}
