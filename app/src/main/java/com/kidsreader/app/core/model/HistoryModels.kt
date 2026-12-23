package com.kidsreader.app.core.model

import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.ParsedOutput

/**
 * 一条成功生成的历史记录（含当时的生成参数与输出快照）。
 * 打开回看时用 [request] + [output] 本地重算校验报告，因此即使原字库后来被修改也能还原标注。
 */
data class HistoryEntry(
    val id: Long,
    val createdAt: Long,
    val language: Language,
    val libraryName: String,
    val title: String,
    val ratio: Double,
    val targetRatio: Double,
    val ratioMet: Boolean,
    val attempts: Int,
    val request: GenRequest,
    val output: ParsedOutput,
    /** 通过「视为合格文章」手动接受（本地校验原本未通过）。 */
    val acceptedManually: Boolean = false,
) {
    val displayTitle: String get() = title.trim().ifEmpty { "（无标题）" }
}

/** 文章库（用户创建的收藏夹，用于归集历史记录中保存下来的文章）。 */
data class ArticleCollection(
    val id: String,
    val name: String,
    val articleCount: Int,
    val createdAt: Long,
)

/** 文章库里保存的一篇文章快照（含当时的生成参数，可在结果页按原样式回看）。 */
data class SavedArticle(
    val id: Long,
    val collectionId: String,
    val createdAt: Long,
    val title: String,
    val attempts: Int,
    val acceptedManually: Boolean,
    val request: GenRequest,
    val output: ParsedOutput,
) {
    val displayTitle: String get() = title.trim().ifEmpty { "（无标题）" }
}
