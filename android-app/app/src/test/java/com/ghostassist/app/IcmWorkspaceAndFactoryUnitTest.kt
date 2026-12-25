package com.ghostassist.app

import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.IcmTemplate
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.SliceSpec
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.domain.SubagentVerdict
import com.ghostassist.app.icm.BuiltInFactories
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.IcmMarkdownCodec
import com.ghostassist.app.icm.IcmWorkspaceStore
import com.ghostassist.app.icm.IcmZipCodec
import com.ghostassist.app.icm.RunArchiver
import com.ghostassist.app.icm.ZipImportResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class IcmWorkspaceAndFactoryUnitTest {

    private lateinit var tempRoot: File
    private lateinit var store: IcmWorkspaceStore
    private lateinit var repo: FactoryRepository
    private lateinit var archiver: RunArchiver

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("icm-workspace-test-").toFile()
        store = IcmWorkspaceStore(File(tempRoot, "workspaces"))
        repo = FactoryRepository(store)
        archiver = RunArchiver(store)
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    @Test
    fun seedsAllFiveStarterFactoriesWithCompleteWorkspaceLayout() = runBlocking {
        val seeded = repo.initializeIfEmpty()
        assertEquals(5, seeded.size)

        val expectedSlugs = setOf(
            "software-feature",
            "deep-research",
            "writing-editing",
            "screen-automation",
            "study-summary"
        )
        assertEquals(expectedSlugs, seeded.map { it.safeSlug }.toSet())

        val expectedTriggers = mapOf(
            "software-feature" to ":icm:feature",
            "deep-research" to ":icm:research",
            "writing-editing" to ":icm:write",
            "screen-automation" to ":icm:automate",
            "study-summary" to ":icm:study"
        )

        for (factory in BuiltInFactories.all) {
            assertEquals(expectedTriggers[factory.safeSlug], factory.effectiveTrigger)
            assertTrue(
                "Factory ${factory.safeSlug} should include a SLICE_FANOUT stage",
                factory.stages.any { it.executionMode == StageExecutionMode.SLICE_FANOUT }
            )

            val dir = store.factoryDir(factory.safeSlug)
            assertTrue(File(dir, "AGENTS.md").exists())
            assertTrue(File(dir, "CONTEXT.md").exists())
            assertTrue(File(dir, "factory.json").exists())
            assertTrue(File(dir, "_rules/00-${factory.safeSlug}.md").exists())
            assertTrue(File(dir, "_archive/runs/INDEX.md").exists())
            assertTrue(File(dir, "_templates").listFiles().orEmpty().isNotEmpty())

            for (stage in factory.stages) {
                val stageDir = store.stageDir(factory.safeSlug, stage)
                assertTrue(File(stageDir, "CONTEXT.md").exists())
                assertTrue(File(stageDir, "output/.gitkeep").exists())
            }
        }

        // Trigger lookup
        assertEquals("deep-research", repo.findByTrigger(":icm:research")?.safeSlug)
        assertEquals("study-summary", repo.findByTrigger(":ICM:STUDY-SUMMARY")?.safeSlug)
    }

    @Test
    fun markdownCodecRoundTripsMasterPlanChecklistCheckAndVerdict() {
        val slices = listOf(
            SliceSpec(
                index = 1,
                title = "Create data model",
                instructions = "Define pure Kotlin models.",
                files = listOf("domain/Foo.kt", "FooUnitTest.kt"),
                verification = "./gradlew test",
                completed = false
            ),
            SliceSpec(
                index = 2,
                title = "Wire repository",
                instructions = "Persist via AtomicJsonStore.",
                files = listOf("data/FooRepo.kt"),
                verification = "./gradlew test",
                completed = false
            )
        )

        val plan = IcmMarkdownCodec.formatMasterPlan(
            title = "Sample Feature",
            goal = "Ship clean feature",
            slices = slices,
            status = "approved"
        )

        val parsedBefore = IcmMarkdownCodec.parseSliceSpecs(plan)
        assertEquals(2, parsedBefore.size)
        assertEquals(1, IcmMarkdownCodec.firstUncheckedSlice(plan)?.index)
        assertEquals(listOf("domain/Foo.kt", "FooUnitTest.kt"), parsedBefore[0].files)
        assertEquals("Define pure Kotlin models.", parsedBefore[0].instructions)
        assertEquals("./gradlew test", parsedBefore[0].verification)

        val ticked = IcmMarkdownCodec.tickSlice(plan, 1)
        val parsedAfter = IcmMarkdownCodec.parseSliceSpecs(ticked)
        assertTrue(parsedAfter[0].completed)
        assertFalse(parsedAfter[1].completed)
        assertEquals(2, IcmMarkdownCodec.firstUncheckedSlice(ticked)?.index)

        // check.md parsing
        val passCheck = IcmMarkdownCodec.parseCheckMarkdown(
            IcmMarkdownCodec.formatCheckMarkdown(passed = true, details = listOf("All green"))
        )
        assertTrue(passCheck.passed)
        assertNull(passCheck.reason)
        assertEquals("All green", passCheck.details)

        val failCheck = IcmMarkdownCodec.parseCheckMarkdown(
            IcmMarkdownCodec.formatCheckMarkdown(passed = false, reason = "missing tests")
        )
        assertFalse(failCheck.passed)
        assertEquals("missing tests", failCheck.reason)

        val invalidCheck = IcmMarkdownCodec.parseCheckMarkdown("looks good maybe")
        assertFalse(invalidCheck.passed)
        assertNotNull(invalidCheck.reason)

        // SubagentVerdict 3-5 line round-trip (with optional code fence)
        val verdict = SubagentVerdict(
            passed = false,
            reason = "compile error",
            sliceLabel = "2 — Wire repository",
            filesChanged = listOf("FooRepo.kt", "FooUnitTest.kt"),
            verifySummary = "./gradlew test → exit 1"
        )
        val formatted = IcmMarkdownCodec.formatSubagentVerdict(verdict)
        val reparsed = IcmMarkdownCodec.parseSubagentVerdict("```text\n$formatted\n```")
        assertEquals(verdict, reparsed)
    }

    @Test
    fun zipExportImportRoundTripsAndBlocksZipSlipTraversal() = runBlocking {
        repo.initializeIfEmpty()
        val zipFile = File(tempRoot, "feature-export.zip")
        val exportResult = repo.exportFactoryZip("software-feature", zipFile)
        assertTrue(exportResult.isSuccess)
        assertTrue(zipFile.exists() && zipFile.length() > 0L)

        // Import into fresh workspace
        val importStore = IcmWorkspaceStore(File(tempRoot, "imported-workspaces"))
        val importRepo = FactoryRepository(importStore)
        val imported = importRepo.importFactoryZip(zipFile)
        assertTrue(imported.isSuccess)
        assertEquals("software-feature", imported.getOrThrow().safeSlug)
        assertTrue(File(importStore.factoryDir("software-feature"), "AGENTS.md").exists())
        assertTrue(File(importStore.factoryDir("software-feature"), "_archive/runs/INDEX.md").exists())

        // Craft malicious Zip-Slip archives
        val codec = IcmZipCodec()
        val traversalEntries = listOf(
            "../escaped.txt",
            "sub/../../escaped2.txt",
            "/etc/evil.txt",
            "C:\\Windows\\System32\\evil.dll",
            "bad\u0000name.txt"
        )
        val extractTarget = File(tempRoot, "safe-extract-target")
        for ((idx, entryName) in traversalEntries.withIndex()) {
            val badZip = File(tempRoot, "malicious-$idx.zip")
            ZipOutputStream(FileOutputStream(badZip)).use { zos ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write("pwned".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            val result = codec.importZip(badZip, extractTarget)
            assertTrue("Expected failure for '$entryName'", result is ZipImportResult.Failure)
            assertTrue(
                "Expected security violation for '$entryName'",
                (result as ZipImportResult.Failure).isSecurityViolation
            )
            val repoImport = importRepo.importFactoryZip(badZip, overwrite = true)
            assertTrue(repoImport.isFailure)
            assertTrue(repoImport.exceptionOrNull() is SecurityException)
        }
        assertFalse(File(tempRoot, "escaped.txt").exists())
        assertFalse(File(tempRoot, "escaped2.txt").exists())
        assertFalse(extractTarget.exists())
    }

    @Test
    fun enforcesOneActiveRunAndProtectsActiveFactoryFromDeletion() = runBlocking {
        val factory = repo.initializeIfEmpty().first { it.safeSlug == "software-feature" }

        val firstRun = archiver.startRun(
            factory = factory,
            requestText = "Add dark mode toggle",
            gatePolicy = GatePolicy.HUMAN_APPROVAL
        )
        assertTrue(firstRun.isSuccess)
        val run1 = firstRun.getOrThrow()

        // Second run must be rejected while run1 is active
        val secondRun = archiver.startRun(
            factory = factory,
            requestText = "Another task"
        )
        assertTrue(secondRun.isFailure)
        assertTrue(secondRun.exceptionOrNull()?.message.orEmpty().contains("active run"))

        // Deletion must be blocked while active
        val deleteWhileActive = repo.deleteFactory(factory.safeSlug)
        assertTrue(deleteWhileActive.isFailure)

        // Transition to FAILED -> clearing allowed, new run allowed
        val failed = archiver.updateRun(run1.copy(status = RunStatus.FAILED)).getOrThrow()
        assertEquals(RunStatus.FAILED, archiver.getActiveRun(factory.safeSlug)?.status)
        assertTrue(archiver.clearNonActiveRun(factory.safeSlug).isSuccess)
        assertNull(archiver.getActiveRun(factory.safeSlug))

        // Delete now succeeds on a cloned copy
        val clone = repo.cloneFactory(factory.safeSlug, "Custom Feature Lab").getOrThrow()
        assertFalse(clone.builtIn)
        assertEquals("custom-feature-lab", clone.safeSlug)
        assertTrue(repo.deleteFactory(clone.safeSlug).isSuccess)
        assertNull(repo.getFactory(clone.safeSlug))

        // Failed run reference check
        assertEquals(RunStatus.FAILED, failed.status)
    }

    @Test
    fun archivesPassedRunMovesArtifactsCleansOutputsAndUpdatesIndex() = runBlocking {
        val factory = repo.initializeIfEmpty().first { it.safeSlug == "deep-research" }
        val run = archiver.startRun(
            factory = factory,
            requestText = "Investigate local LLM quantization",
            runSlug = "llm-quant-study"
        ).getOrThrow()

        // Non-PASSED run cannot be archived
        assertTrue(archiver.archiveCompletedRun(factory, run, "too early").isFailure)

        // Write stage outputs and audit.json
        val stage1Out = store.stageOutputDir(factory.safeSlug, factory.stages[0])
        val stage3Out = store.stageOutputDir(factory.safeSlug, factory.stages[2])
        store.writeAbsoluteAtomic(File(stage1Out, "scope.md"), "# Scope\nQuantization tradeoffs")
        store.writeAbsoluteAtomic(File(stage3Out, "synthesis.md"), "# Synthesis\n4-bit vs 8-bit")
        store.writeAbsoluteAtomic(File(store.specsDir(factory.safeSlug), "audit.json"), "[]")

        val passed = archiver.updateRun(run.copy(status = RunStatus.PASSED)).getOrThrow()
        val archived = archiver.archiveCompletedRun(
            factory = factory,
            run = passed,
            summary = "Completed 4-bit quantization study",
            dateStamp = "2026-12-25"
        )
        assertTrue(archived.isSuccess)
        val entry = archived.getOrThrow()
        assertEquals("2026-12-25", entry.date)
        assertEquals("llm-quant-study", entry.runSlug)
        assertEquals("_archive/runs/2026-12-25-llm-quant-study", entry.relativeArchiveDir)

        val archiveDir = File(store.factoryDir(factory.safeSlug), entry.relativeArchiveDir)
        assertTrue(File(archiveDir, "stages/01-scope/scope.md").exists())
        assertTrue(File(archiveDir, "stages/03-synthesize/synthesis.md").exists())
        assertTrue(File(archiveDir, "audit.json").exists())
        assertTrue(File(archiveDir, "run.json").exists())

        // Output dirs cleaned but .gitkeep preserved
        assertEquals(listOf(".gitkeep"), stage1Out.list().orEmpty().toList())
        assertEquals(listOf(".gitkeep"), stage3Out.list().orEmpty().toList())
        assertNull(archiver.getActiveRun(factory.safeSlug))

        // INDEX.md updated and parseable
        val entries = archiver.listArchivedRuns(factory.safeSlug)
        assertEquals(1, entries.size)
        assertEquals("Completed 4-bit quantization study", entries[0].summary)

        // Stage / rule / template CRUD & path traversal protection
        val newStage = IcmStage(id = "publish", order = 5, title = "Publish", instructions = "Ship it")
        assertTrue(repo.upsertStage(factory.safeSlug, newStage).isSuccess)
        assertTrue(repo.upsertRule(factory.safeSlug, IcmRule("citations", "Citations", "Cite cleanly", 2)).isSuccess)
        assertTrue(repo.upsertTemplate(factory.safeSlug, IcmTemplate("pub", "Publish", "publish.md", "# Pub")).isSuccess)
        assertTrue(repo.deleteStage(factory.safeSlug, "publish").isSuccess)
        assertFalse(store.writeFile(factory.safeSlug, "../outside.txt", "blocked"))
        assertNull(store.readFileOrNull(factory.safeSlug, "../../secret.txt"))
    }
}
