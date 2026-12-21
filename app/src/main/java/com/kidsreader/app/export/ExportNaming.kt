package com.kidsreader.app.export

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 导出文件名生成（纯 Kotlin，可单测）。 */
object ExportNaming {

    fun sanitizeTitle(title: String): String {
        val kept = buildString {
            for (ch in title.trim()) {
                append(if (ch.isLetterOrDigit() || ch == '_' || ch == '-') ch else '_')
            }
        }
        val collapsed = kept.replace(Regex("_+"), "_").trim('_').take(24)
        return collapsed.ifEmpty { "阅读材料" }
    }

    fun timestamp(now: Long): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))

    fun fileName(title: String, now: Long, extension: String): String {
        val ext = extension.trimStart('.')
        return "小字库_${sanitizeTitle(title)}_${timestamp(now)}.$ext"
    }
}
