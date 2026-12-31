package com.kidsreader.app.ui.generate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kidsreader.app.AppContainer
import com.kidsreader.app.core.layout.AnnotatedDocument
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.model.Library
import com.kidsreader.app.core.model.ReadingSettings
import com.kidsreader.app.core.text.PinyinProvider
import com.kidsreader.app.core.tts.TtsHighlight
import com.kidsreader.app.core.tts.TtsLanguage
import com.kidsreader.app.core.tts.TtsPlayer
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.GenStats
import com.kidsreader.app.domain.GenerationOutcome
import com.kidsreader.app.domain.GeneratorValidator
import com.kidsreader.app.domain.LengthUnit
import com.kidsreader.app.domain.OutItem
import com.kidsreader.app.domain.ParsedOutput
import com.kidsreader.app.export.ExportNaming
import com.kidsreader.app.export.ExportStore
import com.kidsreader.app.export.ImageExporter
import com.kidsreader.app.export.PdfExporter
import com.kidsreader.app.export.PrintHelper
import com.kidsreader.app.export.toExportColors
import com.kidsreader.app.ui.article.SaveToArticleLibraryDialog
import com.kidsreader.app.ui.character.RememberCharacterCardHost
import com.kidsreader.app.ui.components.AdaptiveContent
import com.kidsreader.app.ui.components.BackButton
import com.kidsreader.app.ui.components.ReaderButton
import com.kidsreader.app.ui.components.ReaderOutlinedButton
import com.kidsreader.app.ui.components.SelectChip
import com.kidsreader.app.ui.components.layoutFade
import com.kidsreader.app.ui.components.rememberLayoutFade
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.components.rememberWindowSize
import com.kidsreader.app.ui.reader.AnnotatedReadingView
import com.kidsreader.app.ui.reader.ReadingSettingsPanel
import com.kidsreader.app.ui.reader.TtsControlBar
import com.kidsreader.app.ui.theme.Motion
import com.kidsreader.app.ui.theme.ReadingPalette
import com.kidsreader.app.ui.theme.readingPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenResultScreen(
    container: AppContainer,
    initialRequest: GenRequest,
    initialOutcome: GenerationOutcome,
    onBack: () -> Unit,
    saveHistory: Boolean = true,
    readingNote: String? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf(initialOutcome) }
    var generating by remember { mutableStateOf(false) }
    var regenError by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var readingSettings by remember { mutableStateOf(ReadingSettings()) }
    var ttsRate by remember { mutableFloatStateOf(TtsPlayer.DEFAULT_RATE) }
    var ttsPitch by remember { mutableFloatStateOf(TtsPlayer.DEFAULT_PITCH) }
    val ttsPlayer = remember(context) { TtsPlayer(context) }
    val ttsState by ttsPlayer.state.collectAsState()
    val ttsHighlight by ttsPlayer.highlight.collectAsState()
    val ttsErrorMessage by ttsPlayer.errorMessage.collectAsState()
    val scrollState = rememberScrollState()
    var exportBusy by remember { mutableStateOf<String?>(null) }
    var exportNotice by remember { mutableStateOf<ExportNotice?>(null) }
    // 长按字库外条目 -> 弹出「添加到字库」；已加入的条目记录 token -> (字库 id, 字库名)
    var addTokenTarget by remember { mutableStateOf<String?>(null) }
    var addedByToken by remember { mutableStateOf<Map<String, Pair<String, String>>>(emptyMap()) }
    var showSaveArticleDialog by remember { mutableStateOf(false) }
    val libraries by container.repository.libraries.collectAsStateWithLifecycle()

    val window = rememberWindowSize()
    val wide = window.isWideLayout
    val layoutFade = rememberLayoutFade(wide)

    LaunchedEffect(Unit) {
        readingSettings = container.prefs.readingSettings.first()
        ttsRate = container.prefs.ttsRate.first()
        ttsPitch = container.prefs.ttsPitch.first()
        ttsPlayer.setRate(ttsRate)
        ttsPlayer.setPitch(ttsPitch)
        container.repository.refresh()
    }

    // 退出阅读页 / 切后台：立即停止朗读并释放系统 TTS 引擎；再次回来点播放会按需重新初始化
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, ttsPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    ttsPlayer.stop()
                    ttsPlayer.shutdown()
                }
                Lifecycle.Event.ON_DESTROY -> ttsPlayer.shutdown()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            ttsPlayer.shutdown()
        }
    }

    // 每次成功的生成结果自动写入历史（首次生成与重新生成都会各存一条；历史回看不重复保存）
    LaunchedEffect(outcome, saveHistory) {
        val current = outcome
        if (saveHistory && current is GenerationOutcome.Success) {
            container.historyRepository.add(current)
        }
    }

    val palette = remember(readingSettings.theme) { readingPalette(readingSettings.theme) }

    val successOutcome = outcome as? GenerationOutcome.Success

    // 重新生成 / 视为合格会切换 outcome，之前「长按加入字库」的临时标记作废
    LaunchedEffect(outcome) { addedByToken = emptyMap() }

    // 把长按加入字库的条目并入请求快照，使该条目不再按「字库外」标注，并沿用目标字库的颜色/标注样式
    val effectiveRequest: GenRequest? = remember(successOutcome?.request, addedByToken) {
        var r = successOutcome?.request
        addedByToken.forEach { (token, lib) -> r = r?.withAddedEntry(lib.first, lib.second, token) }
        r
    }
    val document = remember(successOutcome?.output, effectiveRequest) {
        val out = successOutcome?.output
        if (out != null && effectiveRequest != null) {
            container.annotatedDocumentBuilder.build(out, effectiveRequest)
        } else {
            null
        }
    }

    fun addTokenToLibrary(token: String, library: Library) {
        scope.launch {
            try {
                val r = container.repository.addEntries(library.id, token)
                addedByToken = addedByToken + (token to (library.id to library.name))
                val msg = if (r.added > 0) {
                    "已把「$token」添加到字库「${library.name}」"
                } else {
                    "字库「${library.name}」中已有「$token」"
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "添加失败：${e.message ?: "未知错误"}", Toast.LENGTH_SHORT).show()
            }
            addTokenTarget = null
        }
    }

    // 与正文排版使用同一份解析后的读音（词典优先），避免卡片与正文标注不一致
    val resolvedReadings = remember(document, successOutcome?.request?.language) {
        val map = HashMap<String, String>()
        val lang = successOutcome?.request?.language
        if (document != null && lang != null) {
            for (token in document.annotatedTokens()) {
                val annotation = token.annotation ?: continue
                val key = if (lang == Language.EN) token.text.lowercase() else token.text
                map.putIfAbsent(key, annotation)
            }
        }
        map
    }

    fun updateSettings(newSettings: ReadingSettings) {
        val clamped = newSettings.clamped()
        readingSettings = clamped
        scope.launch { container.prefs.saveReadingSettings(clamped) }
    }

    fun acceptDraftAsValid(failed: GenerationOutcome.Failed) {
        val draft = failed.output ?: return
        val report = failed.report ?: GeneratorValidator.validate(failed.request, draft)
        ttsPlayer.stop()
        outcome = GenerationOutcome.Success(
            request = failed.request,
            output = draft,
            report = report,
            attempts = failed.attempts,
            acceptedManually = true,
        )
    }

    fun regenerate() {
        if (generating) return
        ttsPlayer.stop()
        scope.launch {
            try {
                val cfg = container.prefs.aiConfig.first()
                val key = container.secureKeyStore.load()
                if (!cfg.isComplete || key.isNullOrBlank()) {
                    regenError = "AI 配置不完整，请先返回设置页检查 Base URL / API Key / 模型名。"
                    return@launch
                }
                generating = true
                regenError = null
                outcome = container.generationEngine.generate(initialRequest, cfg, key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                regenError = "重新生成失败：${e.message ?: "未知错误"}，请重试。"
            } finally {
                generating = false
            }
        }
    }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("kids_reading", text))
        Toast.makeText(context, "已复制全文", Toast.LENGTH_SHORT).show()
    }

    fun exportPdf() {
        val doc = document ?: return
        val out = successOutcome?.output ?: return
        if (exportBusy != null || generating) return
        scope.launch {
            exportBusy = "PDF"
            exportNotice = null
            try {
                val colors = palette.toExportColors()
                val result = withContext(Dispatchers.Default) {
                    PdfExporter.exportBytes(doc, readingSettings, colors)
                }
                val fileName = ExportNaming.fileName(out.title, System.currentTimeMillis(), "pdf")
                val saved = withContext(Dispatchers.IO) {
                    ExportStore.save(context, fileName, "application/pdf", result.bytes)
                }
                exportNotice = ExportNotice(
                    true,
                    "已导出 PDF（${result.pageCount} 页）：${saved.displayPath}",
                )
            } catch (e: Exception) {
                exportNotice = ExportNotice(false, "导出 PDF 失败：${e.message ?: "未知错误"}")
            } finally {
                exportBusy = null
            }
        }
    }

    fun exportImage() {
        val doc = document ?: return
        val out = successOutcome?.output ?: return
        if (exportBusy != null || generating) return
        scope.launch {
            exportBusy = "图片"
            exportNotice = null
            try {
                val colors = palette.toExportColors()
                val result = withContext(Dispatchers.Default) {
                    ImageExporter.renderPng(doc, readingSettings, colors)
                }
                val fileName = ExportNaming.fileName(out.title, System.currentTimeMillis(), "png")
                val saved = withContext(Dispatchers.IO) {
                    ExportStore.save(context, fileName, "image/png", result.bytes)
                }
                exportNotice = ExportNotice(
                    true,
                    "已导出图片（${result.width}×${result.height}）：${saved.displayPath}",
                )
            } catch (e: Exception) {
                exportNotice = ExportNotice(false, "导出图片失败：${e.message ?: "未知错误"}")
            } finally {
                exportBusy = null
            }
        }
    }

    fun printDocument() {
        val doc = document ?: return
        val out = successOutcome?.output ?: return
        if (exportBusy != null || generating) return
        exportNotice = null
        try {
            val jobName = ExportNaming.fileName(out.title, System.currentTimeMillis(), "pdf")
                .removeSuffix(".pdf")
            val ok = PrintHelper.print(context, jobName, doc, readingSettings)
            exportNotice = if (ok) {
                ExportNotice(true, "已打开系统打印面板（A4 版式，打印使用浅色白底配色）")
            } else {
                ExportNotice(false, "此设备没有可用的打印服务")
            }
        } catch (e: Exception) {
            exportNotice = ExportNotice(false, "调用打印失败：${e.message ?: "未知错误"}")
        }
    }

    val actions = ResultActions(
        generating = generating,
        exportBusy = exportBusy,
        exportNotice = exportNotice,
        palette = palette,
        onRegenerate = { regenerate() },
        onCopy = { successOutcome?.let { copyToClipboard(plainText(it.output)) } },
        onExportPdf = { exportPdf() },
        onExportImage = { exportImage() },
        onPrint = { printDocument() },
        onSaveToArticle = { showSaveArticleDialog = true },
    )

    val ttsBar: @Composable (Boolean) -> Unit = { compact ->
        val so = successOutcome
        val doc = document
        if (so != null && doc != null) {
            TtsControlBar(
                state = ttsState,
                rate = ttsRate,
                pitch = ttsPitch,
                errorMessage = ttsErrorMessage,
                enabled = doc.speechText.isNotBlank(),
                palette = palette,
                onPlay = {
                    val lang = if (so.request.language == Language.ZH) TtsLanguage.ZH else TtsLanguage.EN
                    ttsPlayer.play(doc.speechText, lang)
                },
                onPause = { ttsPlayer.pause() },
                onResume = { ttsPlayer.resume() },
                onStop = { ttsPlayer.stop() },
                onRateChange = { value ->
                    val v = value.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
                    ttsRate = v
                    ttsPlayer.setRate(v)
                    scope.launch { container.prefs.saveTtsRate(v) }
                },
                onPitchChange = { value ->
                    val v = value.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
                    ttsPitch = v
                    ttsPlayer.setPitch(v)
                    scope.launch { container.prefs.saveTtsPitch(v) }
                },
                onDismissError = { ttsPlayer.clearError() },
                compact = compact,
            )
        }
    }

    Scaffold(
        containerColor = palette.background,
        topBar = {
            TopAppBar(
                title = { Text("生成结果", fontWeight = FontWeight.SemiBold, color = palette.text) },
                navigationIcon = {
                    BackButton(onClick = onBack, tint = palette.text)
                },
                actions = {
                    val aaColor by animateColorAsState(
                        targetValue = if (showSettings) palette.annotation else palette.text,
                        animationSpec = tween(Motion.Fast),
                        label = "aaColor",
                    )
                    val aaInteraction = remember { MutableInteractionSource() }
                    val aaScale = rememberPressScale(aaInteraction, pressedScale = 0.9f)
                    TextButton(
                        onClick = { showSettings = !showSettings },
                        interactionSource = aaInteraction,
                        modifier = Modifier.graphicsLayer {
                            scaleX = aaScale
                            scaleY = aaScale
                        },
                    ) {
                        Text(
                            text = if (showSettings) "收起" else "Aa",
                            color = aaColor,
                            fontSize = if (showSettings) 14.sp else 19.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.background),
            )
        },
        bottomBar = {
            if (successOutcome != null && document != null) {
                ttsBar(window.isLandscape)
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (wide && successOutcome != null && document != null) {
                // 横屏双栏（平板 / 宽屏）：左侧阅读正文，右侧为统计与导出 / 阅读设置面板
                val sideWidth = (window.widthDp * 0.34f).coerceIn(320f, 420f).dp
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .layoutFade(layoutFade),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(scrollState)
                            .padding(start = 16.dp, end = 8.dp, top = 4.dp),
                    ) {
                        ReadingSection(
                            document = document,
                            settings = readingSettings,
                            palette = palette,
                            highlight = ttsHighlight,
                            scrollState = scrollState,
                            fromHistory = !saveHistory,
                            note = readingNote,
                            pinyinProvider = container.pinyinProvider,
                            onLongPressOutOfLibrary = { token -> addTokenTarget = token },
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                    Surface(
                        color = palette.card,
                        shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp),
                        modifier = Modifier
                            .width(sideWidth)
                            .fillMaxHeight()
                            .padding(start = 2.dp),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (showSettings) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    ReadingSettingsPanel(
                                        settings = readingSettings,
                                        palette = palette,
                                        onChange = { updateSettings(it) },
                                        onReset = { updateSettings(ReadingSettings()) },
                                        maxHeight = null,
                                        scrollable = false,
                                    )
                                    Spacer(Modifier.height(16.dp))
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp),
                                ) {
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = "统计与导出",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.text,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    SuccessInfoSection(
                                        outcome = successOutcome,
                                        request = effectiveRequest ?: successOutcome.request,
                                        resolvedReadings = resolvedReadings,
                                        actions = actions,
                                    )
                                    regenErrorBlock(regenError, palette)
                                    Spacer(Modifier.height(24.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .layoutFade(layoutFade),
                ) {
                    AnimatedVisibility(
                        visible = showSettings,
                        enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium, easing = Motion.EnterEase)),
                        exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium, easing = Motion.ExitEase)),
                    ) {
                        Column {
                            Surface(color = palette.card, modifier = Modifier.fillMaxWidth()) {
                                ReadingSettingsPanel(
                                    settings = readingSettings,
                                    palette = palette,
                                    onChange = { updateSettings(it) },
                                    onReset = { updateSettings(ReadingSettings()) },
                                )
                            }
                            HorizontalDivider(color = palette.cardBorder)
                        }
                    }

                    AdaptiveContent(
                        maxWidth = if (window.isLandscape) 720.dp else 860.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                                .padding(horizontal = 16.dp),
                        ) {
                            when (val o = outcome) {
                                is GenerationOutcome.Success -> {
                                    val doc = document
                                    if (doc != null) {
                                        ReadingSection(
                                            document = doc,
                                            settings = readingSettings,
                                            palette = palette,
                                            highlight = ttsHighlight,
                                            scrollState = scrollState,
                                            fromHistory = !saveHistory,
                                            note = readingNote,
                                            pinyinProvider = container.pinyinProvider,
                                            onLongPressOutOfLibrary = { token -> addTokenTarget = token },
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        SuccessInfoSection(
                                            outcome = o,
                                            request = effectiveRequest ?: o.request,
                                            resolvedReadings = resolvedReadings,
                                            actions = actions,
                                        )
                                    }
                                }

                                is GenerationOutcome.Failed -> FailedContent(
                                    outcome = o,
                                    palette = palette,
                                    generating = generating,
                                    onRegenerate = { regenerate() },
                                    onAccept = if (o.output != null && o.report != null) {
                                        { acceptDraftAsValid(o) }
                                    } else {
                                        null
                                    },
                                    onBack = onBack,
                                )

                                is GenerationOutcome.Error -> ErrorContent(
                                    outcome = o,
                                    palette = palette,
                                    generating = generating,
                                    onRegenerate = { regenerate() },
                                    onBack = onBack,
                                )
                            }
                            regenErrorBlock(regenError, palette)
                            Spacer(Modifier.height(28.dp))
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = generating,
                enter = fadeIn(tween(Motion.Medium)),
                exit = fadeOut(tween(Motion.Medium)),
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0x99000000)) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "正在重新生成…\n校验不通过会自动重试（最多 3 次）",
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 21.sp,
                        )
                    }
                }
            }
        }
    }

    // 长按字库外字/词 -> 选择要加入的字库
    val addTarget = addTokenTarget
    if (addTarget != null) {
        val lang = (effectiveRequest ?: successOutcome?.request ?: initialRequest).language
        AddToLibraryDialog(
            token = addTarget,
            language = lang,
            libraries = libraries.filter { it.language == lang },
            onDismiss = { addTokenTarget = null },
            onPick = { lib -> addTokenToLibrary(addTarget, lib) },
        )
    }

    // 存入文章库（生成结果页 / 视为合格文章后均可直接保存）
    if (showSaveArticleDialog && successOutcome != null && effectiveRequest != null) {
        SaveToArticleLibraryDialog(
            subtitle = "「${successOutcome.output.title.trim().ifEmpty { "（无标题）" }}」",
            articleRepo = container.articleRepository,
            onDismiss = { showSaveArticleDialog = false },
            onSaved = { showSaveArticleDialog = false },
            onSave = { collectionId, _ ->
                container.articleRepository.saveArticle(
                    collectionId = collectionId,
                    request = effectiveRequest,
                    output = successOutcome.output,
                    attempts = successOutcome.attempts,
                    acceptedManually = successOutcome.acceptedManually,
                )
            },
        )
    }
}

/** 长按字库外条目后弹出：选择要加入的字库（同语言）。 */
@Composable
private fun AddToLibraryDialog(
    token: String,
    language: Language,
    libraries: List<Library>,
    onDismiss: () -> Unit,
    onPick: (Library) -> Unit,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = libraries.firstOrNull { it.id == selectedId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加到字库") },
        text = {
            Column {
                Text(
                    text = "把「$token」添加到哪个${language.label}字库？",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(8.dp))
                if (libraries.isEmpty()) {
                    Text(
                        text = "还没有${language.label}字库。请先返回首页新建字库后再添加。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        libraries.forEach { lib ->
                            SelectChip(
                                text = "${lib.name}（${lib.entryCount} ${lib.language.unit}）",
                                selected = selectedId == lib.id,
                                onClick = { selectedId = lib.id },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "添加后，当前页面的这个${if (language == Language.ZH) "字" else "单词"}会按该字库的样式重新显示。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selected?.let(onPick) },
                enabled = selected != null,
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun regenErrorBlock(message: String?, palette: ReadingPalette) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium)),
        exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium)),
    ) {
        message?.let {
            Text(
                text = it,
                color = palette.error,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

private fun plainText(output: ParsedOutput): String = buildString {
    if (output.title.isNotBlank()) {
        append(output.title).append("\n\n")
    }
    append(output.paragraphs.joinToString("\n\n"))
}

private fun unitChar(request: GenRequest): String = when (request.lengthUnit) {
    LengthUnit.SENTENCES -> "句"
    LengthUnit.CHARS -> "字"
    LengthUnit.WORDS -> if (request.language == Language.ZH) "字" else "词"
}

private fun pctText(v: Double): String = "%.1f%%".format(v * 100)

private data class ExportNotice(val ok: Boolean, val message: String)

private class ResultActions(
    val generating: Boolean,
    val exportBusy: String?,
    val exportNotice: ExportNotice?,
    val palette: ReadingPalette,
    val onRegenerate: () -> Unit,
    val onCopy: () -> Unit,
    val onExportPdf: () -> Unit,
    val onExportImage: () -> Unit,
    val onPrint: () -> Unit,
    val onSaveToArticle: () -> Unit,
)

/**
 * 阅读正文区：纸张卡片 + 朗读高亮跟随自动滚动 + 说明文字。
 * 竖屏与横屏双栏共用，[scrollState] 是外层滚动容器的状态。
 */
@Composable
private fun ReadingSection(
    document: AnnotatedDocument,
    settings: ReadingSettings,
    palette: ReadingPalette,
    highlight: TtsHighlight?,
    scrollState: ScrollState,
    fromHistory: Boolean,
    pinyinProvider: PinyinProvider,
    note: String? = null,
    annotationJson: String? = null,
    onLongPressOutOfLibrary: ((String) -> Unit)? = null,
) {
    val density = LocalDensity.current
    var readerTopPx by remember { mutableFloatStateOf(0f) }
    var highlightAnchorPx by remember { mutableStateOf<Float?>(null) }

    // 朗读跟随：高亮移出可视区域时，把阅读视图自动滚动到高亮所在行（仅影响屏幕滚动，不参与导出）
    LaunchedEffect(scrollState) {
        snapshotFlow { highlightAnchorPx to readerTopPx }.collectLatest { (anchor, readerTop) ->
            if (anchor == null) return@collectLatest
            val viewport = scrollState.viewportSize
            if (viewport <= 0) return@collectLatest
            val target = readerTop + anchor
            val current = scrollState.value
            val topEdge = current + with(density) { 72.dp.toPx() }
            val bottomEdge = current + viewport - with(density) { 110.dp.toPx() }
            if (target < topEdge || target > bottomEdge) {
                val desired = (target - viewport * 0.32f).toInt().coerceIn(0, scrollState.maxValue)
                scrollState.animateScrollTo(desired)
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.paper,
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coordinates ->
                readerTopPx = coordinates.positionInParent().y
            },
    ) {
        RememberCharacterCardHost(
            annotationJson = annotationJson,
            pinyinProvider = pinyinProvider,
        ) { onCharacterClick ->
            AnnotatedReadingView(
                document = document,
                settings = settings,
                palette = palette,
                highlight = highlight,
                onHighlightAnchorChange = { anchor -> highlightAnchorPx = anchor },
                onLongPressOutOfLibrary = onLongPressOutOfLibrary,
                onTapCharacter = onCharacterClick,
                modifier = Modifier.padding(
                    horizontal = settings.marginHorizontalDp.dp,
                    vertical = 18.dp,
                ),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = (note ?: if (fromHistory) "历史记录回看" else "已自动保存到历史记录") +
            " · 点带下划线的汉字看田字格与组词 · 长按字库外的字/词可添加到字库 · 点右上角「Aa」可调整字号、标注字号、行高、字距、段距、页边距与护眼/夜间模式",
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = palette.muted,
    )
}

/** 统计卡 + 字库外条目 + 操作按钮 + 导出结果提示（竖屏在正文下方，横屏在右侧面板）。 */
@Composable
private fun SuccessInfoSection(
    outcome: GenerationOutcome.Success,
    request: GenRequest,
    resolvedReadings: Map<String, String>,
    actions: ResultActions,
) {
    val palette = actions.palette
    val report = outcome.report
    val generating = actions.generating
    val exportBusy = actions.exportBusy

    StatsCard(
        request = request,
        stats = report.stats,
        attempts = outcome.attempts,
        passed = report.passed && !outcome.acceptedManually,
        manualAccepted = outcome.acceptedManually,
        palette = palette,
    )

    // 已通过长按加入字库的条目不再计入「字库外条目」展示
    fun keyOf(text: String): String = if (request.language == Language.EN) text.lowercase() else text
    val libKeys = request.entries.map { keyOf(it) }.toHashSet()
    val bodyOut = report.bodyOutItems.filter { keyOf(it.text) !in libKeys }
    val titleOutAll = report.titleOutItems.filter { keyOf(it.text) !in libKeys }
    val titleOut = titleOutAll.filter { t -> bodyOut.none { keyOf(it.text) == keyOf(t.text) } }
    val outItems = bodyOut + titleOut
    Spacer(Modifier.height(12.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "字库外条目（${outItems.size}）",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    modifier = Modifier.weight(1f),
                )
                if (request.language == Language.EN && outItems.isNotEmpty()) {
                    Text("音标：${request.ipaAccent.label}", fontSize = 12.sp, color = palette.muted)
                }
            }
            Spacer(Modifier.height(6.dp))
            if (outItems.isEmpty()) {
                Text("全部内容都来自字库。", fontSize = 14.sp, color = palette.muted)
            } else {
                Text(
                    text = outItems.joinToString("　") { item ->
                        val reading = resolvedReadingFor(item, request.language, resolvedReadings)
                        buildString {
                            append(item.text)
                            if (!reading.isNullOrBlank()) append(" ").append(reading)
                            if (item.count > 1) append(" ×${item.count}")
                        }
                    },
                    fontSize = 16.sp,
                    lineHeight = 26.sp,
                    color = palette.text,
                )
                if (titleOutAll.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "（含标题中的：${titleOutAll.joinToString("、") { it.text }}，标题不计入比例）",
                        fontSize = 12.sp,
                        color = palette.muted,
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ReaderButton(
            onClick = actions.onRegenerate,
            enabled = !generating,
            modifier = Modifier.weight(1f),
            height = 50.dp,
            shape = RoundedCornerShape(14.dp),
            containerColor = palette.button,
            contentColor = palette.onButton,
        ) { Text("重新生成", fontWeight = FontWeight.Medium) }
        ReaderOutlinedButton(
            onClick = actions.onCopy,
            enabled = !generating,
            modifier = Modifier.weight(1f),
            height = 50.dp,
            shape = RoundedCornerShape(14.dp),
            contentColor = palette.text,
            borderColor = palette.cardBorder,
        ) { Text("复制全文") }
    }

    Spacer(Modifier.height(10.dp))
    ReaderOutlinedButton(
        onClick = actions.onSaveToArticle,
        enabled = !generating,
        modifier = Modifier.fillMaxWidth(),
        height = 46.dp,
        shape = RoundedCornerShape(12.dp),
        contentColor = palette.text,
        borderColor = palette.cardBorder,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
    ) { Text("存入文章库", fontSize = 14.sp) }

    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ExportActionButton(
            text = if (exportBusy == "PDF") "导出中…" else "导出 PDF",
            enabled = !generating && exportBusy == null,
            palette = palette,
            onClick = actions.onExportPdf,
            modifier = Modifier.weight(1f),
        )
        ExportActionButton(
            text = if (exportBusy == "图片") "导出中…" else "导出图片",
            enabled = !generating && exportBusy == null,
            palette = palette,
            onClick = actions.onExportImage,
            modifier = Modifier.weight(1f),
        )
        ExportActionButton(
            text = "打印",
            enabled = !generating && exportBusy == null,
            palette = palette,
            onClick = actions.onPrint,
            modifier = Modifier.weight(1f),
        )
    }

    AnimatedVisibility(
        visible = actions.exportNotice != null,
        enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium, easing = Motion.EnterEase)),
        exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium, easing = Motion.ExitEase)),
    ) {
        actions.exportNotice?.let { notice ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (notice.ok) palette.accentSoft else palette.errorSoft,
                border = BorderStroke(1.dp, if (notice.ok) palette.cardBorder else palette.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
            ) {
                Text(
                    text = notice.message,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = if (notice.ok) palette.onAccentSoft else palette.onErrorSoft,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun ExportActionButton(
    text: String,
    enabled: Boolean,
    palette: ReadingPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ReaderOutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        height = 48.dp,
        shape = RoundedCornerShape(12.dp),
        contentColor = palette.text,
        borderColor = palette.cardBorder,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
    ) {
        Text(text, fontSize = 14.sp, maxLines = 1)
    }
}

private fun resolvedReadingFor(item: OutItem, language: Language, resolved: Map<String, String>): String? {
    val key = if (language == Language.EN) item.text.lowercase() else item.text
    return resolved[key] ?: item.reading
}

@Composable
private fun StatsCard(
    request: GenRequest,
    stats: GenStats,
    attempts: Int,
    passed: Boolean,
    palette: ReadingPalette,
    manualAccepted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.accentSoft,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            val lengthLine = "实际篇幅：${stats.unitCount} ${unitChar(request)} · ${stats.sentenceCount} 句" +
                if (stats.lengthMet) "（符合要求）" else "（超出 ±15% 范围）"
            Text(lengthLine, fontSize = 14.sp, color = palette.onAccentSoft)

            Spacer(Modifier.height(4.dp))
            val ratioLine = if (stats.targetRatio <= 0.0) {
                "字库外比例：${pctText(stats.ratio)}（完全使用字库）· 达标 ✓"
            } else {
                "字库外比例：${pctText(stats.ratio)}（目标 ≤ ${pctText(stats.targetRatio)}）· " +
                    if (stats.ratioMet) "达标 ✓" else "未达标"
            }
            Text(ratioLine, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = palette.onAccentSoft)
            if (stats.targetRatio > 0.0) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "统计口径：字库外不同条目 ${stats.outOfLibCount} ÷ 正文计分 ${stats.countedTotal}（不含标点" +
                        (if (request.language == Language.EN) "与功能词" else "") + "，重复的字库外条目只计一次）",
                    fontSize = 12.sp,
                    color = palette.onAccentSoft,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = when {
                    manualAccepted -> "第 $attempts 次尝试未通过本地校验（已手动视为合格）"
                    passed -> "第 $attempts 次尝试通过本地校验"
                    else -> "共尝试 $attempts 次，仍未达标"
                },
                fontSize = 12.sp,
                color = palette.onAccentSoft,
            )
        }
    }
}

@Composable
private fun FailedContent(
    outcome: GenerationOutcome.Failed,
    palette: ReadingPalette,
    generating: Boolean,
    onRegenerate: () -> Unit,
    onAccept: (() -> Unit)?,
    onBack: () -> Unit,
) {
    Text(
        text = "没有生成出符合要求的内容",
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = palette.error,
        modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "已自动尝试 ${outcome.attempts} 次，仍未通过本地校验。条件不会被悄悄放宽；你可以直接重新生成，或返回调整篇幅 / 比例 / 字库。",
        fontSize = 14.sp,
        lineHeight = 21.sp,
        color = palette.muted,
    )

    Spacer(Modifier.height(12.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.errorSoft,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("未通过的原因", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.onErrorSoft)
            Spacer(Modifier.height(6.dp))
            outcome.issues.forEach { issue ->
                Text(
                    text = "• $issue",
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    color = palette.onErrorSoft,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
        }
    }

    outcome.report?.let { report ->
        Spacer(Modifier.height(12.dp))
        StatsCard(request = outcome.request, stats = report.stats, attempts = outcome.attempts, passed = false, palette = palette)
    }

    outcome.output?.let { draft ->
        Spacer(Modifier.height(14.dp))
        Text("上一次的草稿（未达标，仅供参考）", fontSize = 13.sp, color = palette.muted)
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.card,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (draft.title.isNotBlank()) {
                    Text(draft.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.text)
                    Spacer(Modifier.height(4.dp))
                }
                draft.paragraphs.forEach { p ->
                    Text(p, fontSize = 15.sp, lineHeight = 24.sp, color = palette.muted)
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    if (onAccept != null) {
        ReaderButton(
            onClick = onAccept,
            enabled = !generating,
            modifier = Modifier.fillMaxWidth(),
            height = 50.dp,
            shape = RoundedCornerShape(14.dp),
            containerColor = palette.button,
            contentColor = palette.onButton,
        ) { Text("视为合格文章", fontWeight = FontWeight.Medium) }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "将按正常生成结果页展示，可复制、朗读、导出与打印；未通过校验的原因仅作提示，统计不会改变。",
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = palette.muted,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReaderOutlinedButton(
                onClick = onRegenerate,
                enabled = !generating,
                modifier = Modifier.weight(1f),
                height = 50.dp,
                shape = RoundedCornerShape(14.dp),
                contentColor = palette.text,
                borderColor = palette.cardBorder,
            ) { Text("重新生成") }
            ReaderOutlinedButton(
                onClick = onBack,
                enabled = !generating,
                modifier = Modifier.weight(1f),
                height = 50.dp,
                shape = RoundedCornerShape(14.dp),
                contentColor = palette.text,
                borderColor = palette.cardBorder,
            ) { Text("返回修改条件") }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReaderButton(
                onClick = onRegenerate,
                enabled = !generating,
                modifier = Modifier.weight(1f),
                height = 50.dp,
                shape = RoundedCornerShape(14.dp),
                containerColor = palette.button,
                contentColor = palette.onButton,
            ) { Text("重新生成", fontWeight = FontWeight.Medium) }
            ReaderOutlinedButton(
                onClick = onBack,
                enabled = !generating,
                modifier = Modifier.weight(1f),
                height = 50.dp,
                shape = RoundedCornerShape(14.dp),
                contentColor = palette.text,
                borderColor = palette.cardBorder,
            ) { Text("返回修改条件") }
        }
    }
}

@Composable
private fun ErrorContent(
    outcome: GenerationOutcome.Error,
    palette: ReadingPalette,
    generating: Boolean,
    onRegenerate: () -> Unit,
    onBack: () -> Unit,
) {
    Text(
        text = "生成失败",
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = palette.error,
        modifier = Modifier.padding(top = 8.dp),
    )
    Spacer(Modifier.height(10.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = palette.errorSoft,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(outcome.error.message, fontSize = 14.sp, lineHeight = 21.sp, color = palette.onErrorSoft)
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (outcome.error.retryable) "这类问题通常可以直接重试。" else "请检查 AI 设置后再试。",
                fontSize = 13.sp,
                color = palette.onErrorSoft,
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ReaderButton(
            onClick = onRegenerate,
            enabled = !generating,
            modifier = Modifier.weight(1f),
            height = 50.dp,
            shape = RoundedCornerShape(14.dp),
            containerColor = palette.button,
            contentColor = palette.onButton,
        ) { Text("重试", fontWeight = FontWeight.Medium) }
        ReaderOutlinedButton(
            onClick = onBack,
            enabled = !generating,
            modifier = Modifier.weight(1f),
            height = 50.dp,
            shape = RoundedCornerShape(14.dp),
            contentColor = palette.text,
            borderColor = palette.cardBorder,
        ) { Text("返回修改条件") }
    }
}
