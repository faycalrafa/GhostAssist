package com.ghostassist.app

import com.ghostassist.app.domain.CheckMode
import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRule
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.SliceSpec
import com.ghostassist.app.domain.StageExecutionMode
import com.ghostassist.app.icm.IcmMarkdownCodec
import com.ghostassist.app.icm.IcmWorkspaceStore
import com.ghostassist.app.icm.RunArchiver
import com.ghostassist.app.icm.runtime.AssemblyResult
import com.ghostassist.app.icm.runtime.ContextAssembler
import com.ghostassist.app.icm.runtime.StageCheckEvaluator
import com.ghostassist.app.icm.runtime.SubagentIsolationRuntime
import com.ghostassist.app.icm.runtime.SubagentLeaseStore
import com.ghostassist.app.icm.runtime.ThinOrchestrator
import com.ghostassist.app.llm.LlmEngine
import com.ghostassist.app.llm.LlmSessionFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger

class SubagentIsolationRuntimeUnitTest {

    private lateinit var tempRoot: File
    private lateinit var workspaceStore: IcmWorkspaceStore
    private lateinit var runArchiver: RunArchiver
    private lateinit var leaseStore: SubagentLeaseStore

    @Before
    fun setUp() {
        tempRoot = Files.createTempDirectory("ghostassist-runtime-test").toFile()
        workspaceStore = IcmWorkspaceStore(tempRoot)
        runArchiver = RunArchiver(workspaceStore)
        leaseStore = SubagentLeaseStore(File(tempRoot, SubagentLeaseStore.LEASE_FILE_NAME))
    }

    @After
    fun tearDown() {
        tempRoot.deleteRecursively()
    }

    private data class RecordedCall(
        val prompt: String,
        val systemInstruction: String
    )

    private class ScriptedFakeLlmEngine(
        private val handler: (index: Int, prompt: String, systemInstruction: String) -> String
    ) : LlmEngine {
        val calls = mutableListOf<RecordedCall>()
        val callCount = AtomicInteger(0)

        override suspend fun initialize(modelPath: String?): Boolean = true

        override fun generateStream(
            prompt: String,
            systemInstruction: String?,
            imageBytes: ByteArray?,
            temperature: Float?
        ): Flow<String> = flowOf(handler(callCount.getAndIncrement(), prompt, systemInstruction.orEmpty()))

        override suspend fun generate(
            prompt: String,
            systemInstruction: String?,
            imageBytes: ByteArray?,
            temperature: Float?
        ): String {
            val idx = callCount.getAndIncrement()
            val sys = systemInstruction.orEmpty()
            calls.add(RecordedCall(prompt, sys))
            return handler(idx, prompt, sys)
        }

        override fun isLoaded(): Boolean = true
        override suspend fun unload() = Unit
    }

    private fun buildRuntime(engine: LlmEngine, customLeaseStore: SubagentLeaseStore = leaseStore): Pair<SubagentIsolationRuntime, ThinOrchestrator> {
        val sessionFactory = LlmSessionFactory { engine }
        val evaluator = StageCheckEvaluator(workspaceStore, sessionFactory)
        val runtime = SubagentIsolationRuntime(
            workspaceStore = workspaceStore,
            sessionFactory = sessionFactory,
            leaseStore = customLeaseStore,
            checkEvaluator = evaluator
        )
        val orchestrator = ThinOrchestrator(
            workspaceStore = workspaceStore,
            runArchiver = runArchiver,
            runtime = runtime,
            leaseStore = customLeaseStore,
            checkEvaluator = evaluator
        )
        return runtime to orchestrator
    }

    @Test
    fun threeSliceFanout_executesInThreeDistinctZeroHistorySessionsWithNoLeakage() = runBlocking {
        val factory = IcmFactory(
            slug = "fanout-test",
            name = "Fanout Test",
            stages = listOf(
                IcmStage(
                    id = "implement",
                    order = 1,
                    title = "Implement Slice",
                    instructions = "Execute only the assigned slice.",
                    declaredInputs = listOf("specs/00-plan/output/master-plan.md", "_rules/00-fanout-test.md"),
                    outputFileName = "changes.md",
                    executionMode = StageExecutionMode.SLICE_FANOUT,
                    gatePolicy = GatePolicy.AUTO_PROCEED,
                    checkMode = CheckMode.SCHEMA_REGEX,
                    checkPattern = "^(pass|fail:)",
                    maxContextTokens = 4000
                )
            ),
            rules = listOf(IcmRule(id = "r1", title = "Core", content = "- Keep isolated."))
        )
        workspaceStore.saveFactoryWorkspace(factory)

        val planMarkdown = IcmMarkdownCodec.formatMasterPlan(
            title = "Three Slice Plan",
            goal = "Test strict isolation",
            slices = listOf(
                SliceSpec(index = 1, title = "Alpha", instructions = "UNIQUE_SPEC_ONE_MARKER"),
                SliceSpec(index = 2, title = "Beta", instructions = "UNIQUE_SPEC_TWO_MARKER"),
                SliceSpec(index = 3, title = "Gamma", instructions = "UNIQUE_SPEC_THREE_MARKER")
            ),
            status = "approved"
        )
        assertTrue(workspaceStore.writeFile(factory.safeSlug, "specs/00-plan/output/master-plan.md", planMarkdown))

        val engine = ScriptedFakeLlmEngine { idx, _, _ ->
            val n = idx + 1
            """
            pass
            slice: $n
            files: File$n.kt
            verify: SECRET_OUTPUT_FROM_SLICE_$n
            """.trimIndent()
        }
        val (_, orchestrator) = buildRuntime(engine)

        val result = orchestrator.startAndRun(
            factory = factory,
            requestText = "Run three slices",
            gatePolicy = GatePolicy.AUTO_PROCEED
        )
        assertTrue(result.isSuccess)
        val finalRun = result.getOrThrow()
        assertEquals(RunStatus.ARCHIVED, finalRun.status)
        assertEquals(3, engine.callCount.get())

        // Verify zero cross-slice output AND spec leakage.
        val prompt1 = engine.calls[0].prompt
        val prompt2 = engine.calls[1].prompt
        val prompt3 = engine.calls[2].prompt

        assertTrue(prompt1.contains("UNIQUE_SPEC_ONE_MARKER"))
        assertFalse(prompt1.contains("UNIQUE_SPEC_TWO_MARKER"))
        assertFalse(prompt1.contains("UNIQUE_SPEC_THREE_MARKER"))

        assertTrue(prompt2.contains("UNIQUE_SPEC_TWO_MARKER"))
        assertFalse(prompt2.contains("UNIQUE_SPEC_ONE_MARKER"))
        assertFalse(prompt2.contains("SECRET_OUTPUT_FROM_SLICE_1"))

        assertTrue(prompt3.contains("UNIQUE_SPEC_THREE_MARKER"))
        assertFalse(prompt3.contains("UNIQUE_SPEC_TWO_MARKER"))
        assertFalse(prompt3.contains("SECRET_OUTPUT_FROM_SLICE_1"))
        assertFalse(prompt3.contains("SECRET_OUTPUT_FROM_SLICE_2"))

        // Verify 3 distinct session IDs recorded in archived audit.json and lease released.
        val auditRecords = orchestrator.state.value.auditRecords
        assertEquals(3, auditRecords.size)
        assertEquals(3, auditRecords.map { it.sessionId }.toSet().size)
        assertNull(leaseStore.currentLease())

        // All 3 checkboxes ticked in master-plan.md.
        val updatedPlan = workspaceStore.readFileOrNull(factory.safeSlug, "specs/00-plan/output/master-plan.md").orEmpty()
        val checklist = IcmMarkdownCodec.parseSliceChecklist(updatedPlan)
        assertEquals(3, checklist.size)
        assertTrue(checklist.all { it.completed })
    }

    @Test
    fun tokenBudgetExceeded_rejectsPreflightWithZeroLlmCalls() = runBlocking {
        val stage = IcmStage(
            id = "spec",
            order = 1,
            title = "Tiny Budget Stage",
            instructions = "Write spec.",
            maxContextTokens = 120
        )
        val factory = IcmFactory(slug = "budget-test", name = "Budget Test", stages = listOf(stage))
        workspaceStore.saveFactoryWorkspace(factory)

        val hugeInput = "token ".repeat(500)
        val assembled = ContextAssembler.assemble(
            factory = factory,
            stage = stage,
            slice = null,
            declaredInputs = mapOf("request.md" to hugeInput),
            ruleContents = emptyMap()
        )
        assertTrue(assembled is AssemblyResult.BudgetExceeded)

        val engine = ScriptedFakeLlmEngine { _, _, _ -> "SHOULD_NEVER_RUN" }
        val (runtime, _) = buildRuntime(engine)
        val run = runArchiver.startRun(factory, "Big request", GatePolicy.AUTO_PROCEED).getOrThrow()

        val outcome = runtime.executeSingleTask(
            factory = factory,
            run = run,
            stage = stage,
            slice = null,
            declaredInputs = mapOf("request.md" to hugeInput),
            ruleContents = emptyMap()
        )
        assertFalse(outcome.passed)
        assertTrue(outcome.budgetExceeded)
        assertEquals(0, engine.callCount.get())
        assertEquals(SubagentIsolationRuntime.PREFLIGHT_REJECTED_SESSION_ID, outcome.auditRecord.sessionId)
        assertTrue(outcome.auditRecord.estimatedTokens > outcome.auditRecord.maxContextTokens)

        val checkText = outcome.checkFile?.readText().orEmpty()
        assertTrue(checkText.startsWith("fail:"))
    }

    @Test
    fun failedSlice_haltsImmediatelyWithoutStartingNextSliceOrRetrying() = runBlocking {
        val factory = IcmFactory(
            slug = "halt-test",
            name = "Halt Test",
            stages = listOf(
                IcmStage(
                    id = "implement",
                    order = 1,
                    title = "Implement",
                    instructions = "Do one slice.",
                    declaredInputs = listOf("specs/00-plan/output/master-plan.md"),
                    outputFileName = "changes.md",
                    executionMode = StageExecutionMode.SLICE_FANOUT,
                    gatePolicy = GatePolicy.AUTO_PROCEED,
                    checkMode = CheckMode.SCHEMA_REGEX,
                    checkPattern = "^(pass|fail:)"
                )
            )
        )
        workspaceStore.saveFactoryWorkspace(factory)

        val plan = IcmMarkdownCodec.formatMasterPlan(
            title = "Fail Plan",
            goal = "Stop on failure",
            slices = listOf(
                SliceSpec(index = 1, title = "First"),
                SliceSpec(index = 2, title = "Second"),
                SliceSpec(index = 3, title = "Third")
            )
        )
        workspaceStore.writeFile(factory.safeSlug, "specs/00-plan/output/master-plan.md", plan)

        val engine = ScriptedFakeLlmEngine { idx, _, _ ->
            if (idx == 0) {
                "pass\nslice: 1\nfiles: A.kt\nverify: ok"
            } else {
                "fail: assertion failed\nslice: 2\nfiles: B.kt\nverify: red"
            }
        }
        val (_, orchestrator) = buildRuntime(engine)
        val run = orchestrator.startAndRun(factory, "Execute slices", GatePolicy.AUTO_PROCEED).getOrThrow()

        assertEquals(RunStatus.FAILED, run.status)
        assertEquals(2, engine.callCount.get())
        assertEquals(2, run.currentSliceIndex)
        assertTrue(run.statusMessage.contains("assertion failed"))

        val updatedChecklist = IcmMarkdownCodec.parseSliceChecklist(
            workspaceStore.readFileOrNull(factory.safeSlug, "specs/00-plan/output/master-plan.md").orEmpty()
        )
        assertTrue(updatedChecklist[0].completed)
        assertFalse(updatedChecklist[1].completed)
        assertFalse(updatedChecklist[2].completed)
    }

    @Test
    fun humanApprovalGate_pausesResumesAndSupportsRejection() = runBlocking {
        val factory = IcmFactory(
            slug = "gate-test",
            name = "Gate Test",
            stages = listOf(
                IcmStage(
                    id = "spec",
                    order = 1,
                    title = "Spec",
                    instructions = "Produce spec.",
                    declaredInputs = listOf("request.md"),
                    outputFileName = "spec.md",
                    gatePolicy = GatePolicy.HUMAN_APPROVAL,
                    checkMode = CheckMode.SCHEMA_REGEX,
                    checkPattern = "## Goals"
                ),
                IcmStage(
                    id = "verify",
                    order = 2,
                    title = "Verify",
                    instructions = "Verify spec.",
                    declaredInputs = listOf("specs/01-spec/output/spec.md"),
                    outputFileName = "verify.md",
                    gatePolicy = GatePolicy.HUMAN_APPROVAL,
                    checkMode = CheckMode.HUMAN_CHECK
                )
            )
        )
        workspaceStore.saveFactoryWorkspace(factory)

        val engine = ScriptedFakeLlmEngine { _, prompt, _ ->
            if (prompt.contains("Produce spec.")) "## Goals\n- Ship clean runtime" else "All checks reviewed."
        }
        val (_, orchestrator) = buildRuntime(engine)

        val paused = orchestrator.startAndRun(factory, "Build gate test", GatePolicy.HUMAN_APPROVAL).getOrThrow()
        assertEquals(RunStatus.AWAITING_GATE, paused.status)
        assertEquals(0, paused.currentStageIndex)
        assertEquals(1, engine.callCount.get())

        val pausedAtFinal = orchestrator.approveGate(factory).getOrThrow()
        assertEquals(RunStatus.AWAITING_GATE, pausedAtFinal.status)
        assertEquals(1, pausedAtFinal.currentStageIndex)
        assertEquals(2, engine.callCount.get())

        val archived = orchestrator.approveGate(factory).getOrThrow()
        assertEquals(RunStatus.ARCHIVED, archived.status)
        assertNotNull(archived.archivedPath)

        // Rejection path on a fresh run.
        val paused2 = orchestrator.startAndRun(factory, "Reject path", GatePolicy.HUMAN_APPROVAL).getOrThrow()
        assertEquals(RunStatus.AWAITING_GATE, paused2.status)
        val rejected = orchestrator.rejectGate(factory, "missing edge cases").getOrThrow()
        assertEquals(RunStatus.FAILED, rejected.status)
        assertTrue(rejected.statusMessage.contains("missing edge cases"))
        val stage1Check = workspaceStore.readFileOrNull(factory.safeSlug, "specs/01-spec/output/check.md").orEmpty()
        assertTrue(stage1Check.startsWith("fail: missing edge cases"))
    }

    @Test
    fun endToEndPipeline_specPlanFanoutVerifyArchivesCleanly() = runBlocking {
        val factory = IcmFactory(
            slug = "e2e-factory",
            name = "E2E Factory",
            stages = listOf(
                IcmStage(
                    id = "spec",
                    order = 1,
                    title = "Specify",
                    instructions = "Write spec with ## Goals.",
                    declaredInputs = listOf("request.md"),
                    outputFileName = "spec.md",
                    executionMode = StageExecutionMode.SINGLE_PASS,
                    gatePolicy = GatePolicy.AUTO_PROCEED,
                    checkMode = CheckMode.SCHEMA_REGEX,
                    checkPattern = "## Goals"
                ),
                IcmStage(
                    id = "plan",
                    order = 2,
                    title = "Plan",
                    instructions = "Write 2-slice master-plan.md.",
                    declaredInputs = listOf("specs/01-spec/output/spec.md"),
                    outputFileName = "master-plan.md",
                    executionMode = StageExecutionMode.SINGLE_PASS,
                    gatePolicy = GatePolicy.AUTO_PROCEED,
                    checkMode = CheckMode.SCHEMA_REGEX,
                    checkPattern = "- \\[ \\] Slice \\d+"
                ),
                IcmStage(
                    id = "implement",
                    order = 3,
                    title = "Implement",
                    instructions = "Execute one slice.",
                    declaredInputs = listOf("specs/02-plan/output/master-plan.md"),
                    outputFileName = "changes.md",
                    executionMode = StageExecutionMode.SLICE_FANOUT,
                    gatePolicy = GatePolicy.AUTO_PROCEED,
                    checkMode = CheckMode.SCHEMA_REGEX,
                    checkPattern = "^(pass|fail:)"
                ),
                IcmStage(
                    id = "verify",
                    order = 4,
                    title = "Verify",
                    instructions = "Produce final verification report.",
                    declaredInputs = listOf("specs/01-spec/output/spec.md", "specs/02-plan/output/master-plan.md"),
                    outputFileName = "verify.md",
                    executionMode = StageExecutionMode.SINGLE_PASS,
                    gatePolicy = GatePolicy.AUTO_PROCEED,
                    checkMode = CheckMode.MODEL_JUDGE
                )
            )
        )
        workspaceStore.saveFactoryWorkspace(factory)

        val engine = ScriptedFakeLlmEngine { idx, _, _ ->
            when (idx) {
                0 -> "# Spec\n\n## Goals\n- Complete E2E run"
                1 -> IcmMarkdownCodec.formatMasterPlan(
                    title = "E2E Plan",
                    goal = "Run all stages",
                    slices = listOf(
                        SliceSpec(index = 1, title = "Model", instructions = "Add model"),
                        SliceSpec(index = 2, title = "Service", instructions = "Add service")
                    )
                )
                2 -> "pass\nslice: 1 — Model\nfiles: Model.kt\nverify: ok"
                3 -> "pass\nslice: 2 — Service\nfiles: Service.kt\nverify: ok"
                4 -> "# Verify\nAll slices verified."
                else -> "pass\nall acceptance criteria satisfied"
            }
        }
        val (_, orchestrator) = buildRuntime(engine)
        val run = orchestrator.startAndRun(
            factory = factory,
            requestText = "Build complete feature",
            gatePolicy = GatePolicy.AUTO_PROCEED,
            runSlug = "e2e-demo"
        ).getOrThrow()

        assertEquals(RunStatus.ARCHIVED, run.status)
        assertNotNull(run.archivedPath)
        // 5 task sessions (spec, plan, slice1, slice2, verify) + 1 fresh judge session.
        assertEquals(6, engine.callCount.get())

        val archivedRuns = runArchiver.listArchivedRuns(factory.safeSlug)
        assertEquals(1, archivedRuns.size)
        assertEquals("e2e-demo", archivedRuns.first().runSlug)

        val archiveDir = File(workspaceStore.factoryDir(factory.safeSlug), archivedRuns.first().relativeArchiveDir)
        assertTrue(File(archiveDir, "run.json").exists())
        assertTrue(File(archiveDir, "audit.json").exists())
        assertTrue(File(archiveDir, "stages/01-spec/spec.md").exists())
        assertTrue(File(archiveDir, "stages/02-plan/master-plan.md").exists())
        assertTrue(File(archiveDir, "stages/03-implement/changes.md").exists())
        assertTrue(File(archiveDir, "stages/04-verify/verify.md").exists())

        // Active run cleared and stage output folders cleaned leaving .gitkeep.
        assertNull(runArchiver.getActiveRun(factory.safeSlug))
        for (stage in factory.stages) {
            val remaining = workspaceStore.stageOutputDir(factory.safeSlug, stage).list().orEmpty().toList()
            assertEquals(listOf(".gitkeep"), remaining)
        }
    }

    @Test
    fun leaseStore_sweepsExpiredOrphansAndBlocksConflictingActiveLease() = runBlocking {
        var nowMs = 10_000L
        val store = SubagentLeaseStore(
            leaseFile = File(tempRoot, "lease-unit.json"),
            defaultTtlMs = 45_000L,
            clock = { nowMs }
        )

        val first = store.acquire("run-1", "implement", "1", "worker-a")
        assertTrue(first.isSuccess)
        assertEquals(55_000L, first.getOrThrow().expiresAtMs)

        // Second worker denied while lease is active.
        val conflict = store.acquire("run-1", "implement", "2", "worker-b")
        assertTrue(conflict.isFailure)

        // Advance past expiry; orphan sweep clears it and worker-b succeeds.
        nowMs = 60_000L
        assertTrue(store.sweepExpiredLeases())
        assertNull(store.currentLease())

        val second = store.acquire("run-1", "implement", "2", "worker-b")
        assertTrue(second.isSuccess)
        assertTrue(store.release("worker-b"))
        assertNull(store.currentLease())
    }
}
