package com.kidsreader.app.core.layout

import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.text.IpaProvider
import com.kidsreader.app.core.text.PinyinProvider
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.GenType
import com.kidsreader.app.domain.LengthUnit
import com.kidsreader.app.domain.LibrarySource
import com.kidsreader.app.domain.ParsedOutput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnotatedDocumentBuilderTest {

    private val builder = AnnotatedDocumentBuilder(
        pinyinProvider = PinyinProvider(engine = { "" }),
        ipaProvider = IpaProvider(),
    )

    private fun zhRequest(entries: List<String>, allow: Boolean = true) = GenRequest(
        language = Language.ZH,
        libraryId = "lib-zh",
        libraryName = "测试库",
        entries = entries,
        allowOutOfLibrary = allow,
        targetRatio = if (allow) 0.1 else 0.0,
        genType = GenType.ARTICLE,
        lengthUnit = LengthUnit.CHARS,
        targetValue = 10,
    )

    private fun enRequest(
        entries: List<String>,
        allow: Boolean = true,
        accent: IpaAccent = IpaAccent.AMERICAN,
    ) = GenRequest(
        language = Language.EN,
        libraryId = "lib-en",
        libraryName = "Test",
        entries = entries,
        allowOutOfLibrary = allow,
        targetRatio = if (allow) 0.3 else 0.0,
        genType = GenType.ARTICLE,
        lengthUnit = LengthUnit.WORDS,
        targetValue = 10,
        ipaAccent = accent,
    )

    @Test
    fun chineseAnnotatesOnlyOutOfLibraryCharsWithModelFallback() {
        val req = zhRequest(entries = listOf("小", "鸟", "在", "天", "上", "飞"))
        val out = ParsedOutput(
            title = "小鸟",
            paragraphs = listOf("小鸟在天上飞，彩虹。"),
            readings = mapOf("彩" to "cǎi", "虹" to "hóng"),
        )
        val doc = builder.build(out, req)
        assertTrue(doc.title.none { it.annotation != null })

        val tokens = doc.paragraphs.flatten()
        assertEquals(TokenKind.CJK, tokens.first().kind)
        assertNull(tokens.first { it.text == "鸟" }.annotation)
        assertEquals("cǎi", tokens.first { it.text == "彩" }.annotation)
        assertEquals("hóng", tokens.first { it.text == "虹" }.annotation)
        val comma = tokens.first { it.text == "，" }
        assertEquals(TokenKind.PUNCT, comma.kind)
        assertNull(comma.annotation)
        assertEquals(TokenKind.PUNCT, tokens.last().kind)
        assertEquals("。", tokens.last().text)
    }

    @Test
    fun chineseDictionaryReadingOverridesModelReading() {
        val req = zhRequest(entries = listOf("小"))
        val out = ParsedOutput(
            title = "",
            paragraphs = listOf("花园"),
            readings = mapOf("花" to "huà", "园" to "yuán"),
        )
        val doc = builder.build(out, req)
        val tokens = doc.paragraphs.flatten()
        assertEquals("huā", tokens.first { it.text == "花" }.annotation)
        assertEquals("yuán", tokens.first { it.text == "园" }.annotation)
    }

    @Test
    fun englishAnnotatesOutOfLibraryContentWordsButNotFunctionWords() {
        val req = enRequest(entries = listOf("cat", "sat", "mat", "ran", "red"))
        val out = ParsedOutput(
            title = "A Happy Cat",
            paragraphs = listOf("The happy dog ran to the red hat."),
            readings = mapOf("happy" to "/ˈhæp.i/", "dog" to "dɔɡ"),
        )
        val doc = builder.build(out, req)

        val titleTokens = doc.title.filter { it.kind != TokenKind.SPACE }
        assertEquals(listOf("A", "Happy", "Cat"), titleTokens.map { it.text })
        assertNull(titleTokens.first { it.text == "A" }.annotation)   // 功能词
        assertEquals("ˈhæp.i", titleTokens.first { it.text == "Happy" }.annotation)
        assertNull(titleTokens.first { it.text == "Cat" }.annotation) // 字库内（大小写不敏感）

        val bodyTokens = doc.paragraphs.flatten().filter { it.kind != TokenKind.SPACE }
        assertNull(bodyTokens.first { it.text == "The" }.annotation) // 功能词
        assertEquals("ˈhæp.i", bodyTokens.first { it.text == "happy" }.annotation)
        assertEquals("dɔɡ", bodyTokens.first { it.text == "dog" }.annotation)
        assertNull(bodyTokens.first { it.text == "ran" }.annotation)
        assertNull(bodyTokens.first { it.text == "to" }.annotation)
        assertNull(bodyTokens.first { it.text == "the" }.annotation)
        assertNull(bodyTokens.first { it.text == "red" }.annotation)
        // 模型漏给的 hat 由内置词典兜底
        assertEquals("hæt", bodyTokens.first { it.text == "hat" }.annotation)
        val period = bodyTokens.last()
        assertEquals(TokenKind.PUNCT, period.kind)
        assertEquals(".", period.text)
        assertNull(period.annotation)
    }

    @Test
    fun englishMissingReadingDoesNotCrashAndStaysUnannotated() {
        val req = enRequest(entries = listOf("cat", "ran"))
        val out = ParsedOutput(
            title = "",
            paragraphs = listOf("The cat ran to a zebra."),
            readings = emptyMap(),
        )
        val doc = builder.build(out, req)
        val zebra = doc.paragraphs.flatten().first { it.text == "zebra" }
        assertNull(zebra.annotation)
        assertEquals(TokenKind.WORD, zebra.kind)
    }

    @Test
    fun englishStrictModeHasNoAnnotationsAtAll() {
        val req = enRequest(entries = listOf("cat", "sat", "mat"), allow = false)
        val out = ParsedOutput(
            title = "A Cat",
            paragraphs = listOf("The cat sat on a mat."),
            readings = mapOf("cat" to "kæt"),
        )
        val doc = builder.build(out, req)
        assertTrue(doc.annotatedTokens().isEmpty())
        assertTrue(doc.paragraphs.flatten().any { it.text == "cat" })
        assertTrue(doc.paragraphs.flatten().all { it.annotation == null })
    }

    @Test
    fun englishBritishGenerationRequestsBritishPromptAccent() {
        val req = enRequest(entries = listOf("cat"), accent = IpaAccent.BRITISH)
        val out = ParsedOutput(
            title = "",
            paragraphs = listOf("A banana."),
            readings = mapOf("banana" to "bəˈnɑː.nə"),
        )
        val doc = builder.build(out, req)
        val banana = doc.paragraphs.flatten().first { it.text == "banana" }
        assertEquals("bəˈnɑː.nə", banana.annotation)
    }

    @Test
    fun multiLibraryAppliesPerLibraryColorAndAnnotateFlag() {
        // 用可预测的假转写：每个字都返回 "pinyin"
        val multiBuilder = AnnotatedDocumentBuilder(
            pinyinProvider = PinyinProvider(engine = { text -> "pan" }),
            ipaProvider = IpaProvider(),
        )
        val sources = listOf(
            LibrarySource("lib-1", "一年级", listOf("小", "明"), colorArgb = 0xFFD24B3E.toInt(), annotate = true),
            LibrarySource("lib-2", "二年级", listOf("鸟", "天"), colorArgb = 0xFF2B6CB0.toInt(), annotate = false),
        )
        val req = GenRequest(
            language = Language.ZH,
            libraryId = "lib-1,lib-2",
            libraryName = "一年级、二年级",
            entries = listOf("小", "明", "鸟", "天"),
            allowOutOfLibrary = true,
            targetRatio = 0.1,
            genType = GenType.ARTICLE,
            lengthUnit = LengthUnit.CHARS,
            targetValue = 10,
            sources = sources,
        )
        val out = ParsedOutput(
            title = "小明",
            paragraphs = listOf("小明看鸟天。"),
            readings = emptyMap(),
        )
        val doc = multiBuilder.build(out, req)
        val body = doc.paragraphs.flatten()
        val xiao = body.first { it.text == "小" }
        val ming = body.first { it.text == "明" }
        val niao = body.first { it.text == "鸟" }
        val tian = body.first { it.text == "天" }
        // 一年级：红色 + 开启标注
        assertEquals(0xFFD24B3E.toInt(), xiao.colorArgb)
        assertEquals(0xFFD24B3E.toInt(), ming.colorArgb)
        assertTrue(xiao.annotation != null)
        assertTrue(ming.annotation != null)
        // 二年级：蓝色 + 不标注
        assertEquals(0xFF2B6CB0.toInt(), niao.colorArgb)
        assertEquals(0xFF2B6CB0.toInt(), tian.colorArgb)
        assertNull(niao.annotation)
        assertNull(tian.annotation)
        // 标题同样带颜色与标注规则
        val titleXiao = doc.title.first { it.text == "小" }
        assertEquals(0xFFD24B3E.toInt(), titleXiao.colorArgb)
        assertTrue(titleXiao.annotation != null)
    }

    @Test
    fun multiLibraryEnglishColorAndAnnotateInLibraryWord() {
        val multiBuilder = AnnotatedDocumentBuilder(
            pinyinProvider = PinyinProvider(engine = { "" }),
            ipaProvider = IpaProvider(),
        )
        val sources = listOf(
            LibrarySource("lib-en-1", "List A", listOf("cat", "sat"), colorArgb = 0xFF2E8B57.toInt(), annotate = true),
            LibrarySource("lib-en-2", "List B", listOf("mat"), colorArgb = null, annotate = false),
        )
        val req = GenRequest(
            language = Language.EN,
            libraryId = "lib-en-1,lib-en-2",
            libraryName = "List A、List B",
            entries = listOf("cat", "sat", "mat"),
            allowOutOfLibrary = false,
            targetRatio = 0.0,
            genType = GenType.SENTENCE,
            lengthUnit = LengthUnit.SENTENCES,
            targetValue = 1,
            sources = sources,
        )
        val out = ParsedOutput(
            title = "",
            paragraphs = listOf("The cat sat on the mat."),
            readings = mapOf("cat" to "kæt"),
        )
        val doc = multiBuilder.build(out, req)
        val tokens = doc.paragraphs.flatten()
        val cat = tokens.first { it.text == "cat" }
        val sat = tokens.first { it.text == "sat" }
        val mat = tokens.first { it.text == "mat" }
        assertEquals(0xFF2E8B57.toInt(), cat.colorArgb)
        // 开启标注后用模型读音（与所选口音一致时）
        assertEquals("kæt", cat.annotation)
        assertNull(mat.colorArgb)
        assertNull(mat.annotation)
    }

    @Test
    fun outOfLibraryFlagMarksOnlyContentTokensOutsideLibrary() {
        val zhReq = zhRequest(entries = listOf("小", "明"), allow = false).withAddedEntry("lib-2", "二年级", "鸟")
        val zhOut = ParsedOutput(title = "小明", paragraphs = listOf("小明看鸟。"), readings = emptyMap())
        val zhDoc = builder.build(zhOut, zhReq)
        val zhTokens = zhDoc.paragraphs.flatten()
        assertTrue(zhTokens.first { it.text == "看" }.outOfLibrary) // 字库外
        assertFalse(zhTokens.first { it.text == "鸟" }.outOfLibrary) // 已加入字库
        assertFalse(zhTokens.first { it.text == "小" }.outOfLibrary)
        assertFalse(zhTokens.first { it.text == "。" }.outOfLibrary)
        assertTrue(zhDoc.title.none { it.outOfLibrary })

        val enReq = enRequest(entries = listOf("cat"), allow = false).withAddedEntry("lib-en-2", "List B", "ran")
        val enOut = ParsedOutput(title = "", paragraphs = listOf("The cat ran fast."), readings = emptyMap())
        val enTokens = builder.build(enOut, enReq).paragraphs.flatten()
        assertTrue(enTokens.first { it.text == "fast" }.outOfLibrary) // 字库外实义词
        assertFalse(enTokens.first { it.text == "ran" }.outOfLibrary) // 已加入字库
        assertFalse(enTokens.first { it.text == "The" }.outOfLibrary) // 功能词
        assertFalse(enTokens.first { it.text == "cat" }.outOfLibrary)
    }

    @Test
    fun refreshedWithLibraryEntriesMakesLaterAddedCharInLibrary() {
        // 生成时「一」不在字库：按字库外显示（标注拼音、outOfLibrary=true）
        val base = zhRequest(entries = listOf("小", "明"), allow = true)
        val out = ParsedOutput(
            title = "小明",
            paragraphs = listOf("小明一。"),
            readings = mapOf("一" to "yī"),
        )
        val before = builder.build(out, base).paragraphs.flatten().first { it.text == "一" }
        assertTrue(before.outOfLibrary)
        assertEquals("yī", before.annotation)
        assertNull(before.colorArgb)

        // 之后把「一」加入该字库：再次打开文章（刷新请求条目）后按字库内样式显示
        val refreshed = base.refreshedWithLibraryEntries(mapOf("lib-zh" to listOf("小", "明", "一")))
        assertTrue("一" in refreshed.entries)
        val after = builder.build(out, refreshed).paragraphs.flatten().first { it.text == "一" }
        assertFalse(after.outOfLibrary)
        assertNull(after.annotation)
        // 与字库内其他字样式一致（颜色都继承来源字库）
        val small = builder.build(out, refreshed).paragraphs.flatten().first { it.text == "小" }
        assertEquals(small.colorArgb, after.colorArgb)
    }

    @Test
    fun refreshedWithLibraryEntriesUpdatesMultiLibrarySourcesAndKeepsOthers() {
        val sources = listOf(
            LibrarySource("lib-1", "一年级", listOf("小", "明"), colorArgb = 0xFF2E8B57.toInt(), annotate = false),
            LibrarySource("lib-2", "二年级", listOf("看"), colorArgb = 0xFF3366CC.toInt(), annotate = false),
        )
        val base = GenRequest(
            language = Language.ZH,
            libraryId = "lib-1,lib-2",
            libraryName = "一年级、二年级",
            entries = listOf("小", "明", "看"),
            allowOutOfLibrary = true,
            targetRatio = 0.1,
            genType = GenType.ARTICLE,
            lengthUnit = LengthUnit.CHARS,
            targetValue = 10,
            sources = sources,
        )
        // 映射只包含 lib-2 的最新条目（新增「一」）；lib-1 未出现，保持原快照
        val refreshed = base.refreshedWithLibraryEntries(mapOf("lib-2" to listOf("看", "一")))
        assertEquals(listOf("小", "明", "看", "一"), refreshed.entries)
        assertEquals(listOf("小", "明"), refreshed.effectiveSources().first { it.libraryId == "lib-1" }.entries)
        val lib2 = refreshed.effectiveSources().first { it.libraryId == "lib-2" }
        assertEquals(listOf("看", "一"), lib2.entries)
        assertEquals(0xFF3366CC.toInt(), lib2.colorArgb)

        val out = ParsedOutput(title = "", paragraphs = listOf("小明看一。"), readings = mapOf("一" to "yī"))
        val token = builder.build(out, refreshed).paragraphs.flatten().first { it.text == "一" }
        assertFalse(token.outOfLibrary)
        assertEquals(0xFF3366CC.toInt(), token.colorArgb)
        assertNull(token.annotation)

        // 没有任何命中或条目未变化时返回同一实例
        assertSame(base, base.refreshedWithLibraryEntries(emptyMap()))
        assertSame(base, base.refreshedWithLibraryEntries(mapOf("lib-2" to listOf("看"))))
        assertSame(base, base.refreshedWithLibraryEntries(mapOf("lib-unknown" to listOf("鸟"))))
    }

    @Test
    fun withAddedEntryUpdatesEntriesAndSourcesForDisplay() {
        val base = zhRequest(entries = listOf("小", "明"), allow = false)
        val added = base.withAddedEntry("lib-2", "二年级", "鸟")
        assertTrue("鸟" in added.entries)
        assertEquals(listOf("小", "明"), added.entries.take(2))
        val source = added.effectiveSources().first { it.libraryId == "lib-2" }
        assertEquals("二年级", source.libraryName)
        assertEquals(listOf("鸟"), source.entries)
        // 重复加入不会产生重复条目
        val again = added.withAddedEntry("lib-2", "二年级", "鸟")
        assertEquals(1, again.entries.count { it == "鸟" })
        assertEquals(1, again.effectiveSources().first { it.libraryId == "lib-2" }.entries.size)
    }

    @Test
    fun chineseTokenCharRangesIndexIntoSpeechTextWithoutAnnotations() {
        val req = zhRequest(entries = listOf("小", "鸟", "在", "天", "上", "飞"))
        val out = ParsedOutput(
            title = "小鸟",
            paragraphs = listOf("小鸟在天上飞，彩虹。", "天空"),
            readings = mapOf("彩" to "cǎi", "虹" to "hóng"),
        )
        val doc = builder.build(out, req)
        val speech = doc.speechText

        // 每个 token 的 charRange 都精确指向 speechText 中自己的正文
        for (token in doc.title + doc.paragraphs.flatten()) {
            assertFalse("token ${token.text} 缺少 charRange", token.charRange.isEmpty())
            assertEquals(token.text, speech.substring(token.charRange.first, token.charRange.last + 1))
        }
        // 只拼接 token.text：不含拼音标注，标题与段落、段落与段落之间为 "\n\n"
        assertEquals("小鸟\n\n小鸟在天上飞，彩虹。\n\n天空", speech)
        assertFalse(speech.contains("cǎi"))
        assertFalse(speech.contains("hóng"))

        val secondParaFirst = doc.paragraphs[1].first()
        assertEquals(
            AnnotatedDocument.SPEECH_PARAGRAPH_GAP,
            speech.substring(secondParaFirst.charRange.first - 2, secondParaFirst.charRange.first),
        )
    }

    @Test
    fun englishTokenCharRangesCoverWholeSpeechTextContiguously() {
        val req = enRequest(entries = listOf("cat", "sat", "mat", "ran", "red"))
        val out = ParsedOutput(
            title = "A Happy Cat",
            paragraphs = listOf("The happy dog ran to the red hat."),
            readings = mapOf("happy" to "/ˈhæp.i/", "dog" to "dɔɡ"),
        )
        val doc = builder.build(out, req)
        val speech = doc.speechText
        val all = doc.title + doc.paragraphs.flatten()
        for (token in all) {
            assertFalse(token.charRange.isEmpty())
            assertEquals(token.text, speech.substring(token.charRange.first, token.charRange.last + 1))
        }
        // token 按顺序首尾相接；标题与正文之间跳过 "\n\n" 分隔，最终覆盖整个朗读文本
        var cursor = 0
        val gap = AnnotatedDocument.SPEECH_PARAGRAPH_GAP
        for (token in doc.title) {
            assertEquals(cursor, token.charRange.first)
            cursor = token.charRange.last + 1
        }
        if (doc.title.isNotEmpty() && doc.paragraphs.isNotEmpty()) {
            assertEquals(gap, speech.substring(cursor, cursor + gap.length))
            cursor += gap.length
        }
        for (token in doc.paragraphs.flatten()) {
            assertEquals(cursor, token.charRange.first)
            cursor = token.charRange.last + 1
        }
        assertEquals(speech.length, cursor)
        assertEquals("A Happy Cat\n\nThe happy dog ran to the red hat.", speech)
        assertFalse(speech.contains("ˈhæp.i"))
        assertFalse(speech.contains("dɔɡ"))
    }
}
