package com.kidsreader.app.data

import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.GenType
import com.kidsreader.app.domain.LengthUnit
import com.kidsreader.app.domain.ParsedOutput
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** 历史记录中「生成参数」与「模型输出」的 JSON 编解码（纯 Kotlin，可 JVM 单测）。 */
object HistoryCodec {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun encodeRequest(req: GenRequest): String = buildJsonObject {
        put("language", req.language.code)
        put("libraryId", req.libraryId)
        put("libraryName", req.libraryName)
        put("entries", buildJsonArray { req.entries.forEach { add(JsonPrimitive(it)) } })
        put("allowOutOfLibrary", req.allowOutOfLibrary)
        put("targetRatio", req.targetRatio)
        put("genType", req.genType.name)
        put("lengthUnit", req.lengthUnit.name)
        put("targetValue", req.targetValue)
        put("topic", req.topic)
        put("ipaAccent", req.ipaAccent.name)
    }.toString()

    fun decodeRequest(raw: String): GenRequest {
        val o = json.parseToJsonElement(raw).jsonObject
        return GenRequest(
            language = Language.fromCode(o.str("language") ?: "zh"),
            libraryId = o.str("libraryId") ?: "",
            libraryName = o.str("libraryName") ?: "",
            entries = (o["entries"] as? JsonArray)?.mapNotNull { el ->
                (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            } ?: emptyList(),
            allowOutOfLibrary = o.bool("allowOutOfLibrary") ?: false,
            targetRatio = o.dbl("targetRatio") ?: 0.0,
            genType = enumOr(o.str("genType"), GenType.ARTICLE),
            lengthUnit = enumOr(o.str("lengthUnit"), LengthUnit.CHARS),
            targetValue = o.int("targetValue") ?: 1,
            topic = o.str("topic") ?: "",
            ipaAccent = enumOr(o.str("ipaAccent"), IpaAccent.AMERICAN),
        )
    }

    fun encodeOutput(output: ParsedOutput): String = buildJsonObject {
        put("title", output.title)
        put("paragraphs", buildJsonArray { output.paragraphs.forEach { add(JsonPrimitive(it)) } })
        put("readings", buildJsonObject { output.readings.forEach { (k, v) -> put(k, v) } })
    }.toString()

    fun decodeOutput(raw: String): ParsedOutput {
        val o = json.parseToJsonElement(raw).jsonObject
        val paragraphs = (o["paragraphs"] as? JsonArray)?.mapNotNull { el ->
            (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        } ?: emptyList()
        val readings = LinkedHashMap<String, String>()
        (o["readings"] as? JsonObject)?.forEach { (k, v) ->
            val value = (v as? JsonPrimitive)?.contentOrNull
            if (value != null) readings[k] = value
        }
        return ParsedOutput(
            title = o.str("title") ?: "",
            paragraphs = paragraphs,
            readings = readings,
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.dbl(key: String): Double? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
