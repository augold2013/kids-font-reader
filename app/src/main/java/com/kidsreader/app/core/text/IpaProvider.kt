package com.kidsreader.app.core.text

import com.kidsreader.app.core.model.IpaAccent

/**
 * 英文 IPA 数据源。
 *
 * - 模型 readings 为主（Prompt 已明确要求所选口音），需与生成时口音一致才采用；
 * - 模型漏给或口音被切换时：查内置常见词词典（美式/英式两套），取所选口音；
 * - 仍没有结果时返回空（宁可不标注，也不显示错误音标）。
 */
class IpaProvider(
    private val dictionary: Map<String, IpaPair> = IpaDictionary.ENTRIES,
) {
    fun resolve(
        word: String,
        accent: IpaAccent,
        modelReadings: Map<String, String> = emptyMap(),
        generatedAccent: IpaAccent = accent,
    ): ResolvedReading {
        val key = normalizeKey(word)
        if (key.isEmpty()) return ResolvedReading(null, ReadingSource.NONE)
        val pair = dictionary[key]
        val model = normalizeIpa(modelReadings[key] ?: modelReadings[word.trim()])

        if (generatedAccent == accent) {
            if (model != null) return ResolvedReading(model, ReadingSource.MODEL)
            pair?.let { return ResolvedReading(it.forAccent(accent), ReadingSource.DICTIONARY) }
            return ResolvedReading(null, ReadingSource.NONE)
        }

        // 显示口音与生成时口音不同：只采用明确属于所选口音的本地词典结果，避免张冠李戴
        pair?.let { return ResolvedReading(it.forAccent(accent), ReadingSource.DICTIONARY) }
        return ResolvedReading(null, ReadingSource.NONE)
    }

    companion object {
        fun normalizeKey(word: String): String =
            word.trim().replace('\u2019', '\'').replace('’', '\'').lowercase()

        /**
         * 归一化模型返回的 IPA：去掉外围 /.../、[...]、(...)；多候选取第一个；压缩空白。
         * 例："/ˈæp.əl/" -> "ˈæp.əl"；"[kæt]" -> "kæt"。
         */
        fun normalizeIpa(raw: String?): String? {
            if (raw == null) return null
            var s = raw.trim()
            if (s.isEmpty()) return null
            s = s.trim('/', '[', ']', '(', ')', '（', '）').trim()
            // 斜杠可能既是音标分隔符又是“美式 /英式”的标签分隔：跳过纯标签片段
            val slashParts = s.split('/')
                .map { it.trim() }
                .filter { part ->
                    part.isNotEmpty() && part.lowercase() !in LABELS
                }
            if (slashParts.isNotEmpty()) s = slashParts.first()
            s = s.substringBefore(';').substringBefore('；')
                .substringBefore(" or ").substringBefore(" 或 ")
                .substringBefore(',').substringBefore('，')
                .trim()
                .trim('[', ']', '(', ')', '（', '）')
                .trim()
            if (s.isEmpty()) return null
            s = s.replace(Regex("\\s+"), " ")
            return s.ifEmpty { null }
        }

        private val LABELS = setOf(
            "us", "uk", "ame", "bre", "american", "british", "american english", "british english",
            "美", "英", "美式", "英式", "美音", "英音",
        )
    }
}
