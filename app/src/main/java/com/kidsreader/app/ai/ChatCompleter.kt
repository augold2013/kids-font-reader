package com.kidsreader.app.ai

/** 对话补全能力抽象（便于 GenerationEngine 在单测里用假实现替换）。 */
interface ChatCompleter {
    suspend fun chat(
        config: AiConfig,
        apiKey: String,
        messages: List<ChatMessage>,
        maxTokens: Int = 1024,
        jsonMode: Boolean = false,
        callTimeoutSeconds: Long = 90,
    ): String
}
