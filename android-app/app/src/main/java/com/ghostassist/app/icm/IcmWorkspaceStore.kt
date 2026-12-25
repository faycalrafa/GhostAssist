package com.ghostassist.app.icm

import com.ghostassist.app.data.AtomicJsonStore
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.IcmTemplate
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.sanitizeSlug
import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Pure-JVM on-disk workspace store for ICM factories.
 *
 * Layout per factory under `<rootDir>/<slug>/`:
 * - `AGENTS.md`
 * - `CONTEXT.md`
 * - `factory.json`
 * - `_rules/00-<slug>.md` (plus additional numbered rule files)
 * - `_templates/<template>.md`
 * - `specs/<nn>-<stage>/CONTEXT.md`
 * - `specs/<nn>-<stage>/output/.gitkeep`
 * - `_archive/runs/INDEX.md`
 */
class IcmWorkspaceStore(val rootDir: File) {

    fun factoryDir(slug: String): File = File(rootDir, sanitizeSlug(slug))

    fun factoryJsonFile(slug: String): File = File(factoryDir(slug), FACTORY_JSON_NAME)

    fun rulesDir(slug: String): File = File(factoryDir(slug), RULES_DIR_NAME)

    fun templatesDir(slug: String): File = File(factoryDir(slug), TEMPLATES_DIR_NAME)

    fun specsDir(slug: String): File = File(factoryDir(slug), SPECS_DIR_NAME)

    fun archiveRunsDir(slug: String): File = File(factoryDir(slug), "$ARCHIVE_DIR_NAME/$RUNS_DIR_NAME")

    fun archiveIndexFile(slug: String): File = File(archiveRunsDir(slug), INDEX_FILE_NAME)

    fun activeRunFile(slug: String): File = File(specsDir(slug), ACTIVE_RUN_FILE_NAME)

    fun stageDir(slug: String, stage: IcmStage): File = File(specsDir(slug), stage.folderName)

    fun stageOutputDir(slug: String, stage: IcmStage): File =
        File(stageDir(slug, stage), OUTPUT_DIR_NAME)

    suspend fun saveFactoryWorkspace(factory: IcmFactory): Boolean = withContext(Dispatchers.IO) {
        val safeSlug = factory.safeSlug
        val normalized = factory.copy(slug = safeSlug)
        val dir = factoryDir(safeSlug)

        if (!ensureDir(dir) ||
            !ensureDir(rulesDir(safeSlug)) ||
            !ensureDir(templatesDir(safeSlug)) ||
            !ensureDir(specsDir(safeSlug)) ||
            !ensureDir(archiveRunsDir(safeSlug))
        ) {
            return@withContext false
        }

        var ok = true
        ok = writeAbsoluteAtomic(File(dir, AGENTS_MD_NAME), buildAgentsMarkdown(normalized)) && ok
        ok = writeAbsoluteAtomic(File(dir, CONTEXT_MD_NAME), buildFactoryContextMarkdown(normalized)) && ok
        ok = writeRules(normalized) && ok
        ok = writeTemplates(normalized) && ok
        ok = writeStages(normalized) && ok

        val indexFile = archiveIndexFile(safeSlug)
        if (!indexFile.exists() || indexFile.length() == 0L) {
            ok = writeAbsoluteAtomic(
                indexFile,
                IcmMarkdownCodec.formatArchiveIndexHeader(normalized.name)
            ) && ok
        }

        ok = AtomicJsonStore(factoryJsonFile(safeSlug)).write(IcmFactory.serializer(), normalized) && ok
        ok
    }

    suspend fun loadFactory(slug: String): IcmFactory? = withContext(Dispatchers.IO) {
        val safeSlug = sanitizeSlug(slug)
        val jsonFile = factoryJsonFile(safeSlug)
        if (!jsonFile.exists()) return@withContext null
        try {
            val store = AtomicJsonStore(jsonFile)
            val raw = store.readTextOrNull() ?: return@withContext null
            store.json.decodeFromString(IcmFactory.serializer(), raw)
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed loading factory '$safeSlug': ${t.message}", t)
            null
        }
    }

    suspend fun listFactories(): List<IcmFactory> = withContext(Dispatchers.IO) {
        if (!rootDir.exists() || !rootDir.isDirectory) return@withContext emptyList()
        val children = try {
            rootDir.listFiles() ?: emptyArray()
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed listing workspace root ${rootDir.absolutePath}: ${t.message}", t)
            return@withContext emptyList()
        }
        children
            .filter { it.isDirectory && File(it, FACTORY_JSON_NAME).exists() }
            .mapNotNull { dir -> loadFactory(dir.name) }
            .sortedWith(compareByDescending<IcmFactory> { it.builtIn }.thenBy { it.name.lowercase() })
    }

    suspend fun deleteFactory(slug: String): Boolean = withContext(Dispatchers.IO) {
        val safeSlug = sanitizeSlug(slug)
        val dir = factoryDir(safeSlug)
        if (!dir.exists()) return@withContext true
        try {
            val deleted = dir.deleteRecursively()
            if (!deleted) {
                logIcmWarn(TAG, "Failed deleting factory directory ${dir.absolutePath}")
            }
            deleted
        } catch (t: Throwable) {
            logIcmError(TAG, "Error deleting factory '$safeSlug': ${t.message}", t)
            false
        }
    }

    suspend fun readFileOrNull(factorySlug: String, relativePath: String): String? =
        withContext(Dispatchers.IO) {
            val target = resolveSafeChild(factoryDir(factorySlug), relativePath)
            if (target == null) {
                logIcmWarn(TAG, "Rejected unsafe read path '$relativePath' in factory '$factorySlug'")
                return@withContext null
            }
            AtomicJsonStore(target).readTextOrNull()
        }

    suspend fun writeFile(factorySlug: String, relativePath: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            val target = resolveSafeChild(factoryDir(factorySlug), relativePath)
            if (target == null) {
                logIcmWarn(TAG, "Rejected unsafe write path '$relativePath' in factory '$factorySlug'")
                return@withContext false
            }
            writeAbsoluteAtomic(target, content)
        }

    suspend fun writeAbsoluteAtomic(target: File, content: String): Boolean =
        AtomicJsonStore(target).writeText(content)

    suspend fun readActiveRun(factorySlug: String): IcmRun? = withContext(Dispatchers.IO) {
        val file = activeRunFile(factorySlug)
        if (!file.exists()) return@withContext null
        try {
            val store = AtomicJsonStore(file)
            val raw = store.readTextOrNull() ?: return@withContext null
            store.json.decodeFromString(IcmRun.serializer(), raw)
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed reading active run for '$factorySlug': ${t.message}", t)
            null
        }
    }

    suspend fun writeActiveRun(run: IcmRun): Boolean = withContext(Dispatchers.IO) {
        AtomicJsonStore(activeRunFile(run.factorySlug)).write(IcmRun.serializer(), run)
    }

    suspend fun clearActiveRun(factorySlug: String): Boolean = withContext(Dispatchers.IO) {
        AtomicJsonStore(activeRunFile(factorySlug)).delete()
    }

    suspend fun hasBlockingActiveRun(factorySlug: String): Boolean {
        val run = readActiveRun(factorySlug) ?: return false
        return run.status in ACTIVE_RUN_STATUSES
    }

    fun resolveSafeChild(baseDir: File, relativePath: String): File? {
        if (relativePath.isBlank() || relativePath.contains('\u0000')) return null
        val normalized = relativePath.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return null
        if (normalized.split('/').any { it == ".." }) return null
        return try {
            val baseCanonical = baseDir.canonicalFile
            val candidateCanonical = File(baseCanonical, normalized).canonicalFile
            val basePrefix = baseCanonical.path + File.separator
            if (candidateCanonical.path.startsWith(basePrefix)) candidateCanonical else null
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed resolving safe path '$relativePath': ${t.message}", t)
            null
        }
    }

    fun ensureDir(dir: File): Boolean {
        if (dir.exists()) return dir.isDirectory
        return try {
            dir.mkdirs() || dir.isDirectory
        } catch (t: Throwable) {
            logIcmError(TAG, "Failed creating directory ${dir.absolutePath}: ${t.message}", t)
            false
        }
    }

    private suspend fun writeRules(factory: IcmFactory): Boolean {
        val dir = rulesDir(factory.safeSlug)
        var ok = true
        val coreFileName = "00-${factory.safeSlug}.md"
        val sortedRules = factory.rules.sortedBy { it.order }
        val writtenNames = mutableSetOf<String>()

        if (sortedRules.isEmpty()) {
            ok = writeAbsoluteAtomic(File(dir, coreFileName), buildCoreRuleMarkdown(factory)) && ok
            writtenNames.add(coreFileName)
        } else {
            sortedRules.forEachIndexed { idx, rule ->
                val fileName = if (idx == 0) {
                    coreFileName
                } else {
                    "%02d-%s.md".format(idx, sanitizeSlug(rule.id, "rule-$idx"))
                }
                ok = writeAbsoluteAtomic(File(dir, fileName), formatRuleMarkdown(rule)) && ok
                writtenNames.add(fileName)
            }
        }
        return ok
    }

    private suspend fun writeTemplates(factory: IcmFactory): Boolean {
        val baseDir = factoryDir(factory.safeSlug)
        var ok = true
        for (template in factory.templates) {
            val rel = normalizeTemplatePath(template)
            val target = resolveSafeChild(baseDir, rel)
            if (target == null) {
                logIcmWarn(TAG, "Skipping unsafe template path '${template.relativePath}'")
                ok = false
                continue
            }
            ok = writeAbsoluteAtomic(target, template.content) && ok
        }
        return ok
    }

    private suspend fun writeStages(factory: IcmFactory): Boolean {
        var ok = true
        for (stage in factory.stages.sortedBy { it.order }) {
            val sDir = stageDir(factory.safeSlug, stage)
            val outDir = stageOutputDir(factory.safeSlug, stage)
            if (!ensureDir(sDir) || !ensureDir(outDir)) {
                ok = false
                continue
            }
            ok = writeAbsoluteAtomic(File(sDir, CONTEXT_MD_NAME), buildStageContextMarkdown(stage)) && ok
            val gitkeep = File(outDir, GITKEEP_NAME)
            if (!gitkeep.exists()) {
                ok = writeAbsoluteAtomic(gitkeep, "") && ok
            }
        }
        return ok
    }

    private fun normalizeTemplatePath(template: IcmTemplate): String {
        val raw = template.relativePath.replace('\\', '/').trim().trimStart('/')
        val effective = raw.ifBlank { "${sanitizeSlug(template.id, "template")}.md" }
        return if (effective.startsWith("$TEMPLATES_DIR_NAME/")) {
            effective
        } else {
            "$TEMPLATES_DIR_NAME/$effective"
        }
    }

    private fun buildAgentsMarkdown(factory: IcmFactory): String = buildString {
        appendLine("# ${factory.name}")
        appendLine()
        if (factory.description.isNotBlank()) {
            appendLine(factory.description.trim())
            appendLine()
        }
        appendLine("- Slug: `${factory.safeSlug}`")
        appendLine("- Trigger: `${factory.effectiveTrigger}`")
        appendLine("- Built-in: `${factory.builtIn}`")
        appendLine()
        appendLine("## Pipeline Stages")
        appendLine()
        appendLine("| Order | Folder | Mode | Gate | Check | Token Cap |")
        appendLine("|---|---|---|---|---|---|")
        factory.stages.sortedBy { it.order }.forEach { stage ->
            appendLine(
                "| ${stage.order} | `specs/${stage.folderName}/` | `${stage.executionMode}` | " +
                    "`${stage.gatePolicy}` | `${stage.checkMode}` | ${stage.maxContextTokens} |"
            )
        }
        appendLine()
        appendLine("## Non-Negotiables")
        appendLine()
        appendLine("- Every stage and slice executes in a fresh zero-history subagent session.")
        appendLine("- Read only declared inputs and rule files for the current stage.")
        appendLine("- Enforce one active run per factory; archive completed `pass` runs to `_archive/runs/`.")
    }

    private fun buildFactoryContextMarkdown(factory: IcmFactory): String = buildString {
        appendLine("# ${factory.name} — Workspace Context")
        appendLine()
        appendLine(factory.description.ifBlank { "ICM factory workspace for `${factory.safeSlug}`." })
        appendLine()
        appendLine("## Directories")
        appendLine()
        appendLine("- `_rules/` — canonical invariants for every stage")
        appendLine("- `_templates/` — reusable artifact templates")
        appendLine("- `specs/` — active run stage contexts and outputs")
        appendLine("- `_archive/runs/` — completed passing runs and `INDEX.md`")
    }

    private fun buildCoreRuleMarkdown(factory: IcmFactory): String = buildString {
        appendLine("# 00 — ${factory.name} Invariants")
        appendLine()
        appendLine("- Every task executes inside an isolated zero-history session.")
        appendLine("- Stay strictly within declared stage inputs and token cap.")
        appendLine("- Record clear `pass` or `fail: <reason>` verdicts in `check.md`.")
    }

    private fun formatRuleMarkdown(rule: IcmRule): String = buildString {
        appendLine("# ${rule.title}")
        appendLine()
        appendLine(rule.content.trim())
    }

    private fun buildStageContextMarkdown(stage: IcmStage): String = buildString {
        appendLine("# ${stage.folderName} — ${stage.title}")
        appendLine()
        appendLine("## Mode & Policy")
        appendLine()
        appendLine("- Execution mode: `${stage.executionMode}`")
        appendLine("- Gate policy: `${stage.gatePolicy}`")
        appendLine("- Check mode: `${stage.checkMode}`")
        if (!stage.checkPattern.isNullOrBlank()) {
            appendLine("- Check pattern: `${stage.checkPattern}`")
        }
        appendLine("- Output file: `output/${stage.outputFileName}`")
        appendLine("- Max context tokens: `${stage.maxContextTokens}`")
        appendLine("- Force no thinking: `${stage.forceNoThinking}`")
        appendLine()
        appendLine("## Declared Inputs")
        appendLine()
        if (stage.declaredInputs.isEmpty()) {
            appendLine("- (none)")
        } else {
            stage.declaredInputs.forEach { appendLine("- `$it`") }
        }
        appendLine()
        appendLine("## Instructions")
        appendLine()
        appendLine(stage.instructions.trim())
    }

    companion object {
        private const val TAG = "IcmWorkspaceStore"
        const val FACTORY_JSON_NAME = "factory.json"
        const val AGENTS_MD_NAME = "AGENTS.md"
        const val CONTEXT_MD_NAME = "CONTEXT.md"
        const val RULES_DIR_NAME = "_rules"
        const val TEMPLATES_DIR_NAME = "_templates"
        const val SPECS_DIR_NAME = "specs"
        const val OUTPUT_DIR_NAME = "output"
        const val GITKEEP_NAME = ".gitkeep"
        const val ARCHIVE_DIR_NAME = "_archive"
        const val RUNS_DIR_NAME = "runs"
        const val INDEX_FILE_NAME = "INDEX.md"
        const val ACTIVE_RUN_FILE_NAME = "active-run.json"

        val ACTIVE_RUN_STATUSES: Set<RunStatus> = setOf(
            RunStatus.PENDING,
            RunStatus.RUNNING,
            RunStatus.AWAITING_GATE
        )
    }
}

internal fun logIcmInfo(tag: String, message: String) {
    try {
        AppLogger.i(tag, message)
    } catch (t: Throwable) {
        System.err.println("I/$tag: $message (AppLogger unavailable: ${t.message})")
    }
}

internal fun logIcmWarn(tag: String, message: String, throwable: Throwable? = null) {
    try {
        AppLogger.w(tag, message, throwable)
    } catch (t: Throwable) {
        System.err.println("W/$tag: $message (AppLogger unavailable: ${t.message})")
        throwable?.printStackTrace(System.err)
    }
}

internal fun logIcmError(tag: String, message: String, throwable: Throwable? = null) {
    try {
        AppLogger.e(tag, message, throwable)
    } catch (t: Throwable) {
        System.err.println("E/$tag: $message (AppLogger unavailable: ${t.message})")
        throwable?.printStackTrace(System.err)
    }
}
