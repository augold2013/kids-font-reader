package com.kidsreader.app.core.tts

import com.kidsreader.app.core.text.TextNormalizer
import java.util.Locale

/** 朗读语言：中文用 [Locale.CHINA]，英文用 [Locale.US]。 */
enum class TtsLanguage(val locale: Locale) {
    ZH(Locale.CHINA),
    EN(Locale.US),
}

/**
 * 一个朗读分块：text 是朗读全文 [start, end) 的子串
 * （连续中文 / 连续英文各成一块；空白、标点、数字等中性字符归入相邻块）。
 */
data class TtsChunk(
    val text: String,
    val language: TtsLanguage,
    /** 在朗读全文中的起始字符下标（含）。 */
    val start: Int,
    /** 在朗读全文中的结束字符下标（不含）。 */
    val end: Int,
)

/** 当前朗读高亮区间 [start, end)，坐标与 [com.kidsreader.app.core.layout.AnnotatedDocument.speechText] 一致。 */
data class TtsHighlight(val start: Int, val end: Int) {
    val length: Int get() = (end - start).coerceAtLeast(0)

    /** 是否与 token 的字符区间（IntRange，闭区间 [first, last]）有交叠。 */
    fun overlaps(tokenRange: IntRange): Boolean {
        if (tokenRange.isEmpty() || start >= end) return false
        return start <= tokenRange.last && tokenRange.first < end
    }
}

/**
 * 纯 Kotlin 的朗读分段器（无 Android 依赖，可 JVM 单测）：
 * - 连续汉字 → 中文块；连续拉丁字母 → 英文块；
 * - 空白/标点/数字等中性字符跟随相邻块：一般归入前一块，位于全文开头时归入后一块；
 * - 只含标点/空白、没有可朗读字符的碎片不送入 TTS；
 * - 分段只做下标切片，不修改原文（标点保留，重复字保留），因此块起点 + 回调偏移 = 全文偏移。
 */
object TtsSegmenter {

    fun segment(text: String, defaultLanguage: TtsLanguage = TtsLanguage.ZH): List<TtsChunk> {
        if (text.isBlank()) return emptyList()
        val n = text.length
        val langs = arrayOfNulls<TtsLanguage>(n)
        var i = 0
        while (i < n) {
            val cp = text.codePointAt(i)
            val count = Character.charCount(cp)
            val lang = when {
                TextNormalizer.isCjk(cp) -> TtsLanguage.ZH
                Character.isLetter(cp) -> TtsLanguage.EN
                else -> null
            }
            for (k in 0 until count) {
                if (i + k < n) langs[i + k] = lang
            }
            i += count
        }
        // 开头若有中性字符（引号、数字、空格等），先看后面第一个有语言的字符；全文都没有语言时用默认语言
        val firstDecisive = (0 until n).firstNotNullOfOrNull { langs[it] } ?: defaultLanguage
        val chunks = ArrayList<TtsChunk>()
        var runStart = 0
        var current = firstDecisive
        for (idx in 0 until n) {
            val l = langs[idx]
            if (l != null && l != current) {
                addChunk(chunks, text, runStart, idx, current)
                runStart = idx
                current = l
            }
        }
        addChunk(chunks, text, runStart, n, current)
        return chunks
    }

    /**
     * 从全局偏移 [offset] 开始截取剩余分块（暂停后继续 / 调速后从当前高亮处重读）：
     * 已读完的块丢弃；跨过 offset 的块从 offset 截断，返回块的 start 仍为全文坐标，
     * 这样回调的 start/end 加上 chunk.start 仍是全文坐标。
     */
    fun remaining(chunks: List<TtsChunk>, offset: Int): List<TtsChunk> {
        if (offset <= 0) return chunks
        val out = ArrayList<TtsChunk>()
        for (c in chunks) {
            if (c.end <= offset) continue
            if (offset > c.start) {
                val cut = offset - c.start
                val sub = c.text.substring(cut)
                if (sub.isNotBlank() && sub.any { it.isLetterOrDigit() }) {
                    out += c.copy(text = sub, start = offset)
                }
            } else {
                if (c.text.isNotBlank()) out += c
            }
        }
        return out
    }

    private fun addChunk(
        out: MutableList<TtsChunk>,
        text: String,
        start: Int,
        end: Int,
        lang: TtsLanguage,
    ) {
        if (end <= start) return
        val sub = text.substring(start, end)
        if (sub.isBlank()) return
        // 纯标点/符号碎片没有可朗读内容，不送入 TTS（避免空 utterance 报错）
        if (sub.none { it.isLetterOrDigit() }) return
        out += TtsChunk(sub, lang, start, end)
    }
}
