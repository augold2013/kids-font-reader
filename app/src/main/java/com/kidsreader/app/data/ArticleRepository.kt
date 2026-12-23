package com.kidsreader.app.data

import android.content.ContentValues
import com.kidsreader.app.core.model.ArticleCollection
import com.kidsreader.app.core.model.HistoryEntry
import com.kidsreader.app.core.model.SavedArticle
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.ParsedOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 文章库（收藏夹）与其中保存的文章的唯一数据入口。
 * 文章以 request/output 快照保存，原字库或历史记录后来被删除也不影响回看。
 */
class ArticleRepository(private val db: AppDatabase) {

    private val _collections = MutableStateFlow<List<ArticleCollection>>(emptyList())
    val collections: StateFlow<List<ArticleCollection>> = _collections.asStateFlow()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    suspend fun refresh() {
        _collections.value = io {
            val list = ArrayList<ArticleCollection>()
            db.readableDatabase.rawQuery(
                """
                SELECT l.id, l.name, l.created_at,
                       (SELECT COUNT(*) FROM article a WHERE a.library_id = l.id) AS cnt
                FROM article_library l
                ORDER BY l.created_at DESC
                """.trimIndent(),
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        ArticleCollection(
                            id = c.getString(0),
                            name = c.getString(1),
                            articleCount = c.getInt(3),
                            createdAt = c.getLong(2),
                        ),
                    )
                }
            }
            list
        }
    }

    suspend fun createCollection(name: String): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        io {
            val values = ContentValues().apply {
                put("id", id)
                put("name", name)
                put("created_at", now)
                put("updated_at", now)
            }
            db.writableDatabase.insertOrThrow("article_library", null, values)
        }
        refresh()
        return id
    }

    suspend fun renameCollection(id: String, name: String) {
        io {
            val values = ContentValues().apply {
                put("name", name)
                put("updated_at", System.currentTimeMillis())
            }
            db.writableDatabase.update("article_library", values, "id = ?", arrayOf(id))
        }
        refresh()
    }

    suspend fun deleteCollection(id: String) {
        io {
            val w = db.writableDatabase
            w.beginTransaction()
            try {
                w.delete("article", "library_id = ?", arrayOf(id))
                w.delete("article_library", "id = ?", arrayOf(id))
                w.setTransactionSuccessful()
            } finally {
                w.endTransaction()
            }
        }
        refresh()
    }

    suspend fun saveArticle(collectionId: String, entry: HistoryEntry): Long =
        saveArticle(
            collectionId = collectionId,
            request = entry.request,
            output = entry.output,
            attempts = entry.attempts,
            acceptedManually = entry.acceptedManually,
        )

    suspend fun saveArticle(
        collectionId: String,
        request: GenRequest,
        output: ParsedOutput,
        attempts: Int,
        acceptedManually: Boolean,
    ): Long {
        val now = System.currentTimeMillis()
        val id = io {
            val values = ContentValues().apply {
                put("library_id", collectionId)
                put("created_at", now)
                put("title", output.title)
                put("attempts", attempts)
                put("accepted", if (acceptedManually) 1 else 0)
                put("request_json", HistoryCodec.encodeRequest(request))
                put("output_json", HistoryCodec.encodeOutput(output))
            }
            db.writableDatabase.insertOrThrow("article", null, values)
        }
        refresh()
        return id
    }

    suspend fun articles(collectionId: String): List<SavedArticle> = io {
        val list = ArrayList<SavedArticle>()
        db.readableDatabase.rawQuery(
            """
            SELECT id, library_id, created_at, title, attempts, accepted, request_json, output_json
            FROM article
            WHERE library_id = ?
            ORDER BY created_at DESC, id DESC
            """.trimIndent(),
            arrayOf(collectionId),
        ).use { c ->
            while (c.moveToNext()) {
                try {
                    list.add(
                        SavedArticle(
                            id = c.getLong(0),
                            collectionId = c.getString(1),
                            createdAt = c.getLong(2),
                            title = c.getString(3),
                            attempts = c.getInt(4),
                            acceptedManually = c.getInt(5) != 0,
                            request = HistoryCodec.decodeRequest(c.getString(6)),
                            output = HistoryCodec.decodeOutput(c.getString(7)),
                        ),
                    )
                } catch (e: Exception) {
                    // 跳过损坏记录
                }
            }
        }
        list
    }

    suspend fun deleteArticle(id: Long) {
        io { db.writableDatabase.delete("article", "id = ?", arrayOf(id.toString())) }
        refresh()
    }
}
