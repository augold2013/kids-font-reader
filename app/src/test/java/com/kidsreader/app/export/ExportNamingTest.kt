package com.kidsreader.app.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportNamingTest {

    @Test
    fun sanitizeKeepsUnicodeWordsAndReplacesPunctuationAndSpaces() {
        assertEquals("春天的小鸟", ExportNaming.sanitizeTitle("春天的小鸟"))
        assertEquals("A_Happy_Cat", ExportNaming.sanitizeTitle("  A Happy Cat!  "))
        assertEquals("A_Happy--Cat_2", ExportNaming.sanitizeTitle("A  Happy--Cat (2)"))
        assertEquals("keep_me-1", ExportNaming.sanitizeTitle("keep_me-1"))
    }

    @Test
    fun sanitizeFallsBackForBlankOrPunctuationOnlyTitles() {
        assertEquals("阅读材料", ExportNaming.sanitizeTitle(""))
        assertEquals("阅读材料", ExportNaming.sanitizeTitle("   "))
        assertEquals("阅读材料", ExportNaming.sanitizeTitle("!!! ??? ..."))
        assertEquals("阅读材料", ExportNaming.sanitizeTitle("___"))
    }

    @Test
    fun sanitizeTruncatesTo24Characters() {
        val result = ExportNaming.sanitizeTitle("a".repeat(40))
        assertEquals(24, result.length)
        assertEquals("a".repeat(24), result)
    }

    @Test
    fun timestampMatchesCompactPattern() {
        val ts = ExportNaming.timestamp(1_707_000_000_000L)
        assertTrue(ts.matches(Regex("\\d{8}_\\d{6}")))
    }

    @Test
    fun fileNameCombinesPrefixTitleTimestampAndExtension() {
        val now = 1_707_000_000_000L
        val name = ExportNaming.fileName("A Happy Cat!", now, "pdf")
        assertEquals(
            "小字库_A_Happy_Cat_${ExportNaming.timestamp(now)}.pdf",
            name,
        )
        assertTrue(name.matches(Regex("小字库_A_Happy_Cat_\\d{8}_\\d{6}\\.pdf")))

        // 扩展名前的点会被去掉，结果一致
        assertEquals(name, ExportNaming.fileName("A Happy Cat!", now, ".pdf"))
        // 空标题回退
        assertEquals(
            "小字库_阅读材料_${ExportNaming.timestamp(now)}.png",
            ExportNaming.fileName("!!!", now, "png"),
        )
    }
}
