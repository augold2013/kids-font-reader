package com.kidsreader.app.core.layout

import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.text.IpaProvider
import com.kidsreader.app.core.text.PinyinProvider
import com.kidsreader.app.core.text.TextNormalizer
import com.kidsreader.app.domain.FunctionWords
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.LibrarySource
import com.kidsreader.app.domain.ParsedOutput

/** 排版 token 类型。 */
enum class TokenKind {
    /** 单个汉字。 */
    CJK,

    /** 英文单词（含词内撇号/连字符）。 */
    WORD,

    /** 空白（英文词间空格等），不参与标注，行首会被丢弃。 */
    SPACE,

    /** 标点，参与避头尾规则。 */
    PUNCT,

    /** 数字或其他连续符号，不标注。 */
    OTHER,
}

/**
 * 一个排版 token：下半部分正文 [text]，上方可选标注 [annotation]（仅字库外条目有）。
 */
data class DocToken(
    val text: String,
    val annotation: String? = null,
    val kind: TokenKind,
    /**
     * 正文 [text] 在 [AnnotatedDocument.speechText] 中的字符区间（闭区间，等价于半开区间 [first, last + 1)）。
     * 由 [AnnotatedDocumentBuilder] 统一回填；手工构造的 token 默认为 [IntRange.EMPTY]。
     */
    val charRange: IntRange = IntRange.EMPTY,
    /** 来源字库自定义的字体颜色（ARGB）；null 表示跟随阅读主题的默认正文/标题颜色。 */
    val colorArgb: Int? = null,
    /** 是否属于字库外的条目（阅读页长按可添加到字库）。标点、空白、数字与英文功能词恒为 false。 */
    val outOfLibrary: Boolean = false,
)

/** 待排版的带标注文档：标题 + 若干段落，均已切分为 token。 */
data class AnnotatedDocument(
    val title: List<DocToken>,
    val paragraphs: List<List<DocToken>>,
) {
    val isEmpty: Boolean get() = title.isEmpty() && paragraphs.all { it.isEmpty() }

    /** 全部带标注的 token（按出现顺序）。 */
    fun annotatedTokens(): List<DocToken> =
        (title + paragraphs.flatten()).filter { !it.annotation.isNullOrBlank() }

    /**
     * 朗读用纯文本：标题 + 空行 + 各段正文，**只由 token.text 拼接**，绝不包含拼音/音标等标注文本。
     * 每个 token 的 [DocToken.charRange] 指向该文本中的字符区间，TTS 回调的 [start, end) 可直接映射回 token。
     */
    val speechText: String
        get() = buildString {
            val hasBody = paragraphs.isNotEmpty()
            if (title.isNotEmpty()) {
                for (t in title) append(t.text)
                if (hasBody) append(SPEECH_PARAGRAPH_GAP)
            }
            paragraphs.forEachIndexed { index, paragraph ->
                if (index > 0) append(SPEECH_PARAGRAPH_GAP)
                for (t in paragraph) append(t.text)
            }
        }

    companion object {
        /** 朗读文本里标题与正文、段落与段落之间的分隔（让 TTS 自然停顿，字符本身不发音）。 */
        const val SPEECH_PARAGRAPH_GAP = "\n\n"
    }
}

/**
 * 把生成结果转为带标注的文档：
 * - 中文：逐字 token，仅字库外汉字标注拼音（[PinyinProvider]：词表 > ICU > 模型）；
 * - 英文：逐词 token，仅字库外且非功能词的单词标注 IPA（[IpaProvider]：模型 > 常见词词典）；
 * - 标点、空白、数字不标注；缺失读音的条目容忍为空，不崩溃。
 */
class AnnotatedDocumentBuilder(
    private val pinyinProvider: PinyinProvider,
    private val ipaProvider: IpaProvider,
) {
    /** 字库条目 -> 来源字库（用于取颜色与是否标注拼音/音标）；重叠条目以先选中的字库为准。 */
    private data class SourceLookup(
        val zh: Map<String, LibrarySource>,
        val en: Map<String, LibrarySource>,
    )

    private fun lookupOf(request: GenRequest): SourceLookup {
        val zh = HashMap<String, LibrarySource>()
        val en = HashMap<String, LibrarySource>()
        for (s in request.effectiveSources()) {
            for (e in s.entries) {
                zh.putIfAbsent(e, s)
                en.putIfAbsent(IpaProvider.normalizeKey(e), s)
            }
        }
        return SourceLookup(zh, en)
    }

    fun build(
        output: ParsedOutput,
        request: GenRequest,
        displayAccent: IpaAccent = request.ipaAccent,
    ): AnnotatedDocument {
        val lookup = lookupOf(request)
        val rawTitle = tokenize(output.title, request, output.readings, displayAccent, lookup)
        val rawParagraphs = output.paragraphs
            .map { tokenize(it, request, output.readings, displayAccent, lookup) }
            .filter { it.isNotEmpty() }

        // 按 AnnotatedDocument.speechText 的拼接顺序回填每个 token 的字符区间，保证 TTS 回传区间能精确映射回 token。
        var offset = 0
        fun place(tokens: List<DocToken>): List<DocToken> = tokens.map { t ->
            val start = offset
            offset += t.text.length
            t.copy(charRange = start until offset)
        }
        val title: List<DocToken> = if (rawTitle.isEmpty()) {
            emptyList()
        } else {
            place(rawTitle).also {
                if (rawParagraphs.isNotEmpty()) offset += AnnotatedDocument.SPEECH_PARAGRAPH_GAP.length
            }
        }
        val paragraphs: List<List<DocToken>> = rawParagraphs.mapIndexed { index, p ->
            if (index > 0) offset += AnnotatedDocument.SPEECH_PARAGRAPH_GAP.length
            place(p)
        }
        return AnnotatedDocument(title = title, paragraphs = paragraphs)
    }

    private fun tokenize(
        text: String,
        request: GenRequest,
        modelReadings: Map<String, String>,
        displayAccent: IpaAccent,
        lookup: SourceLookup,
    ): List<DocToken> = when (request.language) {
        Language.ZH -> tokenizeZh(text, request, modelReadings, lookup)
        Language.EN -> tokenizeEn(text, request, displayAccent, modelReadings, lookup)
    }

    private fun tokenizeZh(
        text: String,
        request: GenRequest,
        modelReadings: Map<String, String>,
        lookup: SourceLookup,
    ): List<DocToken> {
        if (text.isBlank()) return emptyList()
        val lib = request.entries.toHashSet()
        val resolution = pinyinProvider.resolve(text, modelReadings)
        val out = ArrayList<DocToken>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val count = Character.charCount(cp)
            val ch = String(Character.toChars(cp))
            when {
                TextNormalizer.isCjk(cp) -> {
                    val owner = lookup.zh[ch]
                    val isOut = owner == null && ch !in lib
                    // 字库外汉字：照旧标注；字库内汉字：仅当该字库开启「标注拼音」时标注
                    val annotation = when {
                        owner != null -> if (owner.annotate) resolution.readingAt(i) else null
                        ch !in lib -> resolution.readingAt(i)
                        else -> null
                    }
                    out += DocToken(
                        text = ch,
                        annotation = annotation,
                        kind = TokenKind.CJK,
                        colorArgb = owner?.colorArgb,
                        outOfLibrary = isOut,
                    )
                    i += count
                }

                Character.isWhitespace(cp) -> {
                    var j = i
                    while (j < text.length) {
                        val c = text.codePointAt(j)
                        if (!Character.isWhitespace(c)) break
                        j += Character.charCount(c)
                    }
                    out += DocToken(" ", null, TokenKind.SPACE)
                    i = j
                }

                isPunctuation(ch) -> {
                    out += DocToken(ch, null, TokenKind.PUNCT)
                    i += count
                }

                else -> {
                    // 连续的数字/拉丁字母等合并为一个 token，避免被拆散
                    val sb = StringBuilder()
                    var j = i
                    while (j < text.length) {
                        val c = text.codePointAt(j)
                        val s = String(Character.toChars(c))
                        if (TextNormalizer.isCjk(c) || Character.isWhitespace(c) || isPunctuation(s)) break
                        sb.append(s)
                        j += Character.charCount(c)
                    }
                    if (sb.isEmpty()) {
                        out += DocToken(ch, null, TokenKind.OTHER)
                        i += count
                    } else {
                        out += DocToken(sb.toString(), null, TokenKind.OTHER)
                        i = j
                    }
                }
            }
        }
        return out
    }

    private fun tokenizeEn(
        text: String,
        request: GenRequest,
        displayAccent: IpaAccent,
        modelReadings: Map<String, String>,
        lookup: SourceLookup,
    ): List<DocToken> {
        if (text.isBlank()) return emptyList()
        val lib = request.entries.map { IpaProvider.normalizeKey(it) }.toHashSet()
        val cache = HashMap<String, String?>()
        fun isOut(norm: String): Boolean {
            val owner = lookup.en[norm]
            return owner == null && norm !in lib && norm !in FunctionWords.EN
        }
        fun annotationFor(word: String): String? {
            val norm = IpaProvider.normalizeKey(word)
            val owner = lookup.en[norm]
            if (owner != null) {
                // 字库内单词：仅当该字库开启「标注音标」时标注
                if (!owner.annotate) return null
            } else if (norm in lib || norm in FunctionWords.EN) {
                return null
            }
            return cache.getOrPut(norm) {
                ipaProvider.resolve(
                    word = norm,
                    accent = displayAccent,
                    modelReadings = modelReadings,
                    generatedAccent = request.ipaAccent,
                ).text
            }
        }

        val out = ArrayList<DocToken>()
        for (m in EN_TOKEN_REGEX.findAll(text)) {
            val tok = m.value
            when {
                tok.all { it.isWhitespace() } -> out += DocToken(" ", null, TokenKind.SPACE)
                tok.first().isLetter() -> {
                    val norm = IpaProvider.normalizeKey(tok)
                    out += DocToken(
                        text = tok,
                        annotation = annotationFor(tok),
                        kind = TokenKind.WORD,
                        colorArgb = lookup.en[norm]?.colorArgb,
                        outOfLibrary = isOut(norm),
                    )
                }
                tok.first().isDigit() -> out += DocToken(tok, null, TokenKind.OTHER)
                else -> out += DocToken(tok, null, TokenKind.PUNCT)
            }
        }
        return out
    }

    private fun isPunctuation(s: String): Boolean {
        if (s.length != 1) return false
        val c = s[0]
        if (c in PUNCT_CHARS) return true
        return when (Character.getType(c)) {
            Character.CONNECTOR_PUNCTUATION.toInt(),
            Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(),
            Character.END_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt(),
            -> true
            else -> false
        }
    }

    private companion object {
        const val PUNCT_CHARS = "，。！？；：、（）《》「」『』【】〔〕〈〉…—～·“”‘’.,!?;:()[]{}<>/\\|@#$%^&*_+=~`\"'-"
        val EN_TOKEN_REGEX = Regex("\\s+|[A-Za-z]+(?:['’\\-][A-Za-z]+)*|\\d+|[^\\sA-Za-z0-9]")
    }
}
