package com.kidsreader.app.domain

import com.kidsreader.app.ai.AiConfig
import com.kidsreader.app.ai.AiError
import com.kidsreader.app.ai.AiException
import com.kidsreader.app.ai.ChatCompleter
import com.kidsreader.app.ai.ChatMessage
import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.domain.LibrarySource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationEngineAndPromptTest {

    private val config = AiConfig(baseUrl = "https://example.test/v1", model = "test-model", temperature = 0.8)

    private fun zhRequest(
        entries: List<String> = "小明在草地上玩".map { it.toString() },
        target: Int = 7,
        allowOut: Boolean = false,
        ratio: Double = 0.0,
        unit: LengthUnit = LengthUnit.CHARS,
        genType: GenType = GenType.ARTICLE,
        topic: String = "",
    ) = GenRequest(Language.ZH, "lib-zh", "测试库", entries, allowOut, ratio, genType, unit, target, topic)

    private fun enRequest(
        entries: List<String> = listOf("cat", "sat", "mat"),
        target: Int = 6,
    ) = GenRequest(Language.EN, "lib-en", "Test", entries, false, 0.0, GenType.ARTICLE, LengthUnit.WORDS, target)

    private class FakeCompleter(private val responses: List<suspend () -> String>) : ChatCompleter {
        val calls = ArrayList<List<ChatMessage>>()
        private var index = 0

        override suspend fun chat(
            config: AiConfig,
            apiKey: String,
            messages: List<ChatMessage>,
            maxTokens: Int,
            jsonMode: Boolean,
            callTimeoutSeconds: Long,
        ): String {
            calls.add(messages)
            val r = responses[minOf(index, responses.lastIndex)]
            index++
            return r()
        }

        fun lastUserMessage(): String = calls.last().first { it.role == "user" }.content
    }

    private fun okZh(title: String = "小明", body: String = "小明在草地上玩。") =
        """{"title":"$title","body":"$body","readings":{}}"""

    // ---------- PromptBuilder ----------

    @Test
    fun zhStrictPromptContainsRulesLibraryAndFormat() {
        val req = zhRequest(entries = "小明在草地上玩".map { it.toString() }, topic = "春天")
        val messages = PromptBuilder.build(req)
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].role)
        val user = messages[1].content
        assertTrue(user.contains("完全模式"))
        assertTrue(user.contains("小明在草地上玩"))
        assertTrue(user.contains("春天"))
        assertTrue(user.contains("\"title\""))
        assertTrue(user.contains("\"readings\""))
        assertTrue(user.contains("允许 5–9")) // target 7 → 5.95..8.05
        assertTrue(user.contains("不要 Markdown") || user.contains("只输出一个 JSON 对象"))
        assertTrue(!user.contains("上一版未通过的原因"))
    }

    @Test
    fun zhAllowPromptRequestsRatioPinyinAndFeedback() {
        val req = zhRequest(allowOut = true, ratio = 0.05)
        val messages = PromptBuilder.build(req, feedback = listOf("正文中有 1 个汉字不在字库内：跑"))
        val user = messages[1].content
        assertTrue(user.contains("5%"))
        assertTrue(user.contains("拼音"))
        assertTrue(user.contains("readings"))
        assertTrue(user.contains("上一版未通过的原因"))
        assertTrue(user.contains("跑"))
    }

    @Test
    fun enPromptsCarryFunctionWordsAndLength() {
        val strict = PromptBuilder.build(enRequest()).last().content
        assertTrue(strict.contains("strict mode"))
        assertTrue(strict.contains("cat, sat, mat"))
        assertTrue(strict.contains("the"))
        assertTrue(strict.contains("about 6 words"))
        assertTrue(strict.contains("allowed 5-7"))

        val allow = PromptBuilder.build(
            GenRequest(Language.EN, "l", "T", listOf("cat"), true, 0.1, GenType.SENTENCE, LengthUnit.SENTENCES, 1),
        ).last().content
        assertTrue(allow.contains("10%"))
        assertTrue(allow.contains("American English"))
        assertTrue(allow.contains("about 1 sentences"))
        assertTrue(allow.contains("Single sentence"))
    }

    @Test
    fun englishAllowPromptUsesBritishAccentWhenSelected() {
        val req = GenRequest(
            Language.EN, "l", "T", listOf("cat"), true, 0.1, GenType.SENTENCE, LengthUnit.SENTENCES, 1,
            ipaAccent = IpaAccent.BRITISH,
        )
        val allow = PromptBuilder.build(req).last().content
        assertTrue(allow.contains("10%"))
        assertTrue(allow.contains("British English"))
        assertTrue(allow.contains("Received Pronunciation"))
        assertTrue(!allow.contains("American English"))
        assertEquals(IpaAccent.BRITISH, req.ipaAccent)
    }

    @Test
    fun singleSentenceChinesePromptForcesOneSentence() {
        val user = PromptBuilder.build(
            zhRequest(genType = GenType.SENTENCE, unit = LengthUnit.SENTENCES, target = 1),
        ).last().content
        assertTrue(user.contains("单句"))
        assertTrue(user.contains("允许 1–2 句"))
    }

    @Test
    fun zhPromptListsInLibraryEntriesThatNeedAnnotation() {
        val req = GenRequest(
            language = Language.ZH,
            libraryId = "a,b",
            libraryName = "甲、乙",
            entries = listOf("小", "明", "花"),
            allowOutOfLibrary = false,
            targetRatio = 0.0,
            genType = GenType.ARTICLE,
            lengthUnit = LengthUnit.CHARS,
            targetValue = 10,
            sources = listOf(
                LibrarySource("a", "甲", listOf("小", "明"), annotate = true),
                LibrarySource("b", "乙", listOf("花"), annotate = false),
            ),
        )
        val user = PromptBuilder.build(req).last().content
        assertTrue(user.contains("需要标注拼音的字库内汉字"))
        assertTrue(user.contains("小明"))
        assertTrue(!user.contains("固定输出空对象"))
    }

    @Test
    fun enPromptListsInLibraryWordsThatNeedAnnotation() {
        val req = GenRequest(
            language = Language.EN,
            libraryId = "a,b",
            libraryName = "A、B",
            entries = listOf("cat", "mat"),
            allowOutOfLibrary = false,
            targetRatio = 0.0,
            genType = GenType.SENTENCE,
            lengthUnit = LengthUnit.SENTENCES,
            targetValue = 1,
            sources = listOf(
                LibrarySource("a", "A", listOf("cat"), annotate = true),
                LibrarySource("b", "B", listOf("mat"), annotate = false),
            ),
        )
        val user = PromptBuilder.build(req).last().content
        assertTrue(user.contains("needing annotation"))
        assertTrue(user.contains("Words: cat."))
    }

    // ---------- GenerationEngine ----------

    @Test
    fun engineReturnsSuccessOnFirstAttempt() = runBlocking {
        val fake = FakeCompleter(listOf({ okZh() }))
        val outcome = GenerationEngine(fake).generate(zhRequest(), config, "key")
        assertTrue(outcome is GenerationOutcome.Success)
        val success = outcome as GenerationOutcome.Success
        assertEquals(1, success.attempts)
        assertTrue(success.report.passed)
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun engineFeedsBackReasonsAndSucceedsOnSecondAttempt() = runBlocking {
        val fake = FakeCompleter(
            listOf(
                { okZh(body = "小明在草地上跑步。") },
                { okZh() },
            ),
        )
        val outcome = GenerationEngine(fake).generate(zhRequest(target = 8), config, "key")
        assertTrue(outcome is GenerationOutcome.Success)
        val success = outcome as GenerationOutcome.Success
        assertEquals(2, success.attempts)
        assertEquals(2, fake.calls.size)
        // 第二次请求的 user prompt 中必须带上一轮失败原因
        val secondUser = fake.calls[1].first { it.role == "user" }.content
        assertTrue(secondUser.contains("上一版未通过的原因"))
        assertTrue(secondUser.contains("跑"))
    }

    @Test
    fun engineRetriesAfterUnparseableJson() = runBlocking {
        val fake = FakeCompleter(
            listOf(
                { "好的，下面是作文：小明在草地上玩。" },
                { okZh() },
            ),
        )
        val outcome = GenerationEngine(fake).generate(zhRequest(), config, "key")
        assertTrue(outcome is GenerationOutcome.Success)
        assertEquals(2, (outcome as GenerationOutcome.Success).attempts)
        val secondUser = fake.calls[1].first { it.role == "user" }.content
        assertTrue(secondUser.contains("无法解析"))
    }

    @Test
    fun engineFailsAfterMaxAttemptsWithoutRelaxingConditions() = runBlocking {
        val fake = FakeCompleter(listOf({ okZh(body = "小明在草地上跑步。") }))
        val outcome = GenerationEngine(fake).generate(zhRequest(target = 8), config, "key")
        assertTrue(outcome is GenerationOutcome.Failed)
        val failed = outcome as GenerationOutcome.Failed
        assertEquals(3, failed.attempts)
        assertEquals(3, fake.calls.size)
        assertTrue(failed.issues.any { it.contains("跑") })
        assertNotNull(failed.output)
        assertNotNull(failed.report)
        assertEquals(0.0, failed.request.effectiveRatioTarget, 0.0001) // 条件未被放宽
    }

    @Test
    fun engineMapsClientErrorsToErrorOutcome() = runBlocking {
        val fake = FakeCompleter(listOf({ throw AiException(AiError.Unauthorized("bad key")) }))
        val outcome = GenerationEngine(fake).generate(zhRequest(), config, "key")
        assertTrue(outcome is GenerationOutcome.Error)
        assertTrue((outcome as GenerationOutcome.Error).error is AiError.Unauthorized)
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun engineRetriesEmptyResponseWithFeedback() = runBlocking {
        val fake = FakeCompleter(
            listOf(
                { throw AiException(AiError.EmptyResponse("content 为空白")) },
                { okZh() },
            ),
        )
        val outcome = GenerationEngine(fake).generate(zhRequest(), config, "key")
        assertTrue(outcome is GenerationOutcome.Success)
        assertEquals(2, (outcome as GenerationOutcome.Success).attempts)
        assertEquals(2, fake.calls.size)
        val secondUser = fake.calls[1].first { it.role == "user" }.content
        assertTrue(secondUser.contains("空内容"))
        assertTrue(secondUser.contains("上一版未通过的原因"))
    }

    @Test
    fun engineReturnsEmptyResponseErrorAfterAllAttemptsEmpty() = runBlocking {
        val fake = FakeCompleter(listOf({ throw AiException(AiError.EmptyResponse("content 为空白")) }))
        val outcome = GenerationEngine(fake).generate(zhRequest(), config, "key")
        assertTrue(outcome is GenerationOutcome.Error)
        assertTrue((outcome as GenerationOutcome.Error).error is AiError.EmptyResponse)
        assertEquals(3, fake.calls.size)
    }

    @Test
    fun engineTurnsUnexpectedClientExceptionIntoErrorOutcome() = runBlocking {
        val fake = FakeCompleter(listOf({ throw IllegalStateException("boom") }))
        val outcome = GenerationEngine(fake).generate(zhRequest(), config, "key")
        assertTrue(outcome is GenerationOutcome.Error)
        val error = (outcome as GenerationOutcome.Error).error
        assertTrue(error is AiError.Unknown)
        assertTrue(error.message.contains("boom"))
        assertEquals(1, fake.calls.size)
    }

    @Test
    fun engineRejectsEmptyLibraryBeforeCallingModel() = runBlocking {
        val fake = FakeCompleter(listOf({ okZh() }))
        val outcome = GenerationEngine(fake).generate(zhRequest(entries = emptyList()), config, "key")
        assertTrue(outcome is GenerationOutcome.Error)
        assertEquals(0, fake.calls.size)
    }

    @Test
    fun maxTokensScaleWithLength() {
        val short = GenerationEngine.computeMaxTokens(zhRequest(target = 30))
        val long = GenerationEngine.computeMaxTokens(zhRequest(target = 300))
        assertTrue(long > short)
        assertTrue(short in 400..4096)
        assertTrue(long <= 4096)
    }
}
