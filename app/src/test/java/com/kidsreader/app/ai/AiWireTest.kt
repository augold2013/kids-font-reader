package com.kidsreader.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWireTest {

    @Test
    fun endpoint_appendsChatCompletionsToV1Base() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiWire.chatEndpoint("https://api.openai.com/v1"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiWire.chatEndpoint("https://api.openai.com/v1/"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            AiWire.chatEndpoint("  https://api.deepseek.com/v1  "),
        )
    }

    @Test
    fun endpoint_addsV1WhenOnlyHostGiven() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiWire.chatEndpoint("https://api.openai.com"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            AiWire.chatEndpoint("https://api.openai.com/"),
        )
    }

    @Test
    fun endpoint_keepsCustomPaths() {
        assertEquals(
            "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
            AiWire.chatEndpoint("https://dashscope.aliyuncs.com/compatible-mode/v1"),
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            AiWire.chatEndpoint("https://open.bigmodel.cn/api/paas/v4"),
        )
    }

    @Test
    fun endpoint_alreadyCompleteIsUnchanged() {
        assertEquals(
            "https://example.com/v1/chat/completions",
            AiWire.chatEndpoint("https://example.com/v1/chat/completions"),
        )
    }

    @Test
    fun endpoint_invalidWhenEmptyOrMissingScheme() {
        assertEquals("", AiWire.chatEndpoint(""))
        assertEquals("", AiWire.chatEndpoint("   "))
        assertEquals("", AiWire.chatEndpoint("api.openai.com/v1"))
        assertFalse(AiWire.isValidBaseUrl("ftp://example.com/v1"))
        assertTrue(AiWire.isValidBaseUrl("http://10.0.2.2:8765/v1"))
    }

    @Test
    fun httpErrors_areClassifiedByStatus() {
        assertTrue(AiWire.classifyHttpError(401, "{}") is AiError.Unauthorized)
        assertTrue(AiWire.classifyHttpError(403, "{}") is AiError.Unauthorized)
        assertTrue(AiWire.classifyHttpError(404, "{}") is AiError.NotFound)
        assertTrue(AiWire.classifyHttpError(400, "{}") is AiError.BadRequest)
        assertTrue(AiWire.classifyHttpError(429, "{}") is AiError.QuotaOrRateLimit)
        assertTrue(AiWire.classifyHttpError(503, "{}") is AiError.ServerError)
        assertTrue(AiWire.classifyHttpError(418, "{}") is AiError.Unknown)
    }

    @Test
    fun errorMessage_extractsOpenAiStyleMessage() {
        val body = """{"error":{"message":"Incorrect API key provided","type":"invalid_request_error"}}"""
        assertEquals("Incorrect API key provided", AiWire.extractErrorMessage(body))
    }

    @Test
    fun errorMessage_fallsBackToRawTextOrTopLevelMessage() {
        assertEquals("upstream timeout", AiWire.extractErrorMessage("""{"message":"upstream timeout"}"""))
        assertEquals("Bad Gateway", AiWire.extractErrorMessage("Bad Gateway"))
        assertEquals("（无响应内容）", AiWire.extractErrorMessage("   "))
    }

    @Test
    fun errorMessage_isTruncatedTo300Chars() {
        val long = "x".repeat(500)
        assertEquals(300, AiWire.extractErrorMessage(long).length)
    }

    @Test
    fun deepSeekHost_detection() {
        assertTrue(AiWire.isDeepSeekHost("https://api.deepseek.com/v1"))
        assertTrue(AiWire.isDeepSeekHost("https://api.deepseek.com"))
        assertTrue(AiWire.isDeepSeekHost("  https://API.DEEPSEEK.COM:443/v1  "))
        assertFalse(AiWire.isDeepSeekHost("https://api.openai.com/v1"))
        assertFalse(AiWire.isDeepSeekHost("https://notdeepseek.com/v1"))
        assertFalse(AiWire.isDeepSeekHost("api.deepseek.com/v1"))
    }

    @Test
    fun deepSeekThinkingDisabled_onlyForNewModels() {
        assertTrue(AiWire.shouldDisableThinking("https://api.deepseek.com/v1", "deepseek-flash"))
        assertTrue(AiWire.shouldDisableThinking("https://api.deepseek.com/v1", "deepseek-v4-pro"))
        assertFalse(AiWire.shouldDisableThinking("https://api.deepseek.com/v1", "deepseek-chat"))
        assertFalse(AiWire.shouldDisableThinking("https://api.deepseek.com/v1", "deepseek-reasoner"))
        assertFalse(AiWire.shouldDisableThinking("https://api.openai.com/v1", "deepseek-flash"))
        assertFalse(AiWire.shouldDisableThinking("https://api.deepseek.com/v1", ""))
    }
}
