package com.kidsreader.app.domain

import com.kidsreader.app.core.model.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputParserTest {

    @Test
    fun parsesPlainJsonContract() {
        val raw = """{"title":"小明","body":"小明在草地上玩。\n小鸟在天上飞。","readings":{"鸟":"niǎo"}}"""
        val result = OutputParser.parse(raw, Language.ZH)
        assertTrue(result is OutputParser.Result.Ok)
        val out = (result as OutputParser.Result.Ok).output
        assertEquals("小明", out.title)
        assertEquals(listOf("小明在草地上玩。", "小鸟在天上飞。"), out.paragraphs)
        assertEquals("niǎo", out.readings["鸟"])
    }

    @Test
    fun parsesJsonWrappedInMarkdownFence() {
        val raw = "```json\n{\"title\":\"\",\"body\":\"Hello world.\",\"readings\":{}}\n```"
        val result = OutputParser.parse(raw, Language.EN) as OutputParser.Result.Ok
        assertEquals("", result.output.title)
        assertEquals(listOf("Hello world."), result.output.paragraphs)
    }

    @Test
    fun acceptsParagraphsArrayWhenBodyMissing() {
        val raw = """{"title":"T","paragraphs":["第一段。","第二段。",{"text":"第三段。"}]}"""
        val result = OutputParser.parse(raw, Language.ZH) as OutputParser.Result.Ok
        assertEquals(listOf("第一段。", "第二段。", "第三段。"), result.output.paragraphs)
    }

    @Test
    fun lowercasesReadingKeysForEnglish() {
        val raw = """{"title":"","body":"The fox.","readings":{"Fox":"fɒks","FOX":"fɒks"}}"""
        val result = OutputParser.parse(raw, Language.EN) as OutputParser.Result.Ok
        assertEquals("fɒks", result.output.readings["fox"])
        assertEquals(1, result.output.readings.size)
    }

    @Test
    fun ignoresBlankReadingsAndMissingReadings() {
        val raw = """{"title":"","body":"Hi there.","readings":{"hi":"  "}}"""
        val result = OutputParser.parse(raw, Language.EN) as OutputParser.Result.Ok
        assertTrue(result.output.readings.isEmpty())

        val noReadings = OutputParser.parse("""{"body":"小明在草地上玩。"}""", Language.ZH) as OutputParser.Result.Ok
        assertTrue(noReadings.output.readings.isEmpty())
    }

    @Test
    fun reportsErrorsForEmptyInvalidOrBodylessOutput() {
        assertTrue(OutputParser.parse("   ", Language.ZH) is OutputParser.Result.Error)
        assertTrue(OutputParser.parse("好的，这是作文：今天天气很好。", Language.ZH) is OutputParser.Result.Error)
        assertTrue(OutputParser.parse("{not json}", Language.ZH) is OutputParser.Result.Error)
        assertTrue(OutputParser.parse("""{"title":"只有标题"}""", Language.ZH) is OutputParser.Result.Error)
        assertTrue(OutputParser.parse("""{"body":"   "}""", Language.ZH) is OutputParser.Result.Error)
    }
}
