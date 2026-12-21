package com.kidsreader.app.data

import android.content.ContentValues
import com.kidsreader.app.core.model.AddResult
import com.kidsreader.app.core.model.Entry
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.model.Library
import com.kidsreader.app.core.text.TextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * 字库与条目的唯一数据入口。所有写操作后自动刷新 [libraries]。
 */
class LibraryRepository(
    private val db: AppDatabase,
    private val prefs: PrefsStore,
) {
    private val _libraries = MutableStateFlow<List<Library>>(emptyList())
    val libraries: StateFlow<List<Library>> = _libraries.asStateFlow()

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    suspend fun refresh() {
        val activeId = prefs.activeLibraryId.first()
        _libraries.value = io {
            val list = ArrayList<Library>()
            db.readableDatabase.rawQuery(
                """
                SELECT l.id, l.name, l.language,
                       (SELECT COUNT(*) FROM entry e WHERE e.library_id = l.id) AS cnt
                FROM library l
                ORDER BY l.created_at DESC
                """.trimIndent(),
                null,
            ).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0)
                    list.add(
                        Library(
                            id = id,
                            name = c.getString(1),
                            language = Language.fromCode(c.getString(2)),
                            entryCount = c.getInt(3),
                            isActive = id == activeId,
                        ),
                    )
                }
            }
            list
        }
    }

    suspend fun createLibrary(name: String, language: Language): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        io {
            val values = ContentValues().apply {
                put("id", id)
                put("name", name)
                put("language", language.code)
                put("created_at", now)
                put("updated_at", now)
            }
            db.writableDatabase.insertOrThrow("library", null, values)
        }
        // 第一个字库自动设为当前字库
        if (prefs.activeLibraryId.first() == null) {
            prefs.setActiveLibraryId(id)
        }
        refresh()
        return id
    }

    suspend fun renameLibrary(id: String, name: String) {
        io {
            val values = ContentValues().apply {
                put("name", name)
                put("updated_at", System.currentTimeMillis())
            }
            db.writableDatabase.update("library", values, "id = ?", arrayOf(id))
        }
        refresh()
    }

    suspend fun deleteLibrary(id: String) {
        val wasActive = prefs.activeLibraryId.first() == id
        val nextActive = io {
            db.writableDatabase.beginTransaction()
            try {
                db.writableDatabase.delete("entry", "library_id = ?", arrayOf(id))
                db.writableDatabase.delete("library", "id = ?", arrayOf(id))
                db.writableDatabase.setTransactionSuccessful()
            } finally {
                db.writableDatabase.endTransaction()
            }
            if (!wasActive) return@io null
            db.readableDatabase.rawQuery(
                "SELECT id FROM library ORDER BY created_at DESC LIMIT 1", null,
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }
        if (wasActive) prefs.setActiveLibraryId(nextActive)
        refresh()
    }

    suspend fun setActive(id: String) {
        prefs.setActiveLibraryId(id)
        refresh()
    }

    suspend fun library(id: String): Library? {
        if (_libraries.value.none { it.id == id }) refresh()
        return _libraries.value.firstOrNull { it.id == id }
    }

    suspend fun entries(libraryId: String): List<Entry> = io {
        val out = ArrayList<Entry>()
        db.readableDatabase.rawQuery(
            "SELECT norm, display FROM entry WHERE library_id = ? ORDER BY sort_index",
            arrayOf(libraryId),
        ).use { c ->
            while (c.moveToNext()) out.add(Entry(c.getString(0), c.getString(1)))
        }
        out
    }

    /**
     * 解析原始文本 -> 归一化去重 -> 与库内已有条目合并去重后写入。
     * 中文取汉字单字；英文取单词。重复条目计入 [AddResult.duplicated]。
     */
    suspend fun addEntries(libraryId: String, raw: String): AddResult {
        val lang = library(libraryId)?.language ?: return AddResult(0, 0)
        val pairs: List<Pair<String, String>> = when (lang) {
            Language.ZH -> TextNormalizer.scanZh(raw).map { it to it }
            Language.EN -> TextNormalizer.scanEn(raw)
        }
        if (pairs.isEmpty()) return AddResult(0, 0)
        val total = pairs.size
        return io {
            val writable = db.writableDatabase
            writable.beginTransaction()
            try {
                val existing = HashSet<String>()
                var nextIndex = 0
                writable.rawQuery(
                    "SELECT norm, sort_index FROM entry WHERE library_id = ?",
                    arrayOf(libraryId),
                ).use { c ->
                    while (c.moveToNext()) {
                        existing.add(c.getString(0))
                        nextIndex = maxOf(nextIndex, c.getInt(1) + 1)
                    }
                }
                var added = 0
                var duplicated = 0
                for ((norm, display) in pairs) {
                    if (norm in existing) {
                        duplicated++
                        continue
                    }
                    existing.add(norm)
                    val values = ContentValues().apply {
                        put("library_id", libraryId)
                        put("norm", norm)
                        put("display", display)
                        put("sort_index", nextIndex++)
                    }
                    writable.insertOrThrow("entry", null, values)
                    added++
                }
                if (added > 0) {
                    writable.execSQL(
                        "UPDATE library SET updated_at = ? WHERE id = ?",
                        arrayOf<Any>(System.currentTimeMillis(), libraryId),
                    )
                }
                writable.setTransactionSuccessful()
                AddResult(added, duplicated)
            } finally {
                writable.endTransaction()
            }
        }.also { if (it.added > 0) refresh() }
    }

    suspend fun removeEntry(libraryId: String, norm: String) {
        io {
            db.writableDatabase.delete("entry", "library_id = ? AND norm = ?", arrayOf(libraryId, norm))
        }
        refresh()
    }
}
