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
) {
    val displayTitle: String get() = title.trim().ifEmpty { "（无标题）" }
}
