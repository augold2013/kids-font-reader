package com.kidsreader.app.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinProviderTest {

    @Test
    fun phraseTableWinsOverConflictingModelReading() {
        val provider = PinyinProvider(engine = { "" })
        val result = provider.resolve("银行", modelReadings = mapOf("行" to "xíng"))
        assertEquals("yín", result.readingAt(0))
        assertEquals("háng", result.readingAt(1))
        assertEquals(ReadingSource.PHRASE, result.readings[0].source)
        assertEquals(ReadingSource.PHRASE, result.readings[1].source)
        assertEquals(1, result.conflicts.size)
        val conflict = result.conflicts[0]
        assertEquals("行", conflict.char)
        assertEquals("háng", conflict.dictionary)
        assertEquals("xíng", conflict.model)
        assertEquals("银行", conflict.context)
    }

    @Test
    fun neutralTonePhrasesAreResolvedFromTable() {
        val provider = PinyinProvider(engine = { "" })
        val result = provider.resolve("妈妈")
        assertEquals("mā", result.readingAt(0))
        assertEquals("ma", result.readingAt(1))
    }

    @Test
    fun icuContextReadingIsUsedForHanRunAndPunctuationStaysNull() {
        val provider = PinyinProvider(engine = { text ->
            if (text == "天上有云") "tiān shàng yǒu yún" else ""
        })
        val result = provider.resolve("天上有云。")
        assertEquals("tiān", result.readingAt(0))
        assertEquals("shàng", result.readingAt(1))
        assertEquals("yǒu", result.readingAt(2))
        assertEquals("yún", result.readingAt(3))
        assertNull(result.readingAt(4))
        assertEquals(ReadingSource.DICTIONARY, result.readings[0].source)
        assertEquals(ReadingSource.NONE, result.readings[4].source)
    }

    @Test
    fun mismatchedRunFallsBackToPerCharacterTransliteration() {
        val provider = PinyinProvider(engine = { text ->
            when (text) {
                "天地" -> "tiān dì xuán" // 故意多给一个音节，无法逐字对齐
                "天" -> "tiān"
                "地" -> "dì"
                else -> ""
            }
        })
        val result = provider.resolve("天地")
        assertEquals("tiān", result.readingAt(0))
        assertEquals("dì", result.readingAt(1))
        assertEquals(ReadingSource.DICTIONARY, result.readings[0].source)
    }

    @Test
    fun modelReadingsAreUsedAsFallbackAndNumericTonesNormalized() {
        val provider = PinyinProvider(engine = { "" })
        val result = provider.resolve("彩虹", modelReadings = mapOf("彩" to "cai3", "虹" to "hong2"))
        assertEquals("cǎi", result.readingAt(0))
        assertEquals("hóng", result.readingAt(1))
        assertEquals(ReadingSource.MODEL, result.readings[0].source)
        assertEquals(ReadingSource.MODEL, result.readings[1].source)
    }

    @Test
    fun dictionaryWinsOverConflictingModelForSingleChar() {
        val provider = PinyinProvider(engine = { text -> if (text == "花") "huā" else "" })
        val result = provider.resolve("花", modelReadings = mapOf("花" to "huà"))
        assertEquals("huā", result.readingAt(0))
        assertEquals(ReadingSource.DICTIONARY, result.readings[0].source)
        assertEquals(1, result.conflicts.size)
        assertEquals("huà", result.conflicts[0].model)
    }

    @Test
    fun missingReadingEverywhereIsToleratedAsNone() {
        val provider = PinyinProvider(engine = { "" })
        val result = provider.resolve("彩虹")
        assertNull(result.readingAt(0))
        assertNull(result.readingAt(1))
        assertEquals(ReadingSource.NONE, result.readings[0].source)
        assertTrue(result.conflicts.isEmpty())
    }

    @Test
    fun numericToneConversionHandlesPlacementRules() {
        assertEquals("huā", PinyinProvider.normalizeSingleReading("hua1"))
        assertEquals("lǜ", PinyinProvider.normalizeSingleReading("lv4"))
        assertEquals("nǚ", PinyinProvider.normalizeSingleReading("nv3"))
        assertEquals("guì", PinyinProvider.normalizeSingleReading("gui4"))
        assertEquals("liú", PinyinProvider.normalizeSingleReading("liu2"))
        assertEquals("de", PinyinProvider.normalizeSingleReading("de5"))
        assertEquals("huā", PinyinProvider.normalizeSingleReading("/huā/"))
        assertEquals("huā", PinyinProvider.normalizeSingleReading("huā / huá"))
        assertNull(PinyinProvider.normalizeSingleReading("   "))
    }
}
