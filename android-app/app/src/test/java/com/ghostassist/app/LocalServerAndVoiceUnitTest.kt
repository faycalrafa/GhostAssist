package com.ghostassist.app

import com.ghostassist.app.domain.GatePolicy
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.IcmStage
import com.ghostassist.app.domain.RunStatus
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.icm.runtime.OrchestratorState
import com.ghostassist.app.server.FactoriesListPayload
import com.ghostassist.app.server.LocalServerConfig
import com.ghostassist.app.server.LocalServerPayloads
import com.ghostassist.app.server.RunEventPayload
import com.ghostassist.app.server.RunsSnapshotPayload
import com.ghostassist.app.voice.WakeWordTrigger
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalServerAndVoiceUnitTest {

    @Test
    fun wakeWordTriggerNormalizesAndMatchesKnownPhrases() {
        assertEquals("hey_ghost", WakeWordTrigger.normalizeKeyword("  @Hey-Ghost! "))
        assertEquals(WakeWordTrigger.Ghost, WakeWordTrigger.fromKeyword("@hey_ghost"))
        assertEquals(WakeWordTrigger.Ghost, WakeWordTrigger.fromKeyword("Ghost"))
        assertEquals(WakeWordTrigger.Computer, WakeWordTrigger.fromKeyword("  @COMPUTER  "))
        assertEquals(WakeWordTrigger.HeyTamim, WakeWordTrigger.fromKeyword("Hey Tamim"))

        assertTrue(WakeWordTrigger.matches("hey-ghost", WakeWordTrigger.Ghost))
        assertFalse(WakeWordTrigger.matches("computer", WakeWordTrigger.Ghost))
        assertFalse(WakeWordTrigger.matches("   ", WakeWordTrigger.Custom("")))

        val custom = WakeWordTrigger.fromKeyword("@Wake Up-Atlas!")
        assertTrue(custom is WakeWordTrigger.Custom)
        assertEquals("wake_up_atlas", custom.keyword)
    }

    @Test
    fun localServerPortAndHostConfigAreSafe() {
        assertEquals(8080, LocalServerConfig.sanitizePort(8080))
        assertEquals(9001, LocalServerConfig.sanitizePort(9001))
        assertEquals(LocalServerConfig.DEFAULT_PORT, LocalServerConfig.sanitizePort(80))
        assertEquals(LocalServerConfig.DEFAULT_PORT, LocalServerConfig.sanitizePort(-5))
        assertEquals(LocalServerConfig.DEFAULT_PORT, LocalServerConfig.sanitizePort(70000))

        assertTrue(LocalServerConfig.isLoopbackHost("127.0.0.1"))
        assertTrue(LocalServerConfig.isLoopbackHost("localhost"))
        assertTrue(LocalServerConfig.isLoopbackHost("::1"))
        assertFalse(LocalServerConfig.isLoopbackHost("0.0.0.0"))
        assertFalse(LocalServerConfig.isLoopbackHost("192.168.1.25"))

        assertTrue(LocalServerConfig.validateBearer(null, ""))
        assertFalse(LocalServerConfig.validateBearer(null, "secret-token"))
        assertFalse(LocalServerConfig.validateBearer("Bearer wrong", "secret-token"))
        assertTrue(LocalServerConfig.validateBearer("Bearer secret-token", "secret-token"))
    }

    @Test
    fun openAiModelsAndChatPayloadsSerializeCorrectly() {
        val modelsJson = LocalServerPayloads.buildModelsJson("gemma-4-local", createdSec = 1700000000L)
        val modelsObj = LocalServerPayloads.json.parseToJsonElement(modelsJson).jsonObject
        assertEquals("list", modelsObj["object"]?.jsonPrimitive?.content)
        val firstModel = modelsObj["data"]!!.jsonArray[0].jsonObject
        assertEquals("gemma-4-local", firstModel["id"]?.jsonPrimitive?.content)
        assertEquals("ghostassist", firstModel["owned_by"]?.jsonPrimitive?.content)

        val completionJson = LocalServerPayloads.buildChatCompletionJson(
            id = "chatcmpl-test1",
            createdSec = 1700000001L,
            modelId = "gemma-4-local",
            content = "Hello from GhostAssist"
        )
        val compObj = LocalServerPayloads.json.parseToJsonElement(completionJson).jsonObject
        assertEquals("chat.completion", compObj["object"]?.jsonPrimitive?.content)
        val choiceMsg = compObj["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject
        assertEquals("assistant", choiceMsg["role"]?.jsonPrimitive?.content)
        assertEquals("Hello from GhostAssist", choiceMsg["content"]?.jsonPrimitive?.content)

        val chunkJson = LocalServerPayloads.buildChatChunkJson(
            id = "chatcmpl-test1",
            createdSec = 1700000001L,
            modelId = "gemma-4-local",
            deltaContent = "Hello"
        )
        val chunkObj = LocalServerPayloads.json.parseToJsonElement(chunkJson).jsonObject
        assertEquals("chat.completion.chunk", chunkObj["object"]?.jsonPrimitive?.content)
        assertEquals(
            "Hello",
            chunkObj["choices"]!!.jsonArray[0].jsonObject["delta"]!!.jsonObject["content"]?.jsonPrimitive?.content
        )
    }

    @Test
    fun parseChatRequestHandlesMessagesAndInvalidJson() {
        val validBody = """
            {
              "stream": true,
              "temperature": 0.3,
              "messages": [
                {"role": "system", "content": "Be concise."},
                {"role": "user", "content": "Summarize this."}
              ]
            }
        """.trimIndent()
        val parsed = LocalServerPayloads.parseChatRequest(validBody).getOrThrow()
        assertTrue(parsed.isStream)
        assertEquals(0.3f, parsed.temperature)
        assertEquals("Be concise.", parsed.systemInstruction)
        assertEquals("Summarize this.", parsed.userPrompt)
        assertNull(parsed.imageBytes)

        val malformed = LocalServerPayloads.parseChatRequest("{not valid json")
        assertTrue(malformed.isFailure)
    }

    @Test
    fun icmFactoriesRunsAndEventPayloadsRoundTrip() {
        val factory = IcmFactory(
            slug = "deep-research",
            name = "Deep Research Factory",
            description = "Structured research pipeline",
            stages = listOf(IcmStage(id = "scope", order = 1, title = "Scope", instructions = "Define scope"))
        )
        val factoriesJson = LocalServerPayloads.buildFactoriesJson(listOf(factory))
        val decodedFactories = LocalServerPayloads.json.decodeFromString<FactoriesListPayload>(factoriesJson)
        assertEquals(1, decodedFactories.factories.size)
        assertEquals("deep-research", decodedFactories.factories[0].slug)

        val run = IcmRun(
            runId = "run-42",
            runSlug = "battery-study",
            factorySlug = "deep-research",
            requestText = "Compare solid state cells",
            gatePolicy = GatePolicy.AUTO_PROCEED,
            status = RunStatus.RUNNING,
            currentStageIndex = 1,
            currentSliceIndex = 2,
            totalSlices = 4,
            statusMessage = "Running slice 2/4"
        )
        val audit = SubagentAuditRecord(
            runId = "run-42",
            stageId = "synthesize",
            sliceIndex = 2,
            sessionId = "subagent-2-abcd1234",
            loadedInputs = listOf("scope.md"),
            estimatedTokens = 1200,
            maxContextTokens = 8000,
            durationMs = 850L,
            passed = true,
            verdictSummary = "pass"
        )
        val state = OrchestratorState(
            activeRun = run,
            totalStages = 4,
            currentStageTitle = "Synthesize",
            auditRecords = listOf(audit)
        )

        val runsJson = LocalServerPayloads.buildRunsJson(state)
        val decodedRuns = LocalServerPayloads.json.decodeFromString<RunsSnapshotPayload>(runsJson)
        assertNotNull(decodedRuns.activeRun)
        assertEquals("run-42", decodedRuns.activeRun?.runId)
        assertEquals(1, decodedRuns.auditRecords.size)
        assertEquals("subagent-2-abcd1234", decodedRuns.auditRecords[0].sessionId)

        val eventJson = LocalServerPayloads.buildRunEventJson(state)
        assertNotNull(eventJson)
        val decodedEvent = LocalServerPayloads.json.decodeFromString<RunEventPayload>(eventJson!!)
        assertEquals("run_state", decodedEvent.eventType)
        assertEquals("run-42", decodedEvent.runId)
        assertEquals("RUNNING", decodedEvent.status)
        assertEquals(2, decodedEvent.currentSliceIndex)
        assertEquals(4, decodedEvent.totalSlices)
        assertNull(LocalServerPayloads.buildRunEventJson(OrchestratorState()))
    }
}
