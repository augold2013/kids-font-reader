package com.kidsreader.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 本地库：library（字库）+ entry（条目）+ history（成功生成历史）+ article_library（文章库）+ article（文章库内文章）。
 *
 * 说明：V1 采用手写 SQLiteOpenHelper 而非 Room + KSP，避免 AGP 9 内置 Kotlin 与 KSP 的版本耦合风险；
 * 对外只暴露 Repository，后续如需换 Room 不影响 UI 层。
 */
class AppDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE library(
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                language TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE entry(
                library_id TEXT NOT NULL,
                norm TEXT NOT NULL,
                display TEXT NOT NULL,
                sort_index INTEGER NOT NULL,
                PRIMARY KEY(library_id, norm)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX idx_entry_lib ON entry(library_id, sort_index)")
        createHistoryTable(db)
        createArticleTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createHistoryTable(db)
        } else if (oldVersion < 3) {
            try {
                db.execSQL("ALTER TABLE history ADD COLUMN accepted INTEGER NOT NULL DEFAULT 0")
            } catch (e: Exception) {
                // 列已存在时忽略
            }
        }
        if (oldVersion < 3) {
            createArticleTables(db)
        }
    }

    private fun createHistoryTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS history(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at INTEGER NOT NULL,
                language TEXT NOT NULL,
                library_name TEXT NOT NULL,
                title TEXT NOT NULL,
                ratio REAL NOT NULL,
                target_ratio REAL NOT NULL,
                ratio_met INTEGER NOT NULL,
                attempts INTEGER NOT NULL,
                request_json TEXT NOT NULL,
                output_json TEXT NOT NULL,
                accepted INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_created ON history(created_at)")
    }

    private fun createArticleTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS article_library(
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS article(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                library_id TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                title TEXT NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 1,
                accepted INTEGER NOT NULL DEFAULT 0,
                request_json TEXT NOT NULL,
                output_json TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_article_lib ON article(library_id, created_at)")
    }

    companion object {
        private const val DB_NAME = "kids_reader.db"
        private const val DB_VERSION = 3

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: AppDatabase(context).also { instance = it }
            }
    }
}
