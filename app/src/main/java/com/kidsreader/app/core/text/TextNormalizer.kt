package com.kidsreader.app.core.text

/**
 * 字库条目归一化与去重（纯 Kotlin，无 Android 依赖，可直接 JVM 单测）。
 *
 * 中文：一条 = 一个汉字（CJK 统一表意文字，含扩展 A/B 区）。其余字符（标点、空白、字母、数字）全部忽略。
 * 英文：一条 = 一个单词，仅保留字母及词内撇号/连字符；去重键为小写。
 */
object TextNormalizer {

    fun isCjk(cp: Int): Boolean =
        cp in 0x4E00..0x9FFF ||      // CJK Unified Ideographs
            cp in 0x3400..0x4DBF ||  // Extension A
            cp in 0xF900..0xFAFF ||  // Compatibility Ideographs
            cp in 0x20000..0x2A6DF   // Extension B

    /** 按出现顺序提取文本中的全部汉字（保留重复），供统计「去重」数量。 */
    fun scanZh(raw: String): List<String> {
        val all = ArrayList<String>()
        var i = 0
        while (i < raw.length) {
            val cp = raw.codePointAt(i)
            if (isCjk(cp)) all.add(String(Character.toChars(cp)))
            i += Character.charCount(cp)
        }
        return all
    }

    /** 返回去重后、按首次出现顺序排列的汉字列表。 */
    fun normalizeZh(raw: String): List<String> = scanZh(raw).distinct()

    /** 按出现顺序提取全部英文单词（保留重复）：Pair(去重键=小写, 展示原形)。 */
    fun scanEn(raw: String): List<Pair<String, String>> =
        WORD_REGEX.findAll(raw).map { m ->
            val display = m.value.replace('\u2019', '\'')
            display.lowercase() to display
        }.toList()

    /**
     * 返回去重后的英文单词：Pair(去重键=小写, 展示原形=首次出现的拼写)。
     */
    fun normalizeEn(raw: String): List<Pair<String, String>> =
        scanEn(raw).distinctBy { it.first }

    private val WORD_REGEX = Regex("[A-Za-z]+(?:['\u2019\\-][A-Za-z]+)*")
}
