package com.kidsreader.app.domain

import com.kidsreader.app.core.model.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratorValidatorTest {

    private fun zhRequest(
        entries: List<String>,
        target: Int = 7,
        allowOut: Boolean = false,
        ratio: Double = 0.0,
        unit: LengthUnit = LengthUnit.CHARS,
        genType: GenType = GenType.ARTICLE,
    ) = GenRequest(
        language = Language.ZH,
        libraryId = "lib-zh",
        libraryName = "测试中文库",
        entries = entries,
        allowOutOfLibrary = allowOut,
        targetRatio = ratio,
        genType = genType,
        lengthUnit = unit,
        targetValue = target,
    )

    private fun enRequest(
        entries: List<String>,
        target: Int = 6,
        allowOut: Boolean = false,
        ratio: Double = 0.0,
        unit: LengthUnit = LengthUnit.WORDS,
    ) = GenRequest(
        language = Language.EN,
        libraryId = "lib-en",
        libraryName = "Test EN",
        entries = entries,
        allowOutOfLibrary = allowOut,
        targetRatio = ratio,
        genType = GenType.ARTICLE,
        lengthUnit = unit,
        targetValue = target,
    )

    private fun out(text: String, title: String = "", readings: Map<String, String> = emptyMap()) =
        ParsedOutput(title = title, paragraphs = listOf(text), readings = readings)

    // ---------- 中文 ----------

    @Test
    fun zh_strictPassesWhenAllHanziInLibrary() {
        val req = zhRequest(entries = "小明在草地上玩".map { it.toString() }, target = 7)
        val report = GeneratorValidator.validate(req, out("小明在草地上玩。", title = "小明"))
        assertTrue(report.issues.toString(), report.passed)
        assertEquals(7, report.stats.countedTotal)
        assertEquals(0, report.stats.outOfLibCount)
        assertEquals(0.0, report.stats.ratio, 0.0001)
        assertTrue(report.stats.ratioMet)
        assertTrue(report.stats.lengthMet)
    }

    @Test
    fun zh_strictFailsWhenOutOfLibraryHanziAppear() {
        val req = zhRequest(entries = "小明在草地上玩".map { it.toString() }, target = 8)
        val report = GeneratorValidator.validate(req, out("小明在草地上跑步。"))
        assertFalse(report.passed)
        val issue = report.issues.first { it.code == "OUT_OF_LIBRARY" }
        assertTrue(issue.message.contains("跑"))
        assertTrue(issue.message.contains("步"))
        assertEquals(2, report.stats.outOfLibCount)
        assertEquals(0.25, report.stats.ratio, 0.0001)
        assertFalse(report.stats.ratioMet)
        assertEquals(setOf("跑", "步"), report.bodyOutItems.map { it.text }.toSet())
    }

    @Test
    fun zh_allowModeWithinTolerancePasses() {
        val lib = "一二三四五六".map { it.toString() }
        val req = zhRequest(entries = lib, target = 10, allowOut = true, ratio = 0.2)
        val report = GeneratorValidator.validate(req, out("一二三四五六七八九十。"))
        assertEquals(10, report.stats.countedTotal)
        assertEquals(4, report.stats.outOfLibCount)
        // targetCount=2, tol=max(1,0.5)=1 → 允许 ≤3，实际 4 → 不达标
        assertFalse(report.stats.ratioMet)
        assertTrue(report.issues.any { it.code == "RATIO" })
    }

    @Test
    fun zh_allowModeSmallOverrunWithinTolerancePasses() {
        val lib = "一二三四五六七八".map { it.toString() }
        val req = zhRequest(entries = lib, target = 10, allowOut = true, ratio = 0.2)
        val report = GeneratorValidator.validate(req, out("一二三四五六七八九十。"))
        // out=2, targetCount=2 → 达标，但仍要求结尾完整
        assertEquals(2, report.stats.outOfLibCount)
        assertTrue(report.stats.ratioMet)
        assertTrue(report.passed)
    }

    @Test
    fun zh_repeatedOutOfLibraryCharIsCountedOnlyOnce() {
        val lib = "一二三".map { it.toString() }
        // 正文 6 个字：「四」重复 3 次，但字库外不同汉字只有 1 个
        val req = zhRequest(entries = lib, target = 6, allowOut = true, ratio = 0.2)
        val report = GeneratorValidator.validate(req, out("一二三四四四。"))
        assertEquals(6, report.stats.countedTotal)
        assertEquals(1, report.stats.outOfLibCount)
        // 1 ÷ 6 ≈ 16.7% ≤ 20% → 达标（旧口径 3 ÷ 6 = 50% 会不达标）
        assertEquals(1.0 / 6.0, report.stats.ratio, 0.0001)
        assertTrue(report.stats.ratioMet)
        assertTrue(report.issues.toString(), report.passed)
        // 条目列表仍保留出现次数供展示
        assertEquals(3, report.bodyOutItems.first { it.text == "四" }.count)
    }

    @Test
    fun zh_dedupeStillFailsWhenDistinctOutCharsExceedTarget() {
        val lib = "一二三".map { it.toString() }
        // 不同字库外汉字 2 个（四、五），target=6 × 0.1 = 0.6 → 容忍 1.6，2 > 1.6 不达标
        val req = zhRequest(entries = lib, target = 6, allowOut = true, ratio = 0.1)
        val report = GeneratorValidator.validate(req, out("一二三四五。"))
        assertEquals(2, report.stats.outOfLibCount)
        assertFalse(report.stats.ratioMet)
    }

    @Test
    fun zh_allowModeZeroRatioBehavesStrict() {
        val req = zhRequest(entries = "一二三".map { it.toString() }, target = 4, allowOut = true, ratio = 0.0)
        val report = GeneratorValidator.validate(req, out("一二三四。"))
        assertFalse(report.stats.ratioMet)
        assertTrue(report.issues.any { it.code == "OUT_OF_LIBRARY" })
    }

    @Test
    fun zh_titleOutOfLibraryFailsOnlyInStrictMode() {
        val lib = "小明在草地上玩".map { it.toString() }
        val strict = zhRequest(entries = lib, target = 7)
        val strictReport = GeneratorValidator.validate(strict, out("小明在草地上玩。", title = "小跑"))
        assertFalse(strictReport.passed)
        assertTrue(strictReport.issues.any { it.code == "TITLE_OUT" })
        assertEquals(1, strictReport.stats.titleOutCount)

        val allow = zhRequest(entries = lib, target = 7, allowOut = true, ratio = 0.1)
        val allowReport = GeneratorValidator.validate(allow, out("小明在草地上玩。", title = "小跑"))
        assertTrue(allowReport.issues.none { it.code == "TITLE_OUT" || it.code == "RATIO" })
        assertTrue(allowReport.passed)
    }

    @Test
    fun zh_readingIsAttachedToOutItem() {
        val lib = "一二三".map { it.toString() }
        val req = zhRequest(entries = lib, target = 5, allowOut = true, ratio = 0.3)
        val report = GeneratorValidator.validate(
            req,
            out("一二三蚂蚁。", readings = mapOf("蚂" to "mǎ", "蚁" to "yǐ")),
        )
        assertTrue(report.passed)
        val items = report.bodyOutItems.associateBy { it.text }
        assertEquals("mǎ", items["蚂"]?.reading)
        assertEquals("yǐ", items["蚁"]?.reading)
    }

    @Test
    fun zh_lengthOutOfRangeAndMissingEndingAreReported() {
        val lib = "小明在草地上玩".map { it.toString() }
        val req = zhRequest(entries = lib, target = 30)
        val report = GeneratorValidator.validate(req, out("小明在草地上玩"))
        assertFalse(report.passed)
        assertTrue(report.issues.any { it.code == "LENGTH" })
        assertTrue(report.issues.any { it.code == "ENDING" })
        assertFalse(report.stats.lengthMet)
    }

    @Test
    fun zh_sentenceUnitCountsSentencesAndTolerance() {
        val lib = "小明在草地上玩".map { it.toString() }
        val req = zhRequest(entries = lib, target = 2, unit = LengthUnit.SENTENCES,
            genType = GenType.SENTENCE)
        // 2 句（允许 1–3 句）
        val report = GeneratorValidator.validate(req, out("小明在草地上玩。小明在草地上跑。"))
        assertEquals(2, report.stats.sentenceCount)
        assertTrue(report.stats.lengthMet)
    }

    @Test
    fun zh_safetyWordFails() {
        val lib = "小明在草地上玩血".map { it.toString() }
        val req = zhRequest(entries = lib, target = 8)
        val report = GeneratorValidator.validate(req, out("小明在草地上玩血。"))
        assertTrue(report.issues.any { it.code == "SAFETY" })
        assertFalse(report.passed)
    }

    // ---------- 英文 ----------

    @Test
    fun en_strictAllowsFunctionWordsFreeAndExcludesThemFromDenominator() {
        val req = enRequest(entries = listOf("cat", "sat", "mat"), target = 6)
        val report = GeneratorValidator.validate(req, out("The cat sat on the mat."))
        assertTrue(report.issues.toString(), report.passed)
        assertEquals(6, report.stats.unitCount) // 篇幅按全部单词计
        assertEquals(3, report.stats.countedTotal) // 比例分母只算实义词
        assertEquals(0, report.stats.outOfLibCount)
        assertTrue(report.stats.ratioMet)
    }

    @Test
    fun en_strictFlagsContentWordOutsideLibrary() {
        val req = enRequest(entries = listOf("cat", "sat", "mat", "the", "on"), target = 7)
        val report = GeneratorValidator.validate(req, out("The cat sat on the big mat."))
        assertFalse(report.passed)
        val issue = report.issues.first { it.code == "OUT_OF_LIBRARY" }
        assertTrue(issue.message.contains("big"))
        assertEquals(1, report.stats.outOfLibCount)
        assertEquals(4, report.stats.countedTotal)
        assertEquals(0.25, report.stats.ratio, 0.0001)
        assertEquals(listOf("big"), report.bodyOutItems.map { it.text })
    }

    @Test
    fun en_allowModeCountsOnlyNonFunctionWords() {
        val req = enRequest(entries = listOf("cat", "sat", "mat", "dog"), target = 12, allowOut = true, ratio = 0.25)
        val report = GeneratorValidator.validate(req, out("The cat sat on the mat with a dog and a fox."))
        // 计分词：cat sat mat dog fox = 5；字库外：fox = 1；targetCount=1.25 → 达标
        assertEquals(5, report.stats.countedTotal)
        assertEquals(1, report.stats.outOfLibCount)
        assertTrue(report.stats.ratioMet)
        assertTrue(report.passed)
    }

    @Test
    fun en_repeatedOutOfLibraryWordIsCountedOnlyOnce() {
        val req = enRequest(entries = listOf("cat", "sat"), target = 10, allowOut = true, ratio = 0.2)
        // 计分词：cat sat dog dog dog = 5；字库外不同单词只有 dog 1 个
        val report = GeneratorValidator.validate(req, out("The cat sat on the dog dog dog."))
        assertEquals(5, report.stats.countedTotal)
        assertEquals(1, report.stats.outOfLibCount)
        assertEquals(0.2, report.stats.ratio, 0.0001)
        assertTrue(report.stats.ratioMet)
        assertTrue(report.issues.toString(), report.passed)
        assertEquals(3, report.bodyOutItems.first { it.text == "dog" }.count)
    }

    @Test
    fun en_titleStrictAndReadingsLookup() {
        val req = enRequest(entries = listOf("cat", "sat"), target = 4)
        val report = GeneratorValidator.validate(req, out("The cat sat.", title = "A big dog"))
        assertTrue(report.issues.any { it.code == "TITLE_OUT" })
        assertEquals(2, report.stats.titleOutCount) // big, dog；A 是功能词

        val allowReq = enRequest(entries = listOf("cat", "sat"), target = 6, allowOut = true, ratio = 0.3)
        val allowReport = GeneratorValidator.validate(
            allowReq,
            out("The cat sat on a fox.", readings = mapOf("fox" to "fɒks")),
        )
        assertTrue(allowReport.passed)
        assertEquals("fɒks", allowReport.bodyOutItems.first { it.text == "fox" }.reading)
    }

    @Test
    fun en_safetyWordFails() {
        val req = enRequest(entries = listOf("the", "cat", "gun"), target = 3)
        val report = GeneratorValidator.validate(req, out("The gun."))
        assertTrue(report.issues.any { it.code == "SAFETY" })
    }

    @Test
    fun lengthRangeIsFifteenPercent() {
        assertEquals(25..35, GeneratorValidator.lengthRange(30))
        assertEquals(1..2, GeneratorValidator.lengthRange(1))
        assertEquals(3..5, GeneratorValidator.lengthRange(4))
    }

    @Test
    fun sentenceCounterCountsChineseAndEnglish() {
        assertEquals(2, GeneratorValidator.countSentences("小明笑了。小鸟飞了！"))
        assertEquals(2, GeneratorValidator.countSentences("The cat sat. The dog ran!"))
        assertEquals(1, GeneratorValidator.countSentences("Hello world"))
    }
}
