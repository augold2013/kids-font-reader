package com.kidsreader.app.domain

import com.kidsreader.app.core.model.Language
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * 解析模型返回的 JSON 契约：
 * {"title":"可选标题","body":"正文（段落用换行分隔）","readings":{"字或word":"拼音/音标"}}
 *
 * 容错：允许外层有 ```json 代码块、允许用 "paragraphs":[...] 代替 "body"、
 * 允许段落是字符串或 {"text":"..."} 对象、允许 readings 缺失。
 */
object OutputParser {

    sealed interface Result {
        data class Ok(val output: ParsedOutput) : Result
        data class Error(val message: String) : Result
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(raw: String, language: Language): Result {
        val cleaned = stripFences(raw).trim()
        if (cleaned.isEmpty()) return Result.Error("模型输出为空")
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return Result.Error("没有找到 JSON 对象")
        val obj: JsonObject = try {
            json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject
        } catch (e: Exception) {
            return Result.Error("JSON 格式错误：${e.message?.take(80)}")
        }

        val title = (obj["title"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim().orEmpty()
        val paragraphs = extractParagraphs(obj)
        if (paragraphs.isEmpty()) return Result.Error("缺少正文：body 为空或缺失")
        val readings = extractReadings(obj["readings"], language)
        return Result.Ok(ParsedOutput(title = title, paragraphs = paragraphs, readings = readings))
    }

    private fun stripFences(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            s = s.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trimStart('\n', '\r', ' ')
            val close = s.lastIndexOf("```")
            if (close >= 0) s = s.substring(0, close)
        }
        return s
    }

    private fun extractParagraphs(obj: JsonObject): List<String> {
        val out = ArrayList<String>()
        val body = obj["body"]
        if (body is JsonPrimitive && body.isString) {
            out.addAll(splitParagraphs(body.content))
        }
        if (out.isEmpty()) {
            val paragraphs = obj["paragraphs"] as? JsonArray
            if (paragraphs != null) {
                for (el in paragraphs) {
                    when (el) {
                        is JsonPrimitive -> if (el.isString) out.add(el.content.trim())
                        is JsonObject -> {
                            val t = (el["text"] as? JsonPrimitive)?.contentOrNull
                            if (!t.isNullOrBlank()) out.add(t.trim())
                        }
                        else -> Unit
                    }
                }
            }
        }
        return out.filter { it.isNotBlank() }
    }

    private fun splitParagraphs(text: String): List<String> =
        text.replace("\r\n", "\n").split('\n').map { it.trim() }.filter { it.isNotBlank() }

    private fun extractReadings(el: JsonElement?, language: Language): Map<String, String> {
        val obj = el as? JsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for ((k, v) in obj) {
            val reading = (v as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val key = k.trim()
            if (key.isEmpty() || reading.isEmpty()) continue
            val normalizedKey = if (language == Language.EN) key.lowercase() else key
            out.putIfAbsent(normalizedKey, reading)
        }
        return out
    }
}
