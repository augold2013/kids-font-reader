package com.kidsreader.app.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun zh_extractsOnlyHanzi_andDeduplicatesInOrder() {
        val result = TextNormalizer.normalizeZh("小明，小 明 abc 123 在草地上！")
        assertEquals(listOf("小", "明", "在", "草", "地", "上"), result)
    }

    @Test
    fun zh_ignoresPunctuationAndKeepsRepeatOnlyOnce() {
        val result = TextNormalizer.normalizeZh("《春晓》：春眠不觉晓，处处闻啼鸟。")
        assertEquals(
            listOf("春", "晓", "眠", "不", "觉", "处", "闻", "啼", "鸟"),
            result,
        )
    }

    @Test
    fun zh_emptyWhenNoHanzi() {
        assertTrue(TextNormalizer.normalizeZh("hello, world! 123 —— 。").isEmpty())
    }

    @Test
    fun zh_batchPasteWithNewlines() {
        val result = TextNormalizer.normalizeZh("天\n空\n天 空")
        assertEquals(listOf("天", "空"), result)
    }

    @Test
    fun en_extractsWords_dedupesCaseInsensitively_keepsFirstDisplay() {
        val result = TextNormalizer.normalizeEn("The cat, the CAT sat. don't stop!")
        val norms = result.map { it.first }
        val displays = result.map { it.second }
        assertEquals(listOf("the", "cat", "sat", "don't", "stop"), norms)
        assertEquals(listOf("The", "cat", "sat", "don't", "stop"), displays)
    }

    @Test
    fun en_handlesCurlyApostropheAndHyphen() {
        val result = TextNormalizer.normalizeEn("don’t ice-cream DON'T ice-cream")
        assertEquals(listOf("don't", "ice-cream"), result.map { it.first })
    }

    @Test
    fun en_emptyWhenNoLetters() {
        assertTrue(TextNormalizer.normalizeEn("12345 —— ，。").isEmpty())
    }

    @Test
    fun en_batchPasteAcrossLinesAndPunctuation() {
        val result = TextNormalizer.normalizeEn("apple\nbanana; apple, orange.")
        assertEquals(listOf("apple", "banana", "orange"), result.map { it.first })
    }

    @Test
    fun scanZh_countsRepeatedCharactersForDedupeStats() {
        val scanned = TextNormalizer.scanZh("小明，小明在草地上")
        assertEquals(8, scanned.size)
        assertEquals(6, scanned.distinct().size)
    }

    @Test
    fun scanEn_countsRepeatedWordsForDedupeStats() {
        val scanned = TextNormalizer.scanEn("The cat, the CAT sat. the dog!")
        assertEquals(7, scanned.size)
        assertEquals(4, scanned.distinctBy { it.first }.size)
    }
}
