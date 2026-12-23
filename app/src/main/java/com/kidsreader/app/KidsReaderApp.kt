package com.kidsreader.app

import android.app.Application
import android.content.Context
import com.kidsreader.app.ai.OpenAiClient
import com.kidsreader.app.core.layout.AnnotatedDocumentBuilder
import com.kidsreader.app.core.text.IpaProvider
import com.kidsreader.app.core.text.PinyinProvider
import com.kidsreader.app.data.AppDatabase
import com.kidsreader.app.data.ArticleRepository
import com.kidsreader.app.data.HistoryRepository
import com.kidsreader.app.data.LibraryRepository
import com.kidsreader.app.data.PrefsStore
import com.kidsreader.app.data.SecureKeyStore
import com.kidsreader.app.domain.GenerationEngine

class AppContainer(context: Context) {
    private val db = AppDatabase.get(context)
    val prefs = PrefsStore(context)
    val secureKeyStore = SecureKeyStore(context)
    val aiClient = OpenAiClient()
    val generationEngine = GenerationEngine(aiClient)
    val repository = LibraryRepository(db, prefs)
    val historyRepository = HistoryRepository(db)
    val articleRepository = ArticleRepository(db)
    val pinyinProvider = PinyinProvider()
    val ipaProvider = IpaProvider()
    val annotatedDocumentBuilder = AnnotatedDocumentBuilder(pinyinProvider, ipaProvider)
}

class KidsReaderApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
