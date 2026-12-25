package com.ghostassist.app.server

import com.ghostassist.app.domain.ArchivedRunEntry
import com.ghostassist.app.domain.IcmFactory
import com.ghostassist.app.domain.IcmRun
import com.ghostassist.app.domain.InferencePriority
import com.ghostassist.app.domain.SubagentAuditRecord
import com.ghostassist.app.icm.FactoryRepository
import com.ghostassist.app.icm.runtime.OrchestratorState
import com.ghostassist.app.icm.runtime.ThinOrchestrator
import com.ghostassist.app.llm.LlmSession
import com.ghostassist.app.llm.LlmSessionFactory
import com.ghostassist.app.util.AppLogger
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.Base64
import java.util.UUID

/** Safe host/port constraints for the localhost-only Ktor API server. */
object LocalServerConfig {
    const val DEFAULT_HOST = "127.0.0.1"
    const val DEFAULT_PORT = 8080
    const val MIN_PORT = 1024
    const val MAX_PORT = 65535

    fun sanitizePort(port: Int): Int = if (port in MIN_PORT..MAX_PORT) port else DEFAULT_PORT

    fun isLoopbackHost(host: String): Boolean {
        val normalized = host.trim().lowercase()
        return normalized == "127.0.0.1" || normalized == "localhost" || normalized == "::1"
    }

    fun validateBearer(authHeader: String?, expectedToken: String): Boolean {
        if (expectedToken.isBlank()) return true
        return !authHeader.isNullOrBlank() && authHeader.trim() == "Bearer $expectedToken"
    }
}

data class ParsedChatRequest(
    val systemInstruction: String,
    val userPrompt: String,
    val isStream: Boolean,
    val imageBytes: ByteArray? = null,
    val temperature: Float? = null
)

@Serializable
data class RunsSnapshotPayload(
    val activeRun: IcmRun? = null,
    val totalStages: Int = 0,
    val currentStageTitle: String = "",
    val auditRecords: List<SubagentAuditRecord> = emptyList(),
    val lastArchivedEntry: ArchivedRunEntry? = null,
    val lastError: String? = null
)

@Serializable
data class FactoriesListPayload(
    val factories: List<IcmFactory> = emptyList()
)

@Serializable
data class RunEventPayload(
    val eventType: String,
    val runId: String,
    val runSlug: String,
    val factorySlug: String,
    val status: String,
    val currentStageIndex: Int,
    val totalStages: Int,
    val currentStageTitle: String,
    val currentSliceIndex: Int?,
    val totalSlices: Int,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/** Pure-JVM JSON serialization & parsing helpers for [LocalHttpServer] routes. */
object LocalServerPayloads {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun buildModelsJson(modelId: String, createdSec: Long = System.currentTimeMillis() / 1000L): String =
        buildJsonObject {
            put("object", "list")
            put("data", buildJsonArray {
                add(buildJsonObject {
                    put("id", modelId)
                    put("object", "model")
                    put("created", createdSec)
                    put("owned_by", "ghostassist")
                })
            })
        }.toString()

    fun buildChatCompletionJson(id: String, createdSec: Long, modelId: String, content: String): String =
        buildJsonObject {
            put("id", id)
            put("object", "chat.completion")
            put("created", createdSec)
            put("model", modelId)
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("index", 0)
                    put("message", buildJsonObject {
                        put("role", "assistant")
                        put("content", content)
                    })
                    put("finish_reason", "stop")
                })
            })
        }.toString()

    fun buildChatChunkJson(id: String, createdSec: Long, modelId: String, deltaContent: String): String =
        buildJsonObject {
            put("id", id)
            put("object", "chat.completion.chunk")
            put("created", createdSec)
            put("model", modelId)
            put("choices", buildJsonArray {
                add(buildJsonObject {
                    put("index", 0)
                    put("delta", buildJsonObject { put("content", deltaContent) })
                    put("finish_reason", null as String?)
                })
            })
        }.toString()

    fun buildFactoriesJson(factories: List<IcmFactory>): String =
        json.encodeToString(FactoriesListPayload(factories = factories))

    fun buildRunsJson(state: OrchestratorState): String = json.encodeToString(
        RunsSnapshotPayload(
            activeRun = state.activeRun,
            totalStages = state.totalStages,
            currentStageTitle = state.currentStageTitle,
            auditRecords = state.auditRecords,
            lastArchivedEntry = state.lastArchivedEntry,
            lastError = state.lastError
        )
    )

    fun buildRunEventJson(state: OrchestratorState, eventType: String = "run_state"): String? {
        val run = state.activeRun ?: return null
        return json.encodeToString(
            RunEventPayload(
                eventType = eventType,
                runId = run.runId,
                runSlug = run.runSlug,
                factorySlug = run.factorySlug,
                status = run.status.name,
                currentStageIndex = run.currentStageIndex,
                totalStages = state.totalStages,
                currentStageTitle = state.currentStageTitle,
                currentSliceIndex = run.currentSliceIndex,
                totalSlices = run.totalSlices,
                message = run.statusMessage
            )
        )
    }

    fun parseChatRequest(bodyText: String): Result<ParsedChatRequest> = try {
        val parsed = json.parseToJsonElement(bodyText).jsonObject
        val isStream = parsed["stream"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
        val temperature = parsed["temperature"]?.jsonPrimitive?.content?.toFloatOrNull()
        val messages = parsed["messages"]?.jsonArray ?: JsonArray(emptyList())

        var systemInstruction = ""
        val userBuilder = StringBuilder()
        var imageBytes: ByteArray? = null

        for (msgElement in messages) {
            val msg = msgElement.jsonObject
            when (msg["role"]?.jsonPrimitive?.content.orEmpty()) {
                "system" -> {
                    val content = msg["content"]?.jsonPrimitive?.content.orEmpty()
                    if (content.isNotBlank()) {
                        systemInstruction = if (systemInstruction.isBlank()) content else "$systemInstruction\n$content"
                    }
                }
                "user" -> {
                    val contentElement = msg["content"]
                    if (contentElement is JsonArray) {
                        for (part in contentElement) {
                            val partObj = part.jsonObject
                            when (partObj["type"]?.jsonPrimitive?.content) {
                                "text" -> {
                                    val txt = partObj["text"]?.jsonPrimitive?.content.orEmpty()
                                    if (txt.isNotEmpty()) {
                                        if (userBuilder.isNotEmpty()) userBuilder.append('\n')
                                        userBuilder.append(txt)
                                    }
                                }
                                "image_url" -> {
                                    val url = partObj["image_url"]?.jsonObject?.get("url")?.jsonPrimitive?.content
                                    val commaIdx = url?.takeIf { it.startsWith("data:image") }?.indexOf(',') ?: -1
                                    if (commaIdx != -1) {
                                        val b64 = url!!.substring(commaIdx + 1).replace("\n", "").replace("\r", "")
                                        imageBytes = Base64.getDecoder().decode(b64)
                                    }
                                }
                            }
                        }
                    } else {
                        val txt = contentElement?.jsonPrimitive?.content.orEmpty()
                        if (txt.isNotEmpty()) {
                            if (userBuilder.isNotEmpty()) userBuilder.append('\n')
                            userBuilder.append(txt)
                        }
                    }
                }
            }
        }
        Result.success(ParsedChatRequest(systemInstruction, userBuilder.toString(), isStream, imageBytes, temperature))
    } catch (t: Throwable) {
        Result.failure(t)
    }
}

/**
 * Localhost-only Ktor CIO server exposing OpenAI-compatible inference endpoints backed by
 * [LlmSessionFactory] fresh zero-history sessions, plus read/SSE endpoints for ICM Factories & Runs.
 */
class LocalHttpServer(
    private val sessionFactory: LlmSessionFactory,
    port: Int = LocalServerConfig.DEFAULT_PORT,
    private val bearerToken: String = "",
    private val activeModelNameProvider: () -> String = { "ghostassist-local" },
    private val factoryRepository: FactoryRepository? = null,
    private val orchestrator: ThinOrchestrator? = null
) {
    val boundPort: Int = LocalServerConfig.sanitizePort(port)
    private var server: EmbeddedServer<*, *>? = null
    val isRunning: Boolean get() = server != null

    fun start(): Boolean {
        if (server != null) {
            AppLogger.w(TAG, "Local server already running on ${LocalServerConfig.DEFAULT_HOST}:$boundPort.")
            return true
        }
        return try {
            AppLogger.i(TAG, "Starting GhostAssist HTTP server on ${LocalServerConfig.DEFAULT_HOST}:$boundPort...")
            server = embeddedServer(CIO, host = LocalServerConfig.DEFAULT_HOST, port = boundPort) {
                install(ContentNegotiation) { json(LocalServerPayloads.json) }
                install(CORS) {
                    anyHost()
                    allowHeader("Authorization")
                    allowHeader("Content-Type")
                }
                configureRouting()
            }.start(wait = false)
            AppLogger.i(TAG, "GhostAssist HTTP server bound to http://${LocalServerConfig.DEFAULT_HOST}:$boundPort")
            true
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Failed starting local HTTP server on port $boundPort: ${t.message}", t)
            server = null
            false
        }
    }

    fun stop() {
        try {
            AppLogger.i(TAG, "Stopping GhostAssist local HTTP server...")
            server?.stop(gracePeriodMillis = 500, timeoutMillis = 1500)
            server = null
            AppLogger.i(TAG, "GhostAssist local HTTP server stopped.")
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Error stopping local HTTP server: ${t.message}", t)
            server = null
        }
    }

    private suspend fun ApplicationCall.requireAuthorized(): Boolean {
        if (LocalServerConfig.validateBearer(request.header("Authorization"), bearerToken)) return true
        respond(HttpStatusCode.Unauthorized, "Invalid or missing Bearer token.")
        return false
    }

    private inline fun <T> withFreshSession(ownerId: String, block: (LlmSession) -> T): T {
        val session = sessionFactory.createFreshSession(
            purpose = "local-api",
            ownerId = ownerId,
            priority = InferencePriority.INTERACTIVE,
            forceNoThinking = true
        )
        return try {
            block(session)
        } finally {
            session.dispose()
        }
    }

    private fun Application.configureRouting() {
        routing {
            get("/v1/models") {
                try {
                    if (!call.requireAuthorized()) return@get
                    call.respondText(LocalServerPayloads.buildModelsJson(activeModelNameProvider()), ContentType.Application.Json)
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Error handling GET /v1/models: ${t.message}", t)
                    call.respond(HttpStatusCode.InternalServerError, t.message ?: "Internal server error")
                }
            }

            post("/v1/chat/completions") {
                val completionId = "chatcmpl-" + UUID.randomUUID().toString().take(12)
                try {
                    if (!call.requireAuthorized()) return@post
                    val req = LocalServerPayloads.parseChatRequest(call.receiveText()).getOrElse { err ->
                        AppLogger.w(TAG, "Malformed JSON chat request: ${err.message}", err)
                        call.respond(HttpStatusCode.BadRequest, "Malformed JSON request.")
                        return@post
                    }
                    val modelId = activeModelNameProvider()
                    val createdSec = System.currentTimeMillis() / 1000L

                    if (req.isStream) {
                        call.response.header("Content-Type", "text/event-stream")
                        call.response.header("Cache-Control", "no-cache")
                        call.response.header("Connection", "keep-alive")
                        call.respondTextWriter(ContentType.Text.EventStream) {
                            withFreshSession(completionId) { session ->
                                session.generateStream(req.userPrompt, req.systemInstruction, req.imageBytes, req.temperature)
                                    .collect { token ->
                                        val chunk = LocalServerPayloads.buildChatChunkJson(completionId, createdSec, modelId, token)
                                        write("data: $chunk\n\n")
                                        flush()
                                    }
                                write("data: [DONE]\n\n")
                                flush()
                            }
                        }
                    } else {
                        val content = withFreshSession(completionId) { session ->
                            session.generate(req.userPrompt, req.systemInstruction, req.imageBytes, req.temperature)
                        }
                        val jsonBody = LocalServerPayloads.buildChatCompletionJson(completionId, createdSec, modelId, content)
                        call.respondText(jsonBody, ContentType.Application.Json)
                    }
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Error handling POST /v1/chat/completions: ${t.message}", t)
                    call.respond(HttpStatusCode.InternalServerError, t.message ?: "Inference failed")
                }
            }

            get("/api/v1/factories") {
                try {
                    if (!call.requireAuthorized()) return@get
                    val list = factoryRepository?.refresh().orEmpty()
                    call.respondText(LocalServerPayloads.buildFactoriesJson(list), ContentType.Application.Json)
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Error handling GET /api/v1/factories: ${t.message}", t)
                    call.respond(HttpStatusCode.InternalServerError, t.message ?: "Failed listing factories")
                }
            }

            get("/api/v1/runs") {
                try {
                    if (!call.requireAuthorized()) return@get
                    val snapshot = orchestrator?.state?.value ?: OrchestratorState()
                    call.respondText(LocalServerPayloads.buildRunsJson(snapshot), ContentType.Application.Json)
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Error handling GET /api/v1/runs: ${t.message}", t)
                    call.respond(HttpStatusCode.InternalServerError, t.message ?: "Failed reading runs")
                }
            }

            get("/api/v1/runs/{id}/events") {
                try {
                    if (!call.requireAuthorized()) return@get
                    val targetId = call.parameters["id"].orEmpty().trim()
                    val runner = orchestrator
                    if (runner == null) {
                        call.respond(HttpStatusCode.ServiceUnavailable, "ICM orchestrator not initialized.")
                        return@get
                    }
                    call.response.header("Content-Type", "text/event-stream")
                    call.response.header("Cache-Control", "no-cache")
                    call.response.header("Connection", "keep-alive")
                    call.respondTextWriter(ContentType.Text.EventStream) {
                        runner.state.collect { state ->
                            val run = state.activeRun ?: return@collect
                            val matches = targetId.isEmpty() || targetId == "active" ||
                                run.runId == targetId || run.runSlug == targetId
                            if (matches) {
                                val data = LocalServerPayloads.buildRunEventJson(state) ?: return@collect
                                write("event: run_state\n")
                                write("data: $data\n\n")
                                flush()
                            }
                        }
                    }
                } catch (t: Throwable) {
                    AppLogger.e(TAG, "Error streaming SSE for /api/v1/runs/{id}/events: ${t.message}", t)
                }
            }
        }
    }

    companion object {
        private const val TAG = "LocalHttpServer"
    }
}
