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
 *
 * 兼容性处理：
 * - DeepSeek 官方新模型（deepseek-flash / deepseek-v4-pro 等）默认开启思考模式，会自动附带
 *   `thinking: {type: disabled}`（思考内容会占用 max_tokens、忽略 temperature，且 JSON Output 偶发返回空白）；
 *   旧别名 deepseek-chat 与 deepseek-reasoner 不强行关闭；
 * - JSON 模式（`response_format: json_object`）返回空白内容时，自动去掉 response_format 用普通模式重发一次
 *   （DeepSeek 的 JSON Output 在模型输出无法识别为 JSON 时会把内容替换为空格；提示词本身已要求只输出 JSON，
 *   上层 [com.kidsreader.app.domain.OutputParser] 也能处理 Markdown 代码块包裹）；
 * - 服务端不支持 response_format 返回 400 时，同样退回普通模式；
 * - 因 max_tokens 被截断（finish_reason=length）而空白时，普通模式重发会把 max_tokens 翻倍（上限 8192）。
 */
class OpenAiClient(
    private val http: OkHttpClient = defaultHttpClient(),
) : ChatCompleter {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = false }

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
        @SerialName("reasoning_content") val reasoningContent: String? = null,
    )

    /** 一次响应解析后的摘要：空白内容时用于给出可诊断的错误详情。 */
    private data class Completion(
        val content: String?,
        val finishReason: String?,
        val hadReasoning: Boolean,
        val choicesCount: Int,
        val errorDetail: String?,
    )

    /**
     * 发起一次对话补全，返回 assistant 的文本内容。
     * @param jsonMode 为 true 时附带 response_format={"type":"json_object"}；返回空白内容时自动用普通模式重发一次。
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

        return withContext(Dispatchers.IO) {
            val payload = buildChatRequestJson(config, messages, maxTokens, jsonMode)

            // 1) 按请求的 jsonMode 发送；若服务端因不支持 response_format 返回 400，则退回普通模式
            val firstBody: String = try {
                post(endpoint, apiKey, payload, callTimeoutSeconds)
            } catch (e: AiException) {
                val err = e.error
                if (jsonMode && err is AiError.BadRequest && err.message.contains("response_format", ignoreCase = true)) {
                    val plainPayload = buildChatRequestJson(config, messages, maxTokens, jsonMode = false)
                    post(endpoint, apiKey, plainPayload, callTimeoutSeconds)
                } else {
                    throw e
                }
            }

            val first = parseCompletion(firstBody)
            if (!first.content.isNullOrBlank()) return@withContext first.content.trim()

            val firstDetail = first.describeBlank()
            if (!jsonMode) {
                throw AiException(AiError.EmptyResponse(firstDetail))
            }

            // 2) JSON 模式返回空白：去掉 response_format 用普通模式重发一次（提示词已要求只输出 JSON）
            val retryMaxTokens = if (first.finishReason == "length") {
                (maxTokens * 2).coerceAtMost(MAX_TOKENS_CAP)
            } else {
                maxTokens
            }
            val fallbackPayload = buildChatRequestJson(config, messages, retryMaxTokens, jsonMode = false)
            val secondBody: String = try {
                post(endpoint, apiKey, fallbackPayload, callTimeoutSeconds)
            } catch (e: AiException) {
                throw AiException(AiError.EmptyResponse("$firstDetail；普通模式重发失败：${e.error.message}"))
            }
            val second = parseCompletion(secondBody)
            if (!second.content.isNullOrBlank()) return@withContext second.content.trim()

            val secondDetail = second.describeBlank()
            val detail = if (secondDetail == firstDetail) firstDetail else "$firstDetail；普通模式重发后：$secondDetail"
            throw AiException(AiError.EmptyResponse(detail))
        }
    }

    private fun post(endpoint: String, apiKey: String, payload: String, callTimeoutSeconds: Long): String {
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = http.newCall(request)
        call.timeout().timeout(callTimeoutSeconds, TimeUnit.SECONDS)
        return try {
            call.execute().use { resp ->
                val bodyText = resp.body.string()
                if (resp.code !in 200..299) {
                    throw AiException(AiWire.classifyHttpError(resp.code, bodyText))
                }
                bodyText
            }
        } catch (e: SocketTimeoutException) {
            throw AiException(AiError.Timeout(e.message ?: "连接或读取超时"))
        } catch (e: IOException) {
            throw AiException(AiError.Network(e.message ?: "IO 异常"))
        }
    }

    private fun parseCompletion(bodyText: String): Completion {
        val parsed = try {
            json.decodeFromString(ChatResponse.serializer(), bodyText)
        } catch (e: Exception) {
            throw AiException(AiError.Unknown(null, "响应不是合法的 Chat Completions JSON：${e.message}"))
        }
        val choice = parsed.choices?.firstOrNull()
        return Completion(
            content = choice?.message?.content,
            finishReason = choice?.finishReason,
            hadReasoning = !choice?.message?.reasoningContent.isNullOrBlank(),
            choicesCount = parsed.choices?.size ?: 0,
            errorDetail = parsed.error?.let { AiWire.extractErrorMessage(bodyText) },
        )
    }

    private fun Completion.describeBlank(): String = buildString {
        errorDetail?.let { append(it).append("；") }
        when {
            choicesCount == 0 -> append("choices 为空")
            hadReasoning -> append("content 为空（模型只返回了思考内容 reasoning_content）")
            content != null -> append("content 为空白（可能被 JSON Output 替换为空格）")
            else -> append("choices 为空或 content 为空")
        }
        if (!finishReason.isNullOrBlank()) {
            append("，finish_reason=").append(finishReason)
            if (finishReason == "length") append("（max_tokens 不足被截断）")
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
        private const val MAX_TOKENS_CAP = 8192

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}

/**
 * 构造 Chat Completions 请求体（JSON 字符串）。
 * 独立成 internal 函数便于单测直接断言请求体（例如 DeepSeek 新模型才附带 thinking 参数）。
 */
internal fun buildChatRequestJson(
    config: AiConfig,
    messages: List<ChatMessage>,
    maxTokens: Int,
    jsonMode: Boolean,
): String {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = false }
    val request = OpenAiClientRequest(
        model = config.model.trim(),
        messages = messages,
        temperature = config.temperature,
        maxTokens = maxTokens,
        responseFormat = if (jsonMode) mapOf("type" to "json_object") else null,
        thinking = if (AiWire.shouldDisableThinking(config.baseUrl, config.model)) {
            mapOf("type" to "disabled")
        } else {
            null
        },
    )
    return json.encodeToString(OpenAiClientRequest.serializer(), request)
}

@Serializable
private data class OpenAiClientRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double? = null,
    @SerialName("max_tokens") val maxTokens: Int? = null,
    @SerialName("response_format") val responseFormat: Map<String, String>? = null,
    val thinking: Map<String, String>? = null,
)
