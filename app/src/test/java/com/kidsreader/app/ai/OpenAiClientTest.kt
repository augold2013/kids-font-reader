package com.kidsreader.app.ai

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class OpenAiClientTest {

    private lateinit var server: HttpServer
    private val requestBodies = CopyOnWriteArrayList<String>()
    private var responder: (String) -> Pair<Int, String> = { 200 to "{}" }

    private val baseUrl: String get() = "http://127.0.0.1:${server.address.port}/v1"

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            val body = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
            requestBodies.add(body)
            val (code, text) = responder(body)
            val bytes = text.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun okContent(content: String, finishReason: String = "stop"): String {
        val escaped = content
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return """{"choices":[{"message":{"role":"assistant","content":"$escaped"},"finish_reason":"$finishReason"}]}"""
    }

    private fun config() = AiConfig(baseUrl = baseUrl, model = "deepseek-chat", temperature = 0.8)

    private val messages = listOf(ChatMessage("user", "请输出 json"))

    @Test
    fun deepSeekHostPayload_disablesThinkingAndKeepsJsonMode() {
        val ds = buildChatRequestJson(
            AiConfig(baseUrl = "https://api.deepseek.com/v1", model = "deepseek-flash", temperature = 0.8),
            messages, maxTokens = 500, jsonMode = true,
        )
        assertTrue(ds.contains("\"response_format\":{\"type\":\"json_object\"}"))
        assertTrue(ds.contains("\"thinking\":{\"type\":\"disabled\"}"))

        val legacy = buildChatRequestJson(
            AiConfig(baseUrl = "https://api.deepseek.com/v1", model = "deepseek-chat", temperature = 0.8),
            messages, maxTokens = 500, jsonMode = true,
        )
        assertFalse(legacy.contains("thinking"))

        val other = buildChatRequestJson(
            AiConfig(baseUrl = "https://api.openai.com/v1", model = "gpt-4o-mini", temperature = 0.8),
            messages, maxTokens = 500, jsonMode = false,
        )
        assertFalse(other.contains("thinking"))
        assertFalse(other.contains("response_format"))
    }

    @Test
    fun jsonModeBlankContent_fallsBackToPlainModeAndSucceeds() = runBlocking {
        responder = { body ->
            if (body.contains("\"response_format\"")) {
                // 模拟 DeepSeek JSON Output：模型输出无法识别为 JSON 时被替换为空白
                200 to okContent("   ")
            } else {
                200 to okContent("{\"title\":\"小鸟\",\"body\":\"小鸟在天上飞。\",\"readings\":{}}")
            }
        }
        val client = OpenAiClient()
        val result = client.chat(config(), "sk-test", messages, maxTokens = 500, jsonMode = true)
        assertTrue(result.contains("\"title\":\"小鸟\""))
        assertEquals(2, requestBodies.size)
        assertTrue(requestBodies[0].contains("\"response_format\""))
        assertFalse(requestBodies[1].contains("\"response_format\""))
    }

    @Test
    fun jsonModeTruncatedBlankContent_fallsBackWithDoubledMaxTokens() = runBlocking {
        responder = { body ->
            if (body.contains("\"response_format\"")) {
                200 to okContent("", finishReason = "length")
            } else {
                200 to okContent("{\"title\":\"t\",\"body\":\"b\",\"readings\":{}}")
            }
        }
        val client = OpenAiClient()
        client.chat(config(), "sk-test", messages, maxTokens = 500, jsonMode = true)
        assertEquals(2, requestBodies.size)
        assertTrue(requestBodies[0].contains("\"max_tokens\":500"))
        assertTrue(requestBodies[1].contains("\"max_tokens\":1000"))
    }

    @Test
    fun blankContentInBothModes_throwsEmptyResponseWithDiagnostics() = runBlocking {
        responder = { 200 to okContent("  ", finishReason = "stop") }
        val client = OpenAiClient()
        try {
            client.chat(config(), "sk-test", messages, maxTokens = 500, jsonMode = true)
            fail("应当抛出 EmptyResponse")
        } catch (e: AiException) {
            assertTrue(e.error is AiError.EmptyResponse)
            assertTrue(e.error.message.contains("finish_reason=stop"))
        }
        assertEquals(2, requestBodies.size)
    }

    @Test
    fun plainModeBlankContent_doesNotRetry() = runBlocking {
        responder = { 200 to okContent("") }
        val client = OpenAiClient()
        try {
            client.chat(config(), "sk-test", messages, maxTokens = 64, jsonMode = false)
            fail("应当抛出 EmptyResponse")
        } catch (e: AiException) {
            assertTrue(e.error is AiError.EmptyResponse)
        }
        assertEquals(1, requestBodies.size)
    }

    @Test
    fun reasoningOnlyResponse_mentionsReasoningInError() = runBlocking {
        responder = {
            200 to """{"choices":[{"message":{"role":"assistant","content":"","reasoning_content":"先想想……"},"finish_reason":"length"}]}"""
        }
        val client = OpenAiClient()
        try {
            client.chat(config(), "sk-test", messages, maxTokens = 300, jsonMode = true)
            fail("应当抛出 EmptyResponse")
        } catch (e: AiException) {
            assertTrue(e.error is AiError.EmptyResponse)
            assertTrue(e.error.message.contains("reasoning_content"))
            assertTrue(e.error.message.contains("finish_reason=length"))
        }
    }

    @Test
    fun unsupportedResponseFormat_retriesWithoutJsonMode() = runBlocking {
        responder = { body ->
            if (body.contains("\"response_format\"")) {
                400 to """{"error":{"message":"response_format is not supported for this model"}}"""
            } else {
                200 to okContent("{\"title\":\"t\",\"body\":\"b\",\"readings\":{}}")
            }
        }
        val client = OpenAiClient()
        val result = client.chat(config(), "sk-test", messages, maxTokens = 500, jsonMode = true)
        assertTrue(result.contains("\"body\":\"b\""))
        assertEquals(2, requestBodies.size)
        assertFalse(requestBodies[1].contains("\"response_format\""))
    }
}
