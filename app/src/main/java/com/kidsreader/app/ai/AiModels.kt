package com.kidsreader.app.ai

import kotlinx.serialization.Serializable

/** AI 接入配置（不含 API Key；Key 单独走 SecureKeyStore 加密存储）。 */
@Serializable
data class AiConfig(
    val baseUrl: String = "",
    val model: String = "",
    val temperature: Double = 0.8,
) {
    val isComplete: Boolean get() = baseUrl.isNotBlank() && model.isNotBlank()
}

@Serializable
data class ChatMessage(
    val role: String,
    val content: String,
)

/** 调用失败分类：每类都带面向家长/老师的中文说明与是否值得重试。 */
sealed class AiError(val message: String, val retryable: Boolean) {
    class NotConfigured(detail: String) : AiError("配置不完整：$detail", false)
    class Unauthorized(detail: String) :
        AiError("API Key 无效或没有权限（401/403）。请检查 Key 是否正确、是否与所选服务商匹配。${suffix(detail)}", false)
    class NotFound(detail: String) :
        AiError("接口地址或模型名不存在（404）。请检查 Base URL 是否填到 /v1，以及模型名是否正确。${suffix(detail)}", false)
    class BadRequest(detail: String) :
        AiError("请求被服务端拒绝（400），常见原因是模型名不支持或参数超限。${suffix(detail)}", false)
    class QuotaOrRateLimit(detail: String) :
        AiError("额度不足或请求过于频繁（429），请稍后再试或检查账户余额。${suffix(detail)}", true)
    class ServerError(code: Int, detail: String) :
        AiError("服务端暂时异常（$code），请稍后重试。${suffix(detail)}", true)
    class Timeout(detail: String) :
        AiError("请求超时，请检查网络后重试。${suffix(detail)}", true)
    class Network(detail: String) :
        AiError("网络连接失败，请检查设备网络和 Base URL。${suffix(detail)}", true)
    class EmptyResponse(detail: String) :
        AiError("模型返回了空内容，可以重试一次。${suffix(detail)}", true)
    class Unknown(code: Int?, detail: String) :
        AiError("调用失败${if (code != null) "（$code）" else ""}。${suffix(detail)}", true)

    private companion object {
        fun suffix(detail: String): String = if (detail.isBlank()) "" else "服务端信息：$detail"
    }
}

class AiException(val error: AiError) : Exception(error.message)
