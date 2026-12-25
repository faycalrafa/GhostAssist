package com.ghostassist.app.llm

import com.ghostassist.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Stateless OpenAI-compatible HTTP/HTTPS inference engine.
 * Every call sends a strict single-turn `[system, user]` payload with zero carryover.
 * Supports cleartext HTTP LAN URLs (Ollama, LM Studio, vLLM), optional vision base64,
 * and `/models` endpoint discovery.
 */
class OpenAiCloudEngine(
    private var baseUrl: String = "https://api.openai.com/v1",
    private var apiKey: String = "",
    private var modelId: String = "gpt-4o-mini"
) : LlmEngine {

    private val TAG = "OpenAiCloudEngine"
    private val json = Json { ignoreUnknownKeys = true }
    @Volatile
    private var isReady = false

    override val maxContextTokens: Int
        get() = 128000

    override val isVisionCapable: Boolean
        get() = isReady

    fun updateConfig(baseUrl: String, apiKey: String, modelId: String) {
        this.baseUrl = baseUrl.trim().trimEnd('/')
        this.apiKey = apiKey.trim()
        this.modelId = modelId.trim()
        this.isReady = computeReadyState(this.baseUrl, this.apiKey)
        AppLogger.i(TAG, "Cloud config updated: url=${this.baseUrl}, model=${this.modelId}, ready=$isReady")
    }

    suspend fun fetchAvailableModels(rawBaseUrl: String, rawApiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            val cleanBase = rawBaseUrl.trim().trimEnd('/')
            if (cleanBase.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Base URL cannot be blank."))
            }
            val endpoint = if (cleanBase.endsWith("/models")) cleanBase else "$cleanBase/models"
            AppLogger.i(TAG, "Fetching models from: $endpoint")

            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    setRequestProperty("Accept", "application/json")
                    if (rawApiKey.isNotBlank()) {
                        setRequestProperty("Authorization", "Bearer ${rawApiKey.trim()}")
                    }
                }

                val responseCode = conn.responseCode
                if (responseCode !in 200..299) {
                    val errorMsg = conn.errorStream?.bufferedReader()?.use { it.readText() }
                        ?: "HTTP $responseCode"
                    AppLogger.w(TAG, "Fetching models failed with HTTP $responseCode: $errorMsg")
                    return@withContext Result.failure(IllegalStateException("HTTP $responseCode: $errorMsg"))
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val parsed = json.parseToJsonElement(body).jsonObject
                val dataArray = parsed["data"]?.jsonArray ?: parsed["models"]?.jsonArray
                val modelList = mutableListOf<String>()

                dataArray?.forEach { elem ->
                    val id = elem.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                    if (!id.isNullOrBlank()) {
                        modelList.add(id)
                    }
                }

                modelList.sort()
                AppLogger.i(TAG, "Successfully fetched ${modelList.size} models from $endpoint")
                Result.success(modelList)
            } catch (t: Throwable) {
                AppLogger.e(TAG, "Exception while fetching models from $endpoint: ${t.message}", t)
                Result.failure(t)
            } finally {
                try {
                    conn?.disconnect()
                } catch (t: Throwable) {
                    AppLogger.d(TAG, "Error disconnecting /models connection: ${t.message}")
                }
            }
        }

    override suspend fun initialize(modelPath: String?): Boolean = withContext(Dispatchers.IO) {
        isReady = computeReadyState(baseUrl, apiKey)
        isReady
    }

    override fun generateStream(
        prompt: String,
        systemInstruction: String?,
        imageBytes: ByteArray?,
        temperature: Float?
    ): Flow<String> = flow {
        if (apiKey.isBlank() && !isCleartextOrLanUrl(baseUrl)) {
            val msg = "Error: API key is missing for remote endpoint $baseUrl."
            AppLogger.w(TAG, msg)
            emit(msg)
            return@flow
        }

        val endpoint = "$baseUrl/chat/completions"
        AppLogger.i(TAG, "Starting stateless Cloud stream inference: model=$modelId endpoint=$endpoint")
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 15_000
            readTimeout = 45_000
            setRequestProperty("Content-Type", "application/json")
            if (apiKey.isNotEmpty()) {
                setRequestProperty("Authorization", "Bearer $apiKey")
            }
        }

        val requestPayload = buildSingleTurnPayload(
            modelId = modelId,
            prompt = prompt,
            systemInstruction = systemInstruction,
            imageBytes = imageBytes,
            temperature = temperature?.toDouble() ?: 0.7
        )

        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(requestPayload)
                writer.flush()
            }

            val responseCode = conn.responseCode
            if (responseCode !in 200..299) {
                val errorMsg = conn.errorStream?.bufferedReader()?.use { it.readText() }
                    ?: "HTTP $responseCode"
                AppLogger.e(TAG, "Cloud API request failed ($responseCode): $errorMsg")
                emit("Error ($responseCode): $errorMsg")
                return@flow
            }

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim() ?: continue
                    if (trimmed.isEmpty() || trimmed.startsWith(":")) continue
                    if (trimmed == "data: [DONE]") break

                    if (trimmed.startsWith("data:")) {
                        val dataJson = trimmed.substring(5).trim()
                        val content = extractDeltaContent(dataJson)
                        if (!content.isNullOrEmpty()) {
                            emit(content)
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            AppLogger.e(TAG, "Exception during Cloud streaming request: ${t.message}", t)
            emit("Connection error: ${t.message}")
        } finally {
            try {
                conn.disconnect()
            } catch (t: Throwable) {
                AppLogger.d(TAG, "Error disconnecting streaming connection: ${t.message}")
            }
        }
    }.flowOn(Dispatchers.IO)

    fun generateStreamWithMetrics(
        prompt: String,
        systemInstruction: String? = null,
        imageBytes: ByteArray? = null,
        temperature: Float? = null,
        onMetricsUpdated: ((InferenceMetrics) -> Unit)? = null
    ): Flow<String> = channelFlow {
        val startTime = System.currentTimeMillis()
        var firstTokenTime: Long? = null
        var tokenCount = 0

        generateStream(prompt, systemInstruction, imageBytes, temperature).collect { chunk ->
            if (firstTokenTime == null && chunk.isNotBlank()) {
                firstTokenTime = System.currentTimeMillis()
            }
            val words = chunk.split(Regex("\\s+")).count { it.isNotEmpty() }
            tokenCount += words.coerceAtLeast(1)
            val now = System.currentTimeMillis()
            val totalSec = ((now - (firstTokenTime ?: startTime)) / 1000.0).coerceAtLeast(0.001)
            onMetricsUpdated?.invoke(
                InferenceMetrics(
                    tokensPerSecond = (tokenCount / totalSec).toFloat(),
                    timeToFirstTokenMs = (firstTokenTime ?: now) - startTime,
                    tokenCount = tokenCount,
                    totalDurationMs = now - startTime,
                    activeBackend = "Cloud API ($modelId)",
                    modelName = modelId
                )
            )
            send(chunk)
        }
    }

    override suspend fun generate(
        prompt: String,
        systemInstruction: String?,
        imageBytes: ByteArray?,
        temperature: Float?
    ): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        generateStream(prompt, systemInstruction, imageBytes, temperature).collect { sb.append(it) }
        sb.toString()
    }

    override fun isLoaded(): Boolean = isReady

    override suspend fun unload() {
        AppLogger.d(TAG, "Unload requested for stateless cloud engine.")
    }

    private fun extractDeltaContent(dataJson: String): String? {
        return try {
            val parsed = json.parseToJsonElement(dataJson).jsonObject
            val delta = parsed["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject
            val contentElem = delta?.get("content")
            if (contentElem != null && contentElem !is JsonNull) {
                contentElem.jsonPrimitive.contentOrNull?.takeIf { it != "null" }
            } else {
                null
            }
        } catch (t: Throwable) {
            AppLogger.d(TAG, "Non-fatal SSE chunk parse issue: ${t.message}")
            null
        }
    }

    private fun computeReadyState(url: String, key: String): Boolean {
        return url.isNotBlank() && (key.isNotEmpty() || isCleartextOrLanUrl(url))
    }

    private fun isCleartextOrLanUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.startsWith("http://") ||
            lower.contains("localhost") ||
            lower.contains("127.0.0.1") ||
            lower.contains("192.168.") ||
            lower.contains("10.") ||
            lower.contains("172.")
    }

    companion object {
        /**
         * Builds a strictly stateless single-turn `[system, user]` JSON request body.
         */
        fun buildSingleTurnPayload(
            modelId: String,
            prompt: String,
            systemInstruction: String?,
            imageBytes: ByteArray? = null,
            temperature: Double = 0.7,
            maxTokens: Int = 1024
        ): String {
            val payload = buildJsonObject {
                put("model", modelId)
                put("stream", true)
                put("temperature", temperature)
                put("max_tokens", maxTokens)
                put("stop", buildJsonArray {
                    add(JsonPrimitive("<end_of_turn>"))
                    add(JsonPrimitive("<|end_of_turn|>"))
                    add(JsonPrimitive("<|eot_id|>"))
                    add(JsonPrimitive("<|im_end|>"))
                })
                put("messages", buildJsonArray {
                    if (!systemInstruction.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("role", "system")
                            put("content", systemInstruction.trim())
                        })
                    }
                    add(buildJsonObject {
                        put("role", "user")
                        if (imageBytes != null && imageBytes.isNotEmpty()) {
                            val base64Img = Base64.getEncoder().encodeToString(imageBytes)
                            val mimeType = if (
                                imageBytes.size > 8 &&
                                imageBytes[0] == 0x89.toByte() &&
                                imageBytes[1] == 0x50.toByte() &&
                                imageBytes[2] == 0x4E.toByte() &&
                                imageBytes[3] == 0x47.toByte()
                            ) {
                                "image/png"
                            } else {
                                "image/jpeg"
                            }
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "text")
                                    put("text", prompt)
                                })
                                add(buildJsonObject {
                                    put("type", "image_url")
                                    put("image_url", buildJsonObject {
                                        put("url", "data:$mimeType;base64,$base64Img")
                                    })
                                })
                            })
                        } else {
                            put("content", prompt)
                        }
                    })
                })
            }
            return payload.toString()
        }
    }
}
