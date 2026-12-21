package com.kidsreader.app.core.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsSegmenterTest {

    @Test
    fun pureChineseIsSingleZhChunk() {
        val text = "小鸟在草地上飞。"
        val chunks = TtsSegmenter.segment(text)
        assertEquals(1, chunks.size)
        val c = chunks.single()
        assertEquals(TtsLanguage.ZH, c.language)
        assertEquals(text, c.text)
        assertEquals(0, c.start)
        assertEquals(text.length, c.end)
        assertEquals(java.util.Locale.CHINA, c.language.locale)
    }

    @Test
    fun pureEnglishIsSingleEnChunkWithUsLocale() {
        val text = "The happy dog ran to the red hat."
        val chunks = TtsSegmenter.segment(text, TtsLanguage.ZH)
        assertEquals(1, chunks.size)
        val c = chunks.single()
        assertEquals(TtsLanguage.EN, c.language)
        assertEquals(text, c.text)
        assertEquals(java.util.Locale.US, c.language.locale)
    }

    @Test
    fun mixedTextSplitsAtLanguageBoundaries() {
        val text = "小猫爱看 English books，很有趣。"
        val chunks = TtsSegmenter.segment(text, TtsLanguage.ZH)
        assertEquals(listOf(TtsLanguage.ZH, TtsLanguage.EN, TtsLanguage.ZH), chunks.map { it.language })
        assertEquals("小猫爱看 ", chunks[0].text)
        assertEquals("English books，", chunks[1].text)
        assertEquals("很有趣。", chunks[2].text)
        // 每块都是原文的精确子串，下标连续且覆盖全文
        chunks.forEach { assertEquals(text.substring(it.start, it.end), it.text) }
        assertEquals(0, chunks.first().start)
        assertEquals(text.length, chunks.last().end)
        for (i in 1 until chunks.size) assertEquals(chunks[i - 1].end, chunks[i].start)
    }

    @Test
    fun leadingNeutralCharsFollowFirstDecisiveLanguage() {
        val text = "“Hello!”"
        val chunks = TtsSegmenter.segment(text, TtsLanguage.ZH)
        assertEquals(1, chunks.size)
        assertEquals(TtsLanguage.EN, chunks.single().language)
        assertEquals(text, chunks.single().text)
    }

    @Test
    fun digitsAndSpacesAttachToCurrentLanguage() {
        val text = "一共有 3 个 apples"
        val chunks = TtsSegmenter.segment(text)
        assertEquals(2, chunks.size)
        assertEquals(TtsLanguage.ZH, chunks[0].language)
        assertEquals("一共有 3 个 ", chunks[0].text)
        assertEquals(TtsLanguage.EN, chunks[1].language)
        assertEquals("apples", chunks[1].text)
    }

    @Test
    fun blankAndPunctuationOnlyProduceNoChunks() {
        assertTrue(TtsSegmenter.segment("   \n\n").isEmpty())
        assertTrue(TtsSegmenter.segment("……！？").isEmpty())
        assertTrue(TtsSegmenter.segment("").isEmpty())
    }

    @Test
    fun numericOnlyUsesDefaultLanguage() {
        val zh = TtsSegmenter.segment("2026", TtsLanguage.ZH)
        assertEquals(1, zh.size)
        assertEquals(TtsLanguage.ZH, zh.single().language)

        val en = TtsSegmenter.segment("2026", TtsLanguage.EN)
        assertEquals(1, en.size)
        assertEquals(TtsLanguage.EN, en.single().language)
    }

    @Test
    fun remainingFromOffsetTrimsCurrentChunkAndDropsFinishedOnes() {
        val text = "你好 world 再见"
        val chunks = TtsSegmenter.segment(text)
        assertEquals(3, chunks.size)
        assertEquals("world ", chunks[1].text)

        val offset = chunks[1].start + 2
        val remaining = TtsSegmenter.remaining(chunks, offset)
        assertEquals(2, remaining.size)
        assertEquals("rld ", remaining[0].text)
        assertEquals(offset, remaining[0].start)
        assertEquals(chunks[1].end, remaining[0].end)
        assertEquals(TtsLanguage.EN, remaining[0].language)
        assertEquals("再见", remaining[1].text)

        val atBoundary = TtsSegmenter.remaining(chunks, chunks[2].start)
        assertEquals(1, atBoundary.size)
        assertEquals("再见", atBoundary.single().text)

        assertTrue(TtsSegmenter.remaining(chunks, text.length + 5).isEmpty())
        assertEquals(chunks, TtsSegmenter.remaining(chunks, 0))
    }

    @Test
    fun highlightOverlapsTokenRanges() {
        val h = TtsHighlight(4, 6) // 覆盖下标 4、5（半开区间）
        assertTrue(h.overlaps(4..4))
        assertTrue(h.overlaps(5..5))
        assertTrue(h.overlaps(5..7))
        assertFalse(h.overlaps(3..3))
        assertFalse(h.overlaps(6..6))
        assertFalse(h.overlaps(IntRange.EMPTY))

        // 英文单词 token "English" 区间 [6, 12]（last = 12）
        val word = TtsHighlight(6, 13)
        assertTrue(word.overlaps(6..12))
        assertEquals(7, word.length)
        assertFalse(TtsHighlight(6, 6).overlaps(6..12))
    }
}
