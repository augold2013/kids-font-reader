package com.kidsreader.app.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 纯函数：URL 归一化与错误分类，不依赖 Android / 网络，可直接 JVM 单测。
 */
object AiWire {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * 把用户填写的 Base URL 归一化成 chat/completions 的完整地址：
     * - `https://api.openai.com/v1`         -> `https://api.openai.com/v1/chat/completions`
     * - `https://api.openai.com`            -> `https://api.openai.com/v1/chat/completions`
     * - `https://host/compatible-mode/v1`   -> `https://host/compatible-mode/v1/chat/completions`
     * - 已以 `/chat/completions` 结尾        -> 原样返回
     */
    fun chatEndpoint(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return ""
        if (trimmed.endsWith("/chat/completions")) return trimmed
        val afterScheme = trimmed.substringAfter("://")
        val hasPath = afterScheme.contains('/')
        return when {
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            hasPath -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }

    fun isValidBaseUrl(baseUrl: String): Boolean = chatEndpoint(baseUrl).isNotEmpty()

    /** 是否为 DeepSeek 官方接口域名（用于附带 DeepSeek 专属参数，如关闭思考模式）。 */
    fun isDeepSeekHost(baseUrl: String): Boolean {
        val trimmed = baseUrl.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return false
        val host = trimmed.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
        return host == "deepseek.com" || host.endsWith(".deepseek.com")
    }

    /**
     * 是否需要在请求里关闭 DeepSeek 思考模式（`thinking: {type: disabled}`）：
     * DeepSeek 官方新模型（deepseek-flash / deepseek-v4-pro 等）默认开启思考模式，思考内容会占用 max_tokens、
     * 忽略 temperature，且 JSON Output 偶发返回空白；旧别名 deepseek-chat 本身即非思考模式，deepseek-reasoner
     * 是用户主动选择思考模式，这两者不强行关闭。
     */
    fun shouldDisableThinking(baseUrl: String, model: String): Boolean {
        if (!isDeepSeekHost(baseUrl)) return false
        val m = model.trim().lowercase()
        if (m.isEmpty()) return false
        if (m == "deepseek-chat" || m.startsWith("deepseek-reasoner")) return false
        return true
    }

    fun classifyHttpError(code: Int, body: String): AiError {
        val detail = extractErrorMessage(body)
        return when (code) {
            400, 422 -> AiError.BadRequest(detail)
            401, 403 -> AiError.Unauthorized(detail)
            404 -> AiError.NotFound(detail)
            408 -> AiError.Timeout(detail)
            429 -> AiError.QuotaOrRateLimit(detail)
            in 500..599 -> AiError.ServerError(code, detail)
            else -> AiError.Unknown(code, detail)
        }
    }

    /** 尽量从 OpenAI 风格错误体中取 message；取不到就用原文截断。 */
    fun extractErrorMessage(body: String): String {
        val raw = body.trim()
        if (raw.isEmpty()) return "（无响应内容）"
        val extracted: String? = try {
            val root: JsonObject = json.parseToJsonElement(raw).jsonObject
            when (val err: JsonElement? = root["error"]) {
                is JsonObject -> err["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> err.contentOrNull
                else -> root["message"]?.jsonPrimitive?.contentOrNull
                    ?: root["detail"]?.jsonPrimitive?.contentOrNull
            }
        } catch (_: Exception) {
            null
        }
        return (extracted ?: raw).trim().take(300)
    }
}
