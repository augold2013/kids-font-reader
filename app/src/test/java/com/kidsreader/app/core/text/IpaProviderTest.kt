package com.kidsreader.app.core.text

import com.kidsreader.app.core.model.IpaAccent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IpaProviderTest {

    private val provider = IpaProvider()

    @Test
    fun modelReadingIsPrimaryWhenAccentMatches() {
        val r = provider.resolve(
            word = "happy",
            accent = IpaAccent.AMERICAN,
            modelReadings = mapOf("happy" to "/ˈhæp.i/"),
            generatedAccent = IpaAccent.AMERICAN,
        )
        assertEquals("ˈhæp.i", r.text)
        assertEquals(ReadingSource.MODEL, r.source)
    }

    @Test
    fun dictionaryFallbackSupportsUsAndUkAccents() {
        val us = provider.resolve("banana", IpaAccent.AMERICAN)
        val uk = provider.resolve("banana", IpaAccent.BRITISH)
        assertEquals("bəˈnæn.ə", us.text)
        assertEquals(ReadingSource.DICTIONARY, us.source)
        assertEquals("bəˈnɑː.nə", uk.text)
        assertEquals(ReadingSource.DICTIONARY, uk.source)
    }

    @Test
    fun unknownWordWithoutModelReadingStaysEmpty() {
        val r = provider.resolve("zzzz", IpaAccent.AMERICAN)
        assertNull(r.text)
        assertEquals(ReadingSource.NONE, r.source)
    }

    @Test
    fun switchedAccentPrefersSelectedAccentDictionaryNotStaleModel() {
        val r = provider.resolve(
            word = "happy",
            accent = IpaAccent.BRITISH,
            modelReadings = mapOf("happy" to "ˈhæp.i"),
            generatedAccent = IpaAccent.AMERICAN,
        )
        // 英美此处同形，但来源必须是本地词典而非旧口音模型
        assertEquals("ˈhæp.i", r.text)
        assertEquals(ReadingSource.DICTIONARY, r.source)
    }

    @Test
    fun switchedAccentDoesNotShowUnknownWordStaleModel() {
        val r = provider.resolve(
            word = "zzzz",
            accent = IpaAccent.BRITISH,
            modelReadings = mapOf("zzzz" to "zɪz"),
            generatedAccent = IpaAccent.AMERICAN,
        )
        assertNull(r.text)
        assertEquals(ReadingSource.NONE, r.source)
    }

    @Test
    fun ipaNormalizationStripsDelimitersLabelsAndAlternatives() {
        assertEquals("ˈæp.əl", IpaProvider.normalizeIpa("/ˈæp.əl/"))
        assertEquals("kæt", IpaProvider.normalizeIpa("[kæt]"))
        assertEquals("ˈhæp.i", IpaProvider.normalizeIpa("ˈhæp.i / ˈhæp.i"))
        assertEquals("ˈæp.əl", IpaProvider.normalizeIpa("US /ˈæp.əl/"))
        assertEquals("ˈæp.əl", IpaProvider.normalizeIpa("ˈæp.əl or ˈæp.l̩"))
        assertNull(IpaProvider.normalizeIpa("   "))
        assertNull(IpaProvider.normalizeIpa(null))
    }
}
