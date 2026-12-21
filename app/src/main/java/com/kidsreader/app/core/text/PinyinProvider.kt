package com.kidsreader.app.core.text

import android.icu.text.Transliterator
import kotlin.math.max
import kotlin.math.min

/** 读音来源，便于在测试/调试中区分是哪一层给出的结果。 */
enum class ReadingSource {
    /** 内置多音字/轻声词表（最高优先级）。 */
    PHRASE,

    /** 本地词典（ICU Han-Latin 上下文转写）。 */
    DICTIONARY,

    /** 模型返回的 readings（本地缺失时的兜底）。 */
    MODEL,

    NONE,
}

data class ResolvedReading(
    val text: String?,
    val source: ReadingSource,
)

/** 词典/内置词表与模型读音不一致的记录（以词典为准，仅留痕）。 */
data class PinyinConflict(
    val char: String,
    val dictionary: String,
    val model: String,
    val context: String,
)

data class PinyinResolution(
    /** 与输入文本的 UTF-16 下标一一对应；非汉字或未解析位置为 [ReadingSource.NONE]。 */
    val readings: List<ResolvedReading>,
    val conflicts: List<PinyinConflict>,
) {
    fun readingAt(index: Int): String? = readings.getOrNull(index)?.text
}

/**
 * Android 内置 ICU 的 Han-Latin 转写器（API 26+）。
 * 对整段连续汉字做转写，ICU 会按词组/语境选择多音字读音并输出带声调拼音。
 */
object IcuHanLatin {
    private val holder = object : ThreadLocal<Transliterator?>() {
        override fun initialValue(): Transliterator? = try {
            Transliterator.getInstance("Han-Latin")
        } catch (e: Throwable) {
            null
        }
    }

    fun transliterate(text: String): String {
        val engine = holder.get() ?: return ""
        return try {
            engine.transliterate(text)
        } catch (e: Throwable) {
            ""
        }
    }
}

/**
 * 中文拼音数据源（纯 Kotlin，可注入转写引擎用于 JVM 单测）。
 *
 * 优先级：内置多音词/轻声词表 > ICU 上下文词典 > 单字 ICU > 模型 readings；
 * 词典与模型冲突时以词典为准，并把冲突记入 [PinyinResolution.conflicts]。
 */
class PinyinProvider(
    private val engine: (String) -> String = { IcuHanLatin.transliterate(it) },
    phrases: Map<String, String> = PinyinPhrases.RAW,
) {
    private val phraseEntries: List<Pair<String, List<String>>> = phrases
        .map { (phrase, raw) -> phrase to raw.trim().split(WHITESPACE) }
        .filter { (phrase, syllables) -> phrase.isNotEmpty() && syllables.size == phrase.length }
        .sortedByDescending { it.first.length }

    fun resolve(text: String, modelReadings: Map<String, String> = emptyMap()): PinyinResolution {
        val readings = MutableList(text.length) { ResolvedReading(null, ReadingSource.NONE) }
        val fixed = BooleanArray(text.length)

        // 1) 内置多音词/轻声词表（最长匹配）
        var i = 0
        while (i < text.length) {
            var matched = false
            for ((phrase, syllables) in phraseEntries) {
                if (i + phrase.length <= text.length && text.startsWith(phrase, i)) {
                    for (j in phrase.indices) {
                        readings[i + j] = ResolvedReading(syllables[j], ReadingSource.PHRASE)
                        fixed[i + j] = true
                    }
                    i += phrase.length
                    matched = true
                    break
                }
            }
            if (!matched) i++
        }

        // 2) 连续未固定汉字交给 ICU 做上下文转写；失败则逐字兜底
        var p = 0
        while (p < text.length) {
            val cp = text.codePointAt(p)
            if (!fixed[p] && TextNormalizer.isCjk(cp)) {
                val run = ArrayList<Pair<Int, String>>()
                var q = p
                while (q < text.length) {
                    val c = text.codePointAt(q)
                    if (!fixed[q] && TextNormalizer.isCjk(c)) {
                        run.add(q to String(Character.toChars(c)))
                        q += Character.charCount(c)
                    } else {
                        break
                    }
                }
                fillRun(run, readings)
                p = q
            } else {
                p += Character.charCount(cp)
            }
        }

        // 3) 模型 readings：本地缺失时兜底；已有本地读音则做交叉校验并记录冲突
        val conflicts = ArrayList<PinyinConflict>()
        var idx = 0
        while (idx < text.length) {
            val cp = text.codePointAt(idx)
            val charStr = String(Character.toChars(cp))
            if (TextNormalizer.isCjk(cp)) {
                val model = normalizeSingleReading(modelReadings[charStr])
                val current = readings[idx]
                if (current.text.isNullOrBlank()) {
                    if (model != null) readings[idx] = ResolvedReading(model, ReadingSource.MODEL)
                } else if (model != null && !sameReading(current.text, model)) {
                    conflicts += PinyinConflict(
                        char = charStr,
                        dictionary = current.text,
                        model = model,
                        context = contextAround(text, idx),
                    )
                }
            }
            idx += Character.charCount(cp)
        }

        return PinyinResolution(readings, conflicts)
    }

    private fun fillRun(run: List<Pair<Int, String>>, readings: MutableList<ResolvedReading>) {
        if (run.isEmpty()) return
        val runText = run.joinToString("") { it.second }
        val syllables = syllablesOf(safeTransliterate(runText))
        if (syllables.size == run.size) {
            run.forEachIndexed { k, (index, _) ->
                readings[index] = ResolvedReading(syllables[k], ReadingSource.DICTIONARY)
            }
            return
        }
        // 整段输出无法逐字对齐时逐字转写
        for ((index, ch) in run) {
            val one = syllablesOf(safeTransliterate(ch))
            if (one.size == 1) {
                readings[index] = ResolvedReading(one[0], ReadingSource.DICTIONARY)
            }
        }
    }

    private fun safeTransliterate(text: String): String = try {
        engine(text)
    } catch (e: Throwable) {
        ""
    }

    private fun syllablesOf(raw: String): List<String> =
        SYLLABLE_REGEX.findAll(raw)
            .map { normalizeSyllable(it.value) }
            .filter { it.isNotEmpty() }
            .toList()

    private fun contextAround(text: String, index: Int): String {
        val start = max(0, index - 4)
        val end = min(text.length, index + 5)
        return text.substring(start, end)
    }

    companion object {
        private val WHITESPACE = Regex("\\s+")
        private val SYLLABLE_REGEX = Regex(
            "[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜüńňǹḿĀÁǍÀĒÉĚÈĪÍǏÌŌÓǑÒŪÚǓÙǕǗǙǛÜ]+",
        )
        private val NUMERIC_TONE = Regex("^([A-Za-züÜvV:]+)([0-5])$")

        /** 归一化单个汉字的读音：去引号/斜杠、多候选取第一个、数字声调转声调符号。 */
        fun normalizeSingleReading(raw: String?): String? {
            if (raw == null) return null
            var s = raw.trim()
            if (s.isEmpty()) return null
            s = s.trim('/', '[', ']', '(', ')', '（', '）', '"', '\'').trim()
            s = s.substringBefore('/').substringBefore(';').substringBefore('；')
                .substringBefore(',').substringBefore('，')
                .substringBefore('(').substringBefore('（').trim()
            if (s.isEmpty()) return null
            val tokens = s.split(WHITESPACE).filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return null
            // 单字读音只取第一个音节（兼容模型偶尔多给的情况）
            return normalizeSyllable(tokens.first()).ifEmpty { null }
        }

        private fun normalizeSyllable(token: String): String {
            val t = token.trim().trim('\'', '"')
            if (t.isEmpty()) return ""
            val m = NUMERIC_TONE.matchEntire(t)
            return if (m != null) {
                applyTone(m.groupValues[1], m.groupValues[2].toInt())
            } else {
                t.lowercase().replace("u:", "ü").replace("v", "ü")
            }
        }

        private fun applyTone(raw: String, tone: Int): String {
            val s = raw.lowercase().replace("u:", "ü").replace("v", "ü")
            if (tone !in 1..4) return s
            val target = when {
                s.contains('a') -> s.indexOf('a')
                s.contains('o') -> s.indexOf('o')
                s.contains('e') -> s.indexOf('e')
                s.contains('ü') -> s.indexOf('ü')
                else -> s.indexOfLast { it == 'i' || it == 'u' }
            }
            if (target < 0) return s
            val marked = when (s[target]) {
                'a' -> "āáǎà"[tone - 1]
                'o' -> "ōóǒò"[tone - 1]
                'e' -> "ēéěè"[tone - 1]
                'i' -> "īíǐì"[tone - 1]
                'u' -> "ūúǔù"[tone - 1]
                'ü' -> "ǖǘǚǜ"[tone - 1]
                else -> return s
            }
            return s.substring(0, target) + marked + s.substring(target + 1)
        }

        private fun sameReading(a: String, b: String): Boolean =
            a.trim().lowercase() == b.trim().lowercase()
    }
}
