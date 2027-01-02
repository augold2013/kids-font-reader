package com.kidsreader.app.domain

import com.kidsreader.app.ai.AiError
import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language

enum class GenType(val label: String) {
    SENTENCE("单句"),
    ARTICLE("文章"),
}

enum class LengthUnit(val labelZh: String, val labelEn: String) {
    SENTENCES("句子数", "句子数"),
    CHARS("字数", "字数"),
    WORDS("字数", "单词数"),
}

/**
 * 生成时选中的一个字库及其样式：
 * [colorArgb] 不为空时，该字库的条目在正文/标题中以该颜色显示；
 * [annotate] 为 true 时，该字库内的条目也会标注拼音（中文）或音标（英文）。
 */
data class LibrarySource(
    val libraryId: String,
    val libraryName: String,
    val entries: List<String>,
    val colorArgb: Int? = null,
    val annotate: Boolean = false,
)

/** 一次生成任务的完整快照（可原样用于「重新生成」）。 */
data class GenRequest(
    val language: Language,
    val libraryId: String,
    val libraryName: String,
    val entries: List<String>,
    val allowOutOfLibrary: Boolean,
    val targetRatio: Double,
    val genType: GenType,
    val lengthUnit: LengthUnit,
    val targetValue: Int,
    val topic: String = "",
    val ipaAccent: IpaAccent = IpaAccent.AMERICAN,
    /** 多字库生成时各字库的条目与样式；旧历史记录为空时回退为单字库（[libraryId]/[libraryName]/[entries]）。 */
    val sources: List<LibrarySource> = emptyList(),
) {
    /** 实际生效的字库来源列表（兼容旧数据）。 */
    fun effectiveSources(): List<LibrarySource> =
        if (sources.isNotEmpty()) {
            sources
        } else if (entries.isNotEmpty()) {
            listOf(LibrarySource(libraryId = libraryId, libraryName = libraryName, entries = entries))
        } else {
            emptyList()
        }

    /** 实际生效的字库外目标比例：完全模式恒为 0，允许模式限制在 0–30%。 */
    val effectiveRatioTarget: Double
        get() = if (allowOutOfLibrary) targetRatio.coerceIn(0.0, MAX_OUT_RATIO) else 0.0

    /** 目标比例为 0（或完全模式）时等同于「零字库外内容」。 */
    val zeroTolerance: Boolean get() = effectiveRatioTarget <= 0.0

    /** 允许模式且目标比例 > 0 时，才需要模型为字库外条目提供读音/音标。 */
    val needsReadings: Boolean get() = allowOutOfLibrary && targetRatio > 0.0

    /**
     * 阅读时把字库外的字/词加入某个字库后，得到一份「已包含该条目」的请求快照：
     * 重新构建文档时该条目不再按字库外标注，并采用目标字库的颜色/标注样式。
     */
    fun withAddedEntry(libraryId: String, libraryName: String, entry: String): GenRequest {
        val item = entry.trim()
        if (item.isEmpty()) return this
        fun key(s: String) = if (language == Language.EN) s.lowercase() else s
        val itemKey = key(item)
        val newEntries = if (entries.any { key(it) == itemKey }) entries else entries + item
        val base = effectiveSources()
        val newSources = if (base.any { it.libraryId == libraryId }) {
            base.map { source ->
                if (source.libraryId == libraryId && source.entries.none { key(it) == itemKey }) {
                    source.copy(entries = source.entries + item)
                } else {
                    source
                }
            }
        } else {
            base + LibrarySource(libraryId = libraryId, libraryName = libraryName, entries = listOf(item))
        }
        return copy(entries = newEntries, sources = newSources)
    }

    /**
     * 用字库当前的最新条目刷新请求里的字库匹配快照（用于打开「文章库」文章时重新匹配字库）：
     * - [currentEntriesByLibraryId]：字库 id -> 当前条目（display）列表；
     * - 只有出现在该映射中的字库会更新，未出现的字库（如已删除）保留原快照；
     * - 单字库旧记录（[sources] 为空）只更新 [entries]；多字库记录逐个更新 [sources] 并按来源顺序重新合并 [entries]；
     * - 没有任何变化时返回 `this`。
     */
    fun refreshedWithLibraryEntries(currentEntriesByLibraryId: Map<String, List<String>>): GenRequest {
        if (currentEntriesByLibraryId.isEmpty()) return this
        if (sources.isEmpty()) {
            if (libraryId.isBlank()) return this
            val latest = currentEntriesByLibraryId[libraryId] ?: return this
            return if (latest == entries) this else copy(entries = latest)
        }
        val updatedSources = sources.map { source ->
            val latest = currentEntriesByLibraryId[source.libraryId]
            if (latest != null && latest != source.entries) source.copy(entries = latest) else source
        }
        if (updatedSources == sources) return this
        val merged = LinkedHashSet<String>()
        for (source in updatedSources) merged.addAll(source.entries)
        return copy(entries = merged.toList(), sources = updatedSources)
    }

    val unitLabel: String
        get() = when (lengthUnit) {
            LengthUnit.SENTENCES -> "句"
            LengthUnit.CHARS -> "字"
            LengthUnit.WORDS -> "词"
        }

    companion object {
        const val MAX_OUT_RATIO = 0.30
    }
}

/** 解析后的模型输出（客户端权威校验的对象）。 */
data class ParsedOutput(
    val title: String,
    val paragraphs: List<String>,
    val readings: Map<String, String>,
) {
    val body: String get() = paragraphs.joinToString("\n")
}

data class OutItem(
    val text: String,
    val count: Int,
    val reading: String?,
)

data class ValidationIssue(
    val code: String,
    val message: String,
)

data class GenStats(
    val unitCount: Int,
    val sentenceCount: Int,
    val countedTotal: Int,
    val outOfLibCount: Int,
    val ratio: Double,
    val targetRatio: Double,
    val ratioMet: Boolean,
    val lengthMet: Boolean,
    val titleOutCount: Int,
)

data class ValidationReport(
    val passed: Boolean,
    val issues: List<ValidationIssue>,
    val stats: GenStats,
    val bodyOutItems: List<OutItem>,
    val titleOutItems: List<OutItem>,
)

sealed interface GenerationOutcome {
    val request: GenRequest

    data class Success(
        override val request: GenRequest,
        val output: ParsedOutput,
        val report: ValidationReport,
        val attempts: Int,
        /** 由「视为合格文章」手动接受（本地校验原本未通过）。 */
        val acceptedManually: Boolean = false,
    ) : GenerationOutcome

    data class Failed(
        override val request: GenRequest,
        val output: ParsedOutput?,
        val report: ValidationReport?,
        val issues: List<String>,
        val attempts: Int,
    ) : GenerationOutcome

    data class Error(
        override val request: GenRequest,
        val error: AiError,
    ) : GenerationOutcome
}
