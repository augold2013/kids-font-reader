package com.kidsreader.app.data

import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.GenType
import com.kidsreader.app.domain.LengthUnit
import com.kidsreader.app.domain.LibrarySource
import com.kidsreader.app.domain.ParsedOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCodecTest {

    @Test
    fun requestRoundTripKeepsAllFieldsIncludingTopicAndAccent() {
        val request = GenRequest(
            language = Language.EN,
            libraryId = "lib-42",
            libraryName = "English1",
            entries = listOf("cat", "sat", "mat", "ran", "red"),
            allowOutOfLibrary = true,
            targetRatio = 0.3,
            genType = GenType.ARTICLE,
            lengthUnit = LengthUnit.WORDS,
            targetValue = 30,
            topic = "a happy cat \"quoted\" & 中文",
            ipaAccent = IpaAccent.BRITISH,
        )
        val decoded = HistoryCodec.decodeRequest(HistoryCodec.encodeRequest(request))
        assertEquals(request, decoded)
    }

    @Test
    fun outputRoundTripKeepsChineseParagraphsAndReadings() {
        val output = ParsedOutput(
            title = "春天的小鸟",
            paragraphs = listOf(
                "小明在草地上跑，鸟在天上飞。",
                "笑了的朋友们也玩。",
                "Line 2 with\ttab & \"quote\"",
            ),
            readings = mapOf(
                "一" to "yì",
                "长" to "zhǎng",
                "apple" to "ˈæp.əl",
                "multiple" to "ˈmʌl.tɪ.pəl",
            ),
        )
        val decoded = HistoryCodec.decodeOutput(HistoryCodec.encodeOutput(output))
        assertEquals(output, decoded)
    }

    @Test
    fun requestRoundTripKeepsMultiLibrarySourcesWithColorAndAnnotate() {
        val sources = listOf(
            LibrarySource("lib-1", "一年級", listOf("小", "明"), colorArgb = 0xFF2B6CB0.toInt(), annotate = true),
            LibrarySource("lib-2", "二年級", listOf("花", "草"), colorArgb = null, annotate = false),
        )
        val request = GenRequest(
            language = Language.ZH,
            libraryId = "lib-1,lib-2",
            libraryName = "一年級、二年級",
            entries = listOf("小", "明", "花", "草"),
            allowOutOfLibrary = false,
            targetRatio = 0.0,
            genType = GenType.ARTICLE,
            lengthUnit = LengthUnit.CHARS,
            targetValue = 30,
            sources = sources,
        )
        val decoded = HistoryCodec.decodeRequest(HistoryCodec.encodeRequest(request))
        assertEquals(request, decoded)
        assertEquals(sources, decoded.sources)
    }

    @Test
    fun requestDecodeWithoutSourcesFallsBackToSingleLibrary() {
        val legacy = """{"language":"zh","libraryId":"lib-old","libraryName":"旧库","entries":["小","鸟"]}"""
        val decoded = HistoryCodec.decodeRequest(legacy)
        assertTrue(decoded.sources.isEmpty())
        val fallback = decoded.effectiveSources()
        assertEquals(1, fallback.size)
        assertEquals("lib-old", fallback[0].libraryId)
        assertEquals(listOf("小", "鸟"), fallback[0].entries)
        assertFalse(fallback[0].annotate)
    }

    @Test
    fun requestDecodeUsesDefaultsWhenFieldsMissing() {
        val decoded = HistoryCodec.decodeRequest("{}")
        assertEquals(Language.ZH, decoded.language)
        assertEquals("", decoded.libraryId)
        assertEquals("", decoded.libraryName)
        assertEquals(emptyList<String>(), decoded.entries)
        assertFalse(decoded.allowOutOfLibrary)
        assertEquals(0.0, decoded.targetRatio, 0.0)
        assertEquals(GenType.ARTICLE, decoded.genType)
        assertEquals(LengthUnit.CHARS, decoded.lengthUnit)
        assertEquals(1, decoded.targetValue)
        assertEquals("", decoded.topic)
        assertEquals(IpaAccent.AMERICAN, decoded.ipaAccent)
    }

    @Test
    fun requestDecodeFallsBackForUnknownEnumsAndIgnoresUnknownKeys() {
        val raw = """
            {"language":"en","genType":"BOGUS","lengthUnit":"NOPE","ipaAccent":"MARS",
             "targetValue":"18","targetRatio":"0.15","allowOutOfLibrary":"true",
             "entries":["cat","dog"],"futureField":{"a":1}}
        """.trimIndent()
        val decoded = HistoryCodec.decodeRequest(raw)
        assertEquals(Language.EN, decoded.language)
        assertEquals(GenType.ARTICLE, decoded.genType)
        assertEquals(LengthUnit.CHARS, decoded.lengthUnit)
        assertEquals(IpaAccent.AMERICAN, decoded.ipaAccent)
        assertEquals(18, decoded.targetValue)
        assertEquals(0.15, decoded.targetRatio, 1e-9)
        assertTrue(decoded.allowOutOfLibrary)
        assertEquals(listOf("cat", "dog"), decoded.entries)
    }

    @Test
    fun outputDecodeUsesDefaultsWhenReadingsMissing() {
        val decoded = HistoryCodec.decodeOutput("""{"title":"T","paragraphs":["a","b"]}""")
        assertEquals("T", decoded.title)
        assertEquals(listOf("a", "b"), decoded.paragraphs)
        assertTrue(decoded.readings.isEmpty())

        val empty = HistoryCodec.decodeOutput("{}")
        assertEquals("", empty.title)
        assertTrue(empty.paragraphs.isEmpty())
        assertTrue(empty.readings.isEmpty())
    }
}
