package com.kidsreader.app.data

import android.content.ContentValues
import com.kidsreader.app.core.model.HistoryEntry
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.domain.GenerationOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** 成功生成历史的数据入口：只保存通过本地校验的 Success 结果。 */
class HistoryRepository(private val db: AppDatabase) {

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    suspend fun refresh() {
        _history.value = io {
            val list = ArrayList<HistoryEntry>()
            db.readableDatabase.rawQuery(
                """
                SELECT id, created_at, language, library_name, title, ratio, target_ratio,
                       ratio_met, attempts, request_json, output_json, accepted
                FROM history
                ORDER BY created_at DESC, id DESC
                """.trimIndent(),
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    try {
                        val request = HistoryCodec.decodeRequest(c.getString(9))
                        val output = HistoryCodec.decodeOutput(c.getString(10))
                        list.add(
                            HistoryEntry(
                                id = c.getLong(0),
                                createdAt = c.getLong(1),
                                language = Language.fromCode(c.getString(2)),
                                libraryName = c.getString(3),
                                title = c.getString(4),
                                ratio = c.getDouble(5),
                                targetRatio = c.getDouble(6),
                                ratioMet = c.getInt(7) != 0,
                                attempts = c.getInt(8),
                                request = request,
                                output = output,
                                acceptedManually = c.getInt(11) != 0,
                            ),
                        )
                    } catch (e: Exception) {
                        // 单条损坏记录跳过，不影响整个列表
                    }
                }
            }
            list
        }
    }

    suspend fun add(outcome: GenerationOutcome.Success): Long {
        val now = System.currentTimeMillis()
        val stats = outcome.report.stats
        val id = io {
            val values = ContentValues().apply {
                put("created_at", now)
                put("language", outcome.request.language.code)
                put("library_name", outcome.request.libraryName)
                put("title", outcome.output.title)
                put("ratio", stats.ratio)
                put("target_ratio", stats.targetRatio)
                put("ratio_met", if (stats.ratioMet) 1 else 0)
                put("attempts", outcome.attempts)
                put("request_json", HistoryCodec.encodeRequest(outcome.request))
                put("output_json", HistoryCodec.encodeOutput(outcome.output))
                put("accepted", if (outcome.acceptedManually) 1 else 0)
            }
            db.writableDatabase.insertOrThrow("history", null, values)
        }
        refresh()
        return id
    }

    suspend fun delete(id: Long) {
        io { db.writableDatabase.delete("history", "id = ?", arrayOf(id.toString())) }
        refresh()
    }

    suspend fun clearAll() {
        io { db.writableDatabase.delete("history", null, null) }
        refresh()
    }
}
