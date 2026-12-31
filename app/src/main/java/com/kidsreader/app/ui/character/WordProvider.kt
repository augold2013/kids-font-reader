package com.kidsreader.app.ui.character

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * 组词数据源（运行期只「读 JSON + 合并」，不分词、不联网）。
 *
 * - 本地词库：APK `assets/words/ci_ku.json`，结构 `{"字":["词1","词2",...]}`，数组已按词频降序；
 *   首次访问在 IO 线程解析并缓存，之后直接命中内存。
 * - AI 回传：可选 JSON 中 `words` 字段里的组词列表，优先于本地词库展示。
 */
object WordProvider {
    private const val ASSET_PATH = "words/ci_ku.json"
    const val DEFAULT_TOP_N = 6

    @Volatile
    private var cache: Map<String, List<String>>? = null

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * 读取并解析 `assets/words/ci_ku.json`，全进程只解析一次并缓存。
     * 文件缺失或损坏时返回空表（卡片仍可显示拼音与田字格，组词显示「暂无组词」），不崩溃。
     */
    suspend fun loadLocal(context: Context): Map<String, List<String>> {
        cache?.let { return it }
        return withContext(Dispatchers.IO) {
            synchronized(this@WordProvider) {
                cache?.let { return@synchronized it }
                val parsed = try {
                    val raw = context.assets.open(ASSET_PATH).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    parseLocalJson(raw)
                } catch (e: Exception) {
                    emptyMap()
                }
                cache = parsed
                parsed
            }
        }
    }

    /** 解析本地词库 JSON（纯函数，供单测）。解析失败返回空表。 */
    fun parseLocalJson(raw: String): Map<String, List<String>> {
        val root = try {
            json.parseToJsonElement(raw) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        for ((key, value) in root) {
            val char = key.trim()
            val arr = value as? JsonArray ?: continue
            if (char.isEmpty()) continue
            val words = arr.mapNotNull { el ->
                (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
            }.filter { it.isNotEmpty() }.distinct()
            if (words.isNotEmpty()) out[char] = words
        }
        return out
    }

    /**
     * 取某字的组词：AI 回传 [aiWords] 优先，本地词库兜底；[LinkedHashSet] 去重并保持顺序，取前 [topN] 个。
     */
    fun wordsFor(
        char: String,
        aiWords: List<String>?,
        topN: Int = DEFAULT_TOP_N,
    ): List<String> = wordsFor(char, aiWords, cache.orEmpty(), topN)

    /** 可注入本地词库表的重载（纯函数，供单测）。 */
    fun wordsFor(
        char: String,
        aiWords: List<String>?,
        local: Map<String, List<String>>,
        topN: Int = DEFAULT_TOP_N,
    ): List<String> {
        if (topN <= 0) return emptyList()
        val merged = LinkedHashSet<String>()
        aiWords?.forEach { w ->
            val t = w.trim()
            if (t.isNotEmpty()) merged += t
        }
        local[char]?.forEach { w ->
            val t = w.trim()
            if (t.isNotEmpty()) merged += t
        }
        return merged.take(topN)
    }

    /**
     * 从 AI 标注 JSON 的 `words` 字段取某字的组词列表；缺失或解析失败返回 null。
     *
     * 兼容以下结构：
     * - `{"words":{"蚂":["蚂蚁","蚂蚱"]}}`
     * - `{"words":{"蚂":{"words":["蚂蚁"]}}}`
     * - `{"words":[{"char":"蚂","words":["蚂蚁"]}]}`
     * - `{"蚂":["蚂蚁"]}` / `{"蚂":{"words":["蚂蚁"]}}`
     */
    fun parseAiWords(annotationJson: String?, char: String): List<String>? {
        if (annotationJson.isNullOrBlank() || char.isEmpty()) return null
        val root = try {
            json.parseToJsonElement(annotationJson)
        } catch (e: Exception) {
            return null
        }
        val wordsNode = (root as? JsonObject)?.get("words")
        val fromWords: List<String>? = when (wordsNode) {
            is JsonObject -> listFromNode(wordsNode[char])
            is JsonArray -> wordsFromArrayForChar(wordsNode, char)
            else -> null
        }
        if (fromWords != null) return fromWords
        val obj = root as? JsonObject ?: return null
        return listFromNode(obj[char])
    }

    private fun wordsFromArrayForChar(arr: JsonArray, char: String): List<String>? {
        for (el in arr) {
            val o = el as? JsonObject ?: continue
            val key = (o["char"] ?: o["字"] ?: o["text"])?.let { node ->
                (node as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            }?.trim()
            if (key == char) {
                listFromNode(o["words"])?.let { return it }
            }
        }
        return null
    }

    private fun listFromNode(node: Any?): List<String>? = when (node) {
        is JsonArray -> node.mapNotNull { el ->
            (el as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
        }.filter { it.isNotEmpty() }.ifEmpty { null }
        is JsonObject -> listFromNode(node["words"])
        is JsonPrimitive -> node.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?.split(' ', '，', ',', '、')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.ifEmpty { null }
        else -> null
    }
}
