package com.kidsreader.app.core.model

enum class Language(val code: String, val label: String) {
    ZH("zh", "中文"),
    EN("en", "英文");

    val unit: String get() = if (this == ZH) "个字" else "个词"

    companion object {
        fun fromCode(code: String): Language = entries.firstOrNull { it.code == code } ?: ZH
    }
}

data class Library(
    val id: String,
    val name: String,
    val language: Language,
    val entryCount: Int,
    val isActive: Boolean,
)

data class Entry(
    val norm: String,
    val display: String,
)

data class AddResult(
    val added: Int,
    val duplicated: Int,
)
