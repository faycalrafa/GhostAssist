package com.ghostassist.app

import com.ghostassist.app.domain.InferencePriority
import com.ghostassist.app.llm.GpuInferenceGate
import com.ghostassist.app.llm.LlmEngine
import com.ghostassist.app.llm.LlmSessionFactory
import com.ghostassist.app.llm.OpenAiCloudEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

class LlmSessionIsolationUnitTest {

    private class FakeLlmEngine(
        private val responseProvider: suspend (prompt: String, system: String?) -> String = { p, s ->
            "reply:$p|sys:${s.orEmpty()}"
        },
        private val streamChunksProvider: (prompt: String, system: String?) -> List<String> = { p, _ ->
            listOf(p)
        }
    ) : LlmEngine {
        val calls: MutableList<Pair<String, String?>> = Collections.synchronizedList(mutableListOf())
        val activeConcurrency = AtomicInteger(0)
        val maxObservedConcurrency = AtomicInteger(0)

        override suspend fun initialize(modelPath: String?): Boolean = true

        override fun generateStream(
            prompt: String,
            systemInstruction: String?,
            imageBytes: ByteArray?,
            temperature: Float?
        ): Flow<String> = flow {
            calls.add(prompt to systemInstruction)
            val current = activeConcurrency.incrementAndGet()
            updateMax(current)
            try {
                for (chunk in streamChunksProvider(prompt, systemInstruction)) {
                    delay(10)
                    emit(chunk)
                }
            } finally {
                activeConcurrency.decrementAndGet()
            }
        }

        override suspend fun generate(
            prompt: String,
            systemInstruction: String?,
            imageBytes: ByteArray?,
            temperature: Float?
        ): String {
            calls.add(prompt to systemInstruction)
            val current = activeConcurrency.incrementAndGet()
            updateMax(current)
            try {
                delay(20)
                return responseProvider(prompt, systemInstruction)
            } finally {
                activeConcurrency.decrementAndGet()
            }
        }

        override fun isLoaded(): Boolean = true
        override suspend fun unload() = Unit

        private fun updateMax(current: Int) {
            while (true) {
                val prev = maxObservedConcurrency.get()
                if (current <= prev || maxObservedConcurrency.compareAndSet(prev, current)) break
            }
        }
    }

    @Test
    fun distinctSessionIdsAndZeroCarryover() = runBlocking {
        val fakeEngine = FakeLlmEngine()
        val factory = LlmSessionFactory { fakeEngine }

        val sessionA = factory.createFreshSession(
            purpose = "slice",
            ownerId = "slice-1",
            priority = InferencePriority.BACKGROUND_SUBAGENT
        )
        val sessionB = factory.createFreshSession(
            purpose = "slice",
            ownerId = "slice-2",
            priority = InferencePriority.BACKGROUND_SUBAGENT
        )

        assertNotEquals(sessionA.sessionId, sessionB.sessionId)
        assertFalse(sessionA.isDisposed)
        assertFalse(sessionB.isDisposed)

        val outA = sessionA.generate("ALPHA_SECRET", "SYS_A")
        val outB = sessionB.generate("BETA_TASK", "SYS_B")

        assertEquals("reply:ALPHA_SECRET|sys:SYS_A", outA)
        assertEquals("reply:BETA_TASK|sys:SYS_B", outB)
        assertFalse(outB.contains("ALPHA_SECRET"))
        assertEquals(2, fakeEngine.calls.size)
        assertEquals("ALPHA_SECRET" to "SYS_A", fakeEngine.calls[0])
        assertEquals("BETA_TASK" to "SYS_B", fakeEngine.calls[1])
    }

    @Test
    fun disposedSessionThrowsOnGenerateAndStream() = runBlocking {
        val fakeEngine = FakeLlmEngine()
        val factory = LlmSessionFactory { fakeEngine }
        val session = factory.createFreshSession(purpose = "verify", ownerId = "owner-1")

        session.dispose()
        assertTrue(session.isDisposed)

        try {
            session.generate("after dispose", "sys")
            fail("Expected IllegalStateException on disposed session.generate()")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("disposed"))
        }

        try {
            session.generateStream("after dispose", "sys").toList()
            fail("Expected IllegalStateException on disposed session.generateStream()")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("disposed"))
        }

        assertEquals(0, fakeEngine.calls.size)
    }

    @Test
    fun gpuInferenceGateEnforcesMutualExclusion() = runBlocking {
        val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)

        val jobs = (1..6).map { idx ->
            async {
                GpuInferenceGate.withLock(
                    callerTag = "job-$idx",
                    priority = if (idx % 2 == 0) InferencePriority.INTERACTIVE else InferencePriority.BACKGROUND_SUBAGENT
                ) {
                    val now = active.incrementAndGet()
                    while (true) {
                        val prev = maxActive.get()
                        if (now <= prev || maxActive.compareAndSet(prev, now)) break
                    }
                    delay(15)
                    active.decrementAndGet()
                    idx
                }
            }
        }

        val results = jobs.awaitAll()
        assertEquals(listOf(1, 2, 3, 4, 5, 6), results)
        assertEquals(1, maxActive.get())
        assertFalse(GpuInferenceGate.isBusy)
        assertEquals(0, GpuInferenceGate.waitingWorkersCount)
    }

    @Test
    fun sessionsSerializeThroughGpuInferenceGate() = runBlocking {
        val fakeEngine = FakeLlmEngine()
        val factory = LlmSessionFactory { fakeEngine }

        val jobs = (1..4).map { idx ->
            async {
                val session = factory.createFreshSession(purpose = "fanout", ownerId = "slice-$idx")
                try {
                    session.generate("prompt-$idx", "sys")
                } finally {
                    session.dispose()
                }
            }
        }

        jobs.awaitAll()
        assertEquals(1, fakeEngine.maxObservedConcurrency.get())
        assertEquals(4, fakeEngine.calls.size)
    }

    @Test
    fun sanitizeNoThinkingStripsBlocksAndControlTokens() = runBlocking {
        val raw = "<think>internal chain\nof thought</think>Final answer<|im_end|><end_of_turn>"
        assertEquals("Final answer", LlmSessionFactory.sanitizeNoThinking(raw))

        val unclosed = "Visible<THINK>hidden reasoning never closed"
        assertEquals("Visible", LlmSessionFactory.sanitizeNoThinking(unclosed))

        val fakeEngine = FakeLlmEngine(
            responseProvider = { _, _ -> "<think>secret reasoning</think>Clean Output<eos>" },
            streamChunksProvider = { _, _ ->
                listOf("Hel", "<thi", "nk>hidden ", "step</th", "ink>lo<|eot_id|>", "!")
            }
        )
        val factory = LlmSessionFactory { fakeEngine }

        val noThinkSession = factory.createFreshSession("cmd", "fix", forceNoThinking = true)
        assertEquals("Clean Output", noThinkSession.generate("p", "s"))
        val streamed = noThinkSession.generateStream("p", "s").toList().joinToString("")
        assertEquals("Hello!", streamed)

        val rawSession = factory.createFreshSession("debug", "dev", forceNoThinking = false)
        assertEquals("<think>secret reasoning</think>Clean Output<eos>", rawSession.generate("p", "s"))
    }

    @Test
    fun openAiCloudPayloadIsStrictSingleTurn() {
        val payloadJson = OpenAiCloudEngine.buildSingleTurnPayload(
            modelId = "gpt-4o-mini",
            prompt = "Translate hello to French",
            systemInstruction = "Output only the translation."
        )
        val root = Json.parseToJsonElement(payloadJson).jsonObject
        val messages = root["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("Translate hello to French", messages[1].jsonObject["content"]!!.jsonPrimitive.content)
    }
}
