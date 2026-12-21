package com.kidsreader.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * OpenAI 兼容的 Chat Completions 客户端（/v1/chat/completions）。
 * 所有失败统一抛 [AiException]，其 error 为分类后的 [AiError]，便于 UI 直接展示与决定是否重试。
 */
class OpenAiClient(
    private val http: OkHttpClient = defaultHttpClient(),
) : ChatCompleter {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = false }

    @Serializable
    private data class ChatRequest(
        val model: String,
        val messages: List<ChatMessage>,
        val temperature: Double? = null,
        @SerialName("max_tokens") val maxTokens: Int? = null,
        @SerialName("response_format") val responseFormat: Map<String, String>? = null,
    )

    @Serializable
    private data class ChatResponse(
        val choices: List<Choice>? = null,
        val error: JsonElement? = null,
    )

    @Serializable
    private data class Choice(
        val message: Message? = null,
        @SerialName("finish_reason") val finishReason: String? = null,
    )

    @Serializable
    private data class Message(
        val role: String? = null,
        val content: String? = null,
    )

    /**
     * 发起一次对话补全，返回 assistant 的文本内容。
     * @param jsonMode 为 true 时附带 response_format={"type":"json_object"}（模型不支持时服务端会返回 400）。
     */
    override suspend fun chat(
        config: AiConfig,
        apiKey: String,
        messages: List<ChatMessage>,
        maxTokens: Int,
        jsonMode: Boolean,
        callTimeoutSeconds: Long,
    ): String {
        if (config.baseUrl.isBlank() || config.model.isBlank()) {
            throw AiException(AiError.NotConfigured("请先填写 Base URL 和模型名"))
        }
        if (apiKey.isBlank()) {
            throw AiException(AiError.NotConfigured("请先填写 API Key"))
        }
        val endpoint = AiWire.chatEndpoint(config.baseUrl)
        if (endpoint.isEmpty()) {
            throw AiException(AiError.NotConfigured("Base URL 需要以 http:// 或 https:// 开头"))
        }

        val payload = json.encodeToString(
            ChatRequest.serializer(),
            ChatRequest(
                model = config.model.trim(),
                messages = messages,
                temperature = config.temperature,
                maxTokens = maxTokens,
                responseFormat = if (jsonMode) mapOf("type" to "json_object") else null,
            ),
        )

        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val call = http.newCall(request)
            call.timeout().timeout(callTimeoutSeconds, TimeUnit.SECONDS)
            val (code, bodyText) = try {
                call.execute().use { resp -> resp.code to resp.body.string() }
            } catch (e: SocketTimeoutException) {
                throw AiException(AiError.Timeout(e.message ?: "连接或读取超时"))
            } catch (e: IOException) {
                throw AiException(AiError.Network(e.message ?: "IO 异常"))
            }

            if (code !in 200..299) {
                throw AiException(AiWire.classifyHttpError(code, bodyText))
            }

            val parsed = try {
                json.decodeFromString(ChatResponse.serializer(), bodyText)
            } catch (e: Exception) {
                throw AiException(AiError.Unknown(code, "响应不是合法的 Chat Completions JSON：${e.message}"))
            }
            val content = parsed.choices?.firstOrNull()?.message?.content
            if (content.isNullOrBlank()) {
                val errDetail = parsed.error?.let { AiWire.extractErrorMessage(bodyText) }
                throw AiException(AiError.EmptyResponse(errDetail ?: "choices 为空或 content 为空"))
            }
            content.trim()
        }
    }

    /** 连接测试：发一条极短消息，验证地址 / Key / 模型名是否都可用。 */
    suspend fun testConnection(config: AiConfig, apiKey: String, callTimeoutSeconds: Long = 30): String =
        chat(
            config = config,
            apiKey = apiKey,
            messages = listOf(ChatMessage("user", "这是一次连接测试，请只回复两个字：成功")),
            maxTokens = 32,
            jsonMode = false,
            callTimeoutSeconds = callTimeoutSeconds,
        )

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
