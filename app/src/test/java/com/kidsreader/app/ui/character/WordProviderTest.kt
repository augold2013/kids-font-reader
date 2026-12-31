package com.kidsreader.app.ui.character

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordProviderTest {

    @Test
    fun parseLocalJson_readsCharToWordList() {
        val raw = """{"蚂":["蚂蚁","蚂蚱"],"蚁":["蚂蚁","白蚁"]}"""
        val map = WordProvider.parseLocalJson(raw)
        assertEquals(listOf("蚂蚁", "蚂蚱"), map["蚂"])
        assertEquals(listOf("蚂蚁", "白蚁"), map["蚁"])
    }

    @Test
    fun parseLocalJson_returnsEmptyOnBrokenJson() {
        assertEquals(emptyMap<String, List<String>>(), WordProvider.parseLocalJson("{not json"))
        assertEquals(emptyMap<String, List<String>>(), WordProvider.parseLocalJson(""))
    }

    @Test
    fun wordsFor_prefersAiWordsThenLocalWithoutDuplicates() {
        val local = mapOf("蚂" to listOf("蚂蚁", "蚂蚱", "马蜂群"))
        val ai = listOf("蚂蚱", "蚂蚁", "小蚂蚁")
        val words = WordProvider.wordsFor("蚂", ai, local, topN = 4)
        assertEquals(listOf("蚂蚱", "蚂蚁", "小蚂蚁", "马蜂群"), words)
    }

    @Test
    fun wordsFor_limitsToTopN() {
        val local = mapOf("草" to listOf("小草", "草地", "草原", "花草", "青草", "稻草", "草坪"))
        val words = WordProvider.wordsFor("草", null, local)
        assertEquals(listOf("小草", "草地", "草原", "花草", "青草", "稻草"), words)
    }

    @Test
    fun wordsFor_handlesMissingCharAndBadinput() {
        assertEquals(emptyList<String>(), WordProvider.wordsFor("龙", null, emptyMap()))
        assertEquals(emptyList<String>(), WordProvider.wordsFor("蚂", listOf("  ", ""), emptyMap()))
    }

    @Test
    fun parseAiWords_readsNestedWordsMap() {
        val json = """{"words":{"蚂":["蚂蚁","蚂蚱"],"蚁":["白蚁"]}}"""
        assertEquals(listOf("蚂蚁", "蚂蚱"), WordProvider.parseAiWords(json, "蚂"))
        assertEquals(listOf("白蚁"), WordProvider.parseAiWords(json, "蚁"))
        assertNull(WordProvider.parseAiWords(json, "龙"))
    }

    @Test
    fun parseAiWords_readsArrayFormAndTopLevelFallback() {
        val arrayForm = """{"words":[{"char":"蚂","words":["蚂蚁"]}]}"""
        assertEquals(listOf("蚂蚁"), WordProvider.parseAiWords(arrayForm, "蚂"))

        val topLevel = """{"草":["草地","小草"]}"""
        assertEquals(listOf("草地", "小草"), WordProvider.parseAiWords(topLevel, "草"))
    }

    @Test
    fun parseAiWords_returnsNullWhenMissingOrInvalid() {
        assertNull(WordProvider.parseAiWords(null, "蚂"))
        assertNull(WordProvider.parseAiWords("", "蚂"))
        assertNull(WordProvider.parseAiWords("not-json", "蚂"))
        assertNull(WordProvider.parseAiWords("""{"readings":{"蚂":"mǎ"}}""", "蚂"))
    }
}
