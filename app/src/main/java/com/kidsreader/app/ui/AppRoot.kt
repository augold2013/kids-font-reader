package com.kidsreader.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.kidsreader.app.KidsReaderApp
import com.kidsreader.app.core.model.SavedArticle
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.GenerationOutcome
import com.kidsreader.app.domain.GeneratorValidator
import com.kidsreader.app.ui.article.ArticleLibraryListScreen
import com.kidsreader.app.ui.article.ArticleListScreen
import com.kidsreader.app.ui.generate.GenResultScreen
import com.kidsreader.app.ui.generate.GenerateSetupScreen
import com.kidsreader.app.ui.history.HistoryScreen
import com.kidsreader.app.ui.library.LibraryEditScreen
import com.kidsreader.app.ui.library.LibraryListScreen
import com.kidsreader.app.ui.settings.AiSettingsScreen
import com.kidsreader.app.ui.theme.Motion
import kotlinx.coroutines.launch

sealed interface Screen {
    data object LibraryList : Screen
    data class LibraryEdit(val libraryId: String) : Screen
    data object Generate : Screen
    data class GenResult(
        val request: GenRequest,
        val outcome: GenerationOutcome,
        val saveHistory: Boolean = true,
        val readingNote: String? = null,
    ) : Screen
    data object History : Screen
    data object ArticleLibraries : Screen
    data class ArticleList(val collectionId: String, val collectionName: String) : Screen
    data object Settings : Screen
}

@Composable
fun KidsReaderRoot() {
    val context = LocalContext.current
    val container = remember {
        (context.applicationContext as KidsReaderApp).container
    }
    val repository = container.repository
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { repository.refresh() }

    var backStack by remember { mutableStateOf<List<Screen>>(listOf(Screen.LibraryList)) }
    // 1 = 前进（新页从右侧滑入），-1 = 返回（新页从左侧滑入）
    var navDirection by remember { mutableIntStateOf(1) }

    fun push(screen: Screen) {
        navDirection = 1
        backStack = backStack + screen
    }

    fun pop() {
        if (backStack.size > 1) {
            navDirection = -1
            backStack = backStack.dropLast(1)
        }
    }

    BackHandler(enabled = backStack.size > 1) { pop() }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = backStack.last(),
            transitionSpec = {
                val forward = navDirection >= 0
                val enter = slideInHorizontally(
                    animationSpec = tween(Motion.Medium, easing = Motion.EnterEase),
                ) { full -> if (forward) full / 5 else -full / 5 } +
                    fadeIn(animationSpec = tween(Motion.Medium, delayMillis = 40))
                val exit = slideOutHorizontally(
                    animationSpec = tween(Motion.Medium, easing = Motion.ExitEase),
                ) { full -> if (forward) -full / 4 else full / 4 } +
                    fadeOut(animationSpec = tween(Motion.Fast))
                (enter togetherWith exit).using(SizeTransform(clip = false))
            },
            label = "screenTransition",
            modifier = Modifier.fillMaxSize(),
        ) { current ->
            when (current) {
                Screen.LibraryList -> LibraryListScreen(
                    repo = repository,
                    onOpenLibrary = { id -> push(Screen.LibraryEdit(id)) },
                    onGenerate = { push(Screen.Generate) },
                    onHistory = { push(Screen.History) },
                    onArticles = { push(Screen.ArticleLibraries) },
                    onSettings = { push(Screen.Settings) },
                )

                is Screen.LibraryEdit -> LibraryEditScreen(
                    repository = repository,
                    libraryId = current.libraryId,
                    onBack = { pop() },
                    pinyinProvider = container.pinyinProvider,
                )

                Screen.Generate -> GenerateSetupScreen(
                    container = container,
                    onBack = { pop() },
                    onOpenSettings = { push(Screen.Settings) },
                    onOpenLibrary = { id -> push(Screen.LibraryEdit(id)) },
                    onGenerated = { request, outcome -> push(Screen.GenResult(request, outcome)) },
                )

                is Screen.GenResult -> GenResultScreen(
                    container = container,
                    initialRequest = current.request,
                    initialOutcome = current.outcome,
                    saveHistory = current.saveHistory,
                    readingNote = current.readingNote,
                    onBack = { pop() },
                )

                Screen.History -> HistoryScreen(
                    repo = container.historyRepository,
                    articleRepo = container.articleRepository,
                    onBack = { pop() },
                    onOpen = { entry ->
                        val report = GeneratorValidator.validate(entry.request, entry.output)
                        push(
                            Screen.GenResult(
                                request = entry.request,
                                outcome = GenerationOutcome.Success(
                                    request = entry.request,
                                    output = entry.output,
                                    report = report,
                                    attempts = entry.attempts,
                                    acceptedManually = entry.acceptedManually,
                                ),
                                saveHistory = false,
                                readingNote = "历史记录回看",
                            ),
                        )
                    },
                )

                Screen.ArticleLibraries -> ArticleLibraryListScreen(
                    repo = container.articleRepository,
                    onBack = { pop() },
                    onOpenCollection = { id ->
                        val name = container.articleRepository.collections.value
                            .firstOrNull { it.id == id }?.name ?: "文章库"
                        push(Screen.ArticleList(id, name))
                    },
                )

                is Screen.ArticleList -> ArticleListScreen(
                    repo = container.articleRepository,
                    collectionId = current.collectionId,
                    collectionName = current.collectionName,
                    onBack = { pop() },
                    onOpen = { article: SavedArticle ->
                        scope.launch {
                            // 打开文章时按字库当前最新条目重新匹配（生成后新加入字库的字也会按字库内样式显示）
                            val refreshed = runCatching {
                                repository.refresh()
                                val knownIds = repository.libraries.value.map { it.id }.toSet()
                                val latestByLibrary = HashMap<String, List<String>>()
                                val ids = article.request.effectiveSources()
                                    .map { it.libraryId }
                                    .distinct()
                                for (id in ids) {
                                    if (id.isNotBlank() && id in knownIds) {
                                        latestByLibrary[id] = repository.entries(id).map { it.display }
                                    }
                                }
                                article.request.refreshedWithLibraryEntries(latestByLibrary)
                            }.getOrDefault(article.request)
                            val report = GeneratorValidator.validate(refreshed, article.output)
                            push(
                                Screen.GenResult(
                                    request = refreshed,
                                    outcome = GenerationOutcome.Success(
                                        request = refreshed,
                                        output = article.output,
                                        report = report,
                                        attempts = article.attempts,
                                        acceptedManually = article.acceptedManually,
                                    ),
                                    saveHistory = false,
                                    readingNote = "文章库回看",
                                ),
                            )
                        }
                    },
                )

                Screen.Settings -> AiSettingsScreen(
                    container = container,
                    onBack = { pop() },
                )
            }
        }
    }
}
