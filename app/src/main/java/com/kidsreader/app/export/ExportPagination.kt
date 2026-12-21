package com.kidsreader.app.export

import com.kidsreader.app.core.layout.AnnotatedLayout
import com.kidsreader.app.core.layout.LayoutLine

/** 当前页上的一行：top 是相对页面内容区顶部的纵坐标。 */
data class PlacedLine(
    val line: LayoutLine,
    val top: Float,
    val isTitle: Boolean,
)

/**
 * PDF / 打印分页器（纯 Kotlin，可 JVM 单测）：
 * - 以整篇排版结果的行高为基础，行不会被拆开；
 * - 同一页内保留原来的行距与段距；
 * - 跨页时把新页第一行对齐到内容区顶部（丢弃页尾段距）。
 */
object ExportPaginator {

    fun paginate(layout: AnnotatedLayout, contentHeight: Float): List<List<PlacedLine>> {
        val ordered = ArrayList<Pair<LayoutLine, Boolean>>(
            layout.titleLines.size + layout.paragraphs.sumOf { it.lines.size },
        )
        layout.titleLines.forEach { ordered.add(it to true) }
        layout.paragraphs.forEach { p -> p.lines.forEach { ordered.add(it to false) } }
        return paginateLines(ordered, contentHeight)
    }

    fun paginateLines(lines: List<Pair<LayoutLine, Boolean>>, contentHeight: Float): List<List<PlacedLine>> {
        if (lines.isEmpty()) return emptyList()
        val limit = contentHeight.coerceAtLeast(1f)
        val pages = ArrayList<MutableList<PlacedLine>>()
        var current = ArrayList<PlacedLine>()
        var firstOriginalTop = 0f

        for ((line, isTitle) in lines) {
            if (current.isEmpty()) {
                firstOriginalTop = line.top
                current.add(PlacedLine(line = line, top = 0f, isTitle = isTitle))
                continue
            }
            val proposedTop = line.top - firstOriginalTop
            if (proposedTop + line.height <= limit + EPS) {
                current.add(PlacedLine(line = line, top = proposedTop, isTitle = isTitle))
            } else {
                pages.add(current)
                current = ArrayList()
                firstOriginalTop = line.top
                current.add(PlacedLine(line = line, top = 0f, isTitle = isTitle))
            }
        }
        if (current.isNotEmpty()) pages.add(current)
        return pages
    }

    private const val EPS = 0.01f
}
