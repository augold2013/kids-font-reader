package com.kidsreader.app.ui.library

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kidsreader.app.core.model.AddResult
import com.kidsreader.app.core.model.Entry
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.model.Library
import com.kidsreader.app.core.text.PinyinProvider
import com.kidsreader.app.data.LibraryRepository
import com.kidsreader.app.ui.character.CharacterCardForChar
import com.kidsreader.app.ui.character.WordProvider
import com.kidsreader.app.ui.components.AdaptiveContent
import com.kidsreader.app.ui.components.BackButton
import com.kidsreader.app.ui.components.ReaderButton
import com.kidsreader.app.ui.components.ReaderOutlinedButton
import com.kidsreader.app.ui.components.SelectChip
import com.kidsreader.app.ui.components.layoutFade
import com.kidsreader.app.ui.components.rememberLayoutFade
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.components.rememberWindowSize
import com.kidsreader.app.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryEditScreen(
    repository: LibraryRepository,
    libraryId: String,
    onBack: () -> Unit,
    pinyinProvider: PinyinProvider = remember { PinyinProvider() },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val window = rememberWindowSize()
    val wide = window.isWideLayout
    val layoutFade = rememberLayoutFade(wide)
    val libraries by repository.libraries.collectAsStateWithLifecycle()
    val library = libraries.firstOrNull { it.id == libraryId }

    var entries by remember { mutableStateOf<List<Entry>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var lastResult by remember { mutableStateOf<AddResult?>(null) }
    var showPaste by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var fileError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var showTransfer by remember { mutableStateOf(false) }
    // 删除模式：点「选字删除」进入，单击字块选中，点底部「确定」后二次确认再删除并退出
    var deleteMode by remember { mutableStateOf(false) }
    var deleteSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    // 短按中文字块弹出的组词田字格卡片（仅中文库；英文单词不弹中文卡片）
    var cardChar by remember { mutableStateOf<String?>(null) }

    val language = library?.language ?: Language.ZH

    LaunchedEffect(Unit) {
        WordProvider.loadLocal(context.applicationContext)
    }

    LaunchedEffect(libraryId, reloadKey, libraries) {
        if (library == null) return@LaunchedEffect
        try {
            entries = repository.entries(libraryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            entries = emptyList()
            fileError = "读取字库内容失败：${e.message ?: "未知错误"}"
        }
    }

    suspend fun addRaw(text: String) {
        if (text.isBlank()) return
        try {
            lastResult = repository.addEntries(libraryId, text)
            reloadKey++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fileError = "保存失败：${e.message ?: "未知错误"}"
        }
    }

    fun exitDeleteMode() {
        deleteMode = false
        deleteSelection = emptySet()
        showDeleteConfirm = false
    }

    fun enterDeleteMode() {
        if (entries.isEmpty()) return
        cardChar = null
        deleteSelection = emptySet()
        deleteMode = true
    }

    fun deleteSelected(targets: List<Entry>) {
        if (targets.isEmpty()) return
        showDeleteConfirm = false
        scope.launch {
            try {
                for (t in targets) repository.removeEntry(libraryId, t.norm)
                reloadKey++
                deleteSelection = emptySet()
                deleteMode = false
                Toast.makeText(context, "已删除 ${targets.size} ${language.unit}", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fileError = "删除失败：${e.message ?: "未知错误"}"
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    fileError = "导入失败：文件读取失败或内容为空，请确认是 UTF-8 编码的 txt / csv / md 文件。"
                } else {
                    addRaw(text)
                }
            }
        }
    }

    if (library == null) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text("字库", fontWeight = FontWeight.SemiBold, fontSize = 19.sp) },
                    navigationIcon = { BackButton(onClick = onBack) },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("字库不存在或已被删除", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "它可能已经在首页被删除了，返回首页重新选择吧。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 21.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    ReaderButton(onClick = onBack, height = 46.dp, shape = RoundedCornerShape(12.dp)) {
                        Text("返回首页")
                    }
                }
            }
        }
        return
    }

    val emptyText = if (language == Language.ZH)
        "还没有字。\n在上方输入、批量粘贴，或导入 txt 文件。\n会自动去掉重复的字。"
    else "还没有单词。\n在上方输入、批量粘贴，或导入 txt 文件。\n会自动去掉重复的单词（不区分大小写）。"

    val handleBack: () -> Unit = { if (deleteMode) exitDeleteMode() else onBack() }

    BackHandler(enabled = deleteMode) { exitDeleteMode() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = library?.name ?: "字库",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 19.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${language.label} · ${entries.size} ${language.unit}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { BackButton(onClick = handleBack) },
                actions = {
                    if (entries.isNotEmpty() && !deleteMode) {
                        TextButton(onClick = { showTransfer = true }) { Text("转移字库") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (deleteMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReaderOutlinedButton(
                            onClick = { exitDeleteMode() },
                            modifier = Modifier.weight(1f),
                            height = 48.dp,
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("取消") }
                        ReaderButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = deleteSelection.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            height = 48.dp,
                            shape = RoundedCornerShape(12.dp),
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ) {
                            Text(
                                if (deleteSelection.isEmpty()) "确定"
                                else "确定（${deleteSelection.size}）",
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (wide) {
            // 横屏双栏：左侧输入与批量操作，右侧字/词网格
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 20.dp)
                    .layoutFade(layoutFade),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    modifier = Modifier
                        .width(320.dp)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                if (language == Language.ZH) "输入汉字，如：小明在草地上"
                                else "输入单词，空格或逗号分隔",
                                fontSize = 14.sp,
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    ReaderButton(
                        onClick = {
                            val text = input
                            input = ""
                            scope.launch { addRaw(text) }
                        },
                        enabled = input.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        height = 48.dp,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("添加") }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderOutlinedButton(
                            onClick = { showPaste = true },
                            shape = RoundedCornerShape(12.dp),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("批量粘贴", fontSize = 14.sp, maxLines = 1) }
                        ReaderOutlinedButton(
                            onClick = { filePicker.launch(arrayOf("text/*")) },
                            shape = RoundedCornerShape(12.dp),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("导入文件", fontSize = 14.sp, maxLines = 1) }
                        ReaderOutlinedButton(
                            onClick = { enterDeleteMode() },
                            enabled = entries.isNotEmpty() && !deleteMode,
                            shape = RoundedCornerShape(12.dp),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("选字删除", fontSize = 14.sp, maxLines = 1) }
                    }

                    AnimatedVisibility(
                        visible = lastResult != null,
                        enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium)),
                        exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium)),
                    ) {
                        lastResult?.let { r ->
                            Text(
                                text = "本次新增 ${r.added} 条" + if (r.duplicated > 0) "，去重 ${r.duplicated} 条" else "",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = if (deleteMode) {
                            "删除模式：点字块选中要删除的条目，再点底部「确定」并确认。"
                        } else if (language == Language.ZH) {
                            "提示：点字块可看田字格与组词；删除请点上方「选字删除」；重复内容会自动去重。"
                        } else {
                            "提示：删除请点上方「选字删除」；重复内容会自动去重。"
                        },
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = if (deleteMode) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.height(24.dp))
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    if (entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = emptyText,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 22.sp,
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 64.dp),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            items(entries, key = { it.norm }) { entry ->
                                EntryChip(
                                    display = entry.display,
                                    selectedForDelete = deleteMode && entry.norm in deleteSelection,
                                    onClick = when {
                                        deleteMode -> {
                                            {
                                                deleteSelection = if (entry.norm in deleteSelection) {
                                                    deleteSelection - entry.norm
                                                } else {
                                                    deleteSelection + entry.norm
                                                }
                                            }
                                        }
                                        language == Language.ZH -> { { cardChar = entry.display } }
                                        else -> null
                                    },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            AdaptiveContent(
                maxWidth = if (window.isLandscape) 720.dp else 860.dp,
                modifier = Modifier
                    .padding(padding)
                    .layoutFade(layoutFade),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(
                                    if (language == Language.ZH) "输入汉字，如：小明在草地上"
                                    else "输入单词，空格或逗号分隔",
                                    fontSize = 14.sp,
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        ReaderButton(
                            onClick = {
                                val text = input
                                input = ""
                                scope.launch { addRaw(text) }
                            },
                            enabled = input.isNotBlank(),
                            height = 52.dp,
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("添加") }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderOutlinedButton(
                            onClick = { showPaste = true },
                            shape = RoundedCornerShape(12.dp),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("批量粘贴", fontSize = 14.sp, maxLines = 1) }
                        ReaderOutlinedButton(
                            onClick = { filePicker.launch(arrayOf("text/*")) },
                            shape = RoundedCornerShape(12.dp),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("导入文件", fontSize = 14.sp, maxLines = 1) }
                        ReaderOutlinedButton(
                            onClick = { enterDeleteMode() },
                            enabled = entries.isNotEmpty() && !deleteMode,
                            shape = RoundedCornerShape(12.dp),
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("选字删除", fontSize = 14.sp, maxLines = 1) }
                    }

                    AnimatedVisibility(
                        visible = lastResult != null,
                        enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium)),
                        exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium)),
                    ) {
                        lastResult?.let { r ->
                            Text(
                                text = "本次新增 ${r.added} 条" + if (r.duplicated > 0) "，去重 ${r.duplicated} 条" else "",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }

                    if (deleteMode) {
                        Text(
                            text = "删除模式：点字块选中要删除的${if (language == Language.ZH) "字" else "单词"}，再点底部「确定」并确认。",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    if (entries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = emptyText,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 22.sp,
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 64.dp),
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                        ) {
                            items(entries, key = { it.norm }) { entry ->
                                EntryChip(
                                    display = entry.display,
                                    selectedForDelete = deleteMode && entry.norm in deleteSelection,
                                    onClick = when {
                                        deleteMode -> {
                                            {
                                                deleteSelection = if (entry.norm in deleteSelection) {
                                                    deleteSelection - entry.norm
                                                } else {
                                                    deleteSelection + entry.norm
                                                }
                                            }
                                        }
                                        language == Language.ZH -> { { cardChar = entry.display } }
                                        else -> null
                                    },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPaste) {
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("批量粘贴") },
            text = {
                Column {
                    Text(
                        text = if (language == Language.ZH)
                            "粘贴任意中文文本，会自动提取其中的汉字并去重。"
                        else "粘贴任意英文文本，会自动提取单词并去重（不区分大小写）。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        placeholder = { Text("在这里粘贴…", fontSize = 14.sp) },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val text = pasteText
                        pasteText = ""
                        showPaste = false
                        scope.launch { addRaw(text) }
                    },
                    enabled = pasteText.isNotBlank(),
                ) { Text("添加到字库") }
            },
            dismissButton = {
                TextButton(onClick = { showPaste = false }) { Text("取消") }
            },
        )
    }

    if (showDeleteConfirm) {
        val targets = entries.filter { it.norm in deleteSelection }
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除条目") },
            text = {
                Column {
                    Text("确定删除选中的 ${targets.size} ${language.unit}吗？删除后无法恢复。")
                    if (targets.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = targets.take(20).joinToString("、") { it.display } +
                                if (targets.size > 20) "…" else "",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { deleteSelected(targets) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showTransfer) {
        TransferLibraryDialog(
            sourceName = library?.name.orEmpty(),
            sourceCount = entries.size,
            unit = language.unit,
            languageLabel = language.label,
            candidates = libraries.filter { it.language == language && it.id != libraryId },
            onDismiss = { showTransfer = false },
            onConfirm = { target, deleteSource ->
                showTransfer = false
                scope.launch {
                    try {
                        val result = repository.transferAllEntries(libraryId, target.id)
                        val msg = "已转移 ${result.moved} ${language.unit}到「${target.name}」" +
                            if (result.duplicated > 0) "（${result.duplicated} 个目标库已存在，已跳过）" else ""
                        if (deleteSource) {
                            repository.deleteLibrary(libraryId)
                            Toast.makeText(context, "$msg，并删除了当前字库", Toast.LENGTH_LONG).show()
                            onBack()
                        } else {
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            reloadKey++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        fileError = "转移失败：${e.message ?: "未知错误"}"
                    }
                }
            },
        )
    }

    fileError?.let { msg ->
        AlertDialog(
            onDismissRequest = { fileError = null },
            title = { Text("提示") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = { fileError = null }) { Text("知道了") }
            },
        )
    }

    // 短按中文字块：弹出组词田字格卡片（可朗读该字）
    cardChar?.let { ch ->
        CharacterCardForChar(
            char = ch,
            pinyinProvider = pinyinProvider,
            onDismiss = { cardChar = null },
        )
    }
}

@Composable
private fun TransferLibraryDialog(
    sourceName: String,
    sourceCount: Int,
    unit: String,
    languageLabel: String,
    candidates: List<Library>,
    onDismiss: () -> Unit,
    onConfirm: (target: Library, deleteSource: Boolean) -> Unit,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var deleteSource by remember { mutableStateOf(false) }
    val selected = candidates.firstOrNull { it.id == selectedId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("转移字库") },
        text = {
            Column {
                Text(
                    text = "把「$sourceName」的 $sourceCount ${unit}转移到另一个${languageLabel}字库：",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(8.dp))
                if (candidates.isEmpty()) {
                    Text(
                        text = "没有其他${languageLabel}字库。请先返回首页新建一个字库，再回来转移。",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        candidates.forEach { lib ->
                            SelectChip(
                                text = "${lib.name}（${lib.entryCount} ${unit}）",
                                selected = selectedId == lib.id,
                                onClick = { selectedId = lib.id },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "目标字库中已存在的条目会自动跳过；转移后本字库会清空。",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = deleteSource, onCheckedChange = { deleteSource = it })
                        Text("转移后删除当前字库", fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selected?.let { onConfirm(it, deleteSource) } },
                enabled = selected != null,
            ) { Text("转移") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun EntryChip(
    display: String,
    selectedForDelete: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.93f)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selectedForDelete) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            if (selectedForDelete) 1.5.dp else 1.dp,
            if (selectedForDelete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = display,
                fontSize = 17.sp,
                color = if (selectedForDelete) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
            )
        }
    }
}
