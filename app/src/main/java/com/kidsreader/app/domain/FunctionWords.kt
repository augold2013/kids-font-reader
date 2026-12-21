package com.kidsreader.app.domain

/**
 * 英文功能词白名单（已确认口径）：完全模式下允许直接使用，且不计入字库外比例。
 * 只收高频纯功能词，不收名词/动词/形容词等实义词。
 */
object FunctionWords {
    val EN: Set<String> = setOf(
        "the", "a", "an", "is", "are", "am", "was", "were", "be", "been", "being",
        "do", "does", "did", "has", "have", "had", "of", "to", "in", "on", "at",
        "for", "and", "or", "but", "with", "as", "it", "its", "he", "she", "they",
        "we", "you", "my", "his", "her", "their", "our", "your", "this", "that",
        "these", "those", "there", "here", "them", "him", "me", "us", "from", "by",
        "not", "no", "so", "up", "out", "too", "can", "will", "would", "should",
        "than", "then", "if", "when", "who", "what", "which", "where", "how",
    )

    fun isFunctionWord(word: String): Boolean = word.lowercase() in EN

    /** Prompt 中展示给模型的白名单文本。 */
    val EN_PROMPT_LIST: String = EN.sorted().joinToString(", ")
}
