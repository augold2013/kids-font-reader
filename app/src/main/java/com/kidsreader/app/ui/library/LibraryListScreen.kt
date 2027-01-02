package com.kidsreader.app.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.model.Library
import com.kidsreader.app.data.LibraryRepository
import com.kidsreader.app.ui.components.AdaptiveContent
import com.kidsreader.app.ui.components.ReaderButton
import com.kidsreader.app.ui.components.ReaderOutlinedButton
import com.kidsreader.app.ui.components.SelectChip
import com.kidsreader.app.ui.components.layoutFade
import com.kidsreader.app.ui.components.rememberLayoutFade
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.components.rememberWindowSize
import com.kidsreader.app.ui.theme.Motion
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryListScreen(
    repo: LibraryRepository,
    onOpenLibrary: (String) -> Unit,
    onGenerate: () -> Unit,
    onHistory: () -> Unit,
    onArticles: () -> Unit,
    onSettings: () -> Unit,
) {
    val libraries by repo.libraries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val window = rememberWindowSize()
    val wide = window.isWideLayout
    val layoutFade = rememberLayoutFade(wide)

    var showCreate by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Library?>(null) }
    var deleteTarget by remember { mutableStateOf<Library?>(null) }

    val fabInteraction = remember { MutableInteractionSource() }
    val fabScale = rememberPressScale(fabInteraction, pressedScale = 0.95f)

    val activeLibrary = libraries.firstOrNull { it.isActive } ?: libraries.firstOrNull()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("小字库", fontWeight = FontWeight.Bold) },
                actions = {
                    if (!wide) {
                        TextButton(onClick = onHistory) { Text("历史") }
                        TextButton(onClick = onArticles) { Text("文章库") }
                        TextButton(onClick = onSettings) { Text("设置") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            if (!wide) {
                ExtendedFloatingActionButton(
                    onClick = { showCreate = true },
                    modifier = Modifier.graphicsLayer {
                        scaleX = fabScale
                        scaleY = fabScale
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    interactionSource = fabInteraction,
                ) { Text("＋ 新建字库") }
            }
        },
        bottomBar = {
            if (!wide) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        ReaderButton(
                            onClick = onGenerate,
                            enabled = libraries.isNotEmpty(),
                            modifier = Modifier
                                .widthIn(max = if (window.isLandscape) 720.dp else 860.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            height = 52.dp,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("生成阅读", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (wide) {
            // 横屏双栏：左侧字库列表，右侧常用操作面板
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 20.dp)
                    .layoutFade(layoutFade),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    if (libraries.isEmpty()) {
                        EmptyLibraries(onCreate = { showCreate = true })
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(libraries, key = { it.id }) { lib ->
                                LibraryCard(
                                    library = lib,
                                    onClick = {
                                        scope.launch { repo.setActive(lib.id) }
                                        onOpenLibrary(lib.id)
                                    },
                                    onRename = { renameTarget = lib },
                                    onDelete = { deleteTarget = lib },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.width(320.dp).fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                    ) {
                        Text(
                            text = "开始生成",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        if (activeLibrary != null) {
                            Text(
                                text = "当前字库：${activeLibrary.name}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${activeLibrary.language.label} · ${activeLibrary.entryCount} ${activeLibrary.language.unit}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = "还没有字库，先新建一个吧。",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        ReaderButton(
                            onClick = onGenerate,
                            enabled = libraries.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                            height = 52.dp,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("生成阅读", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.height(10.dp))
                        ReaderOutlinedButton(
                            onClick = { showCreate = true },
                            modifier = Modifier.fillMaxWidth(),
                            height = 46.dp,
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("＋ 新建字库") }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ReaderOutlinedButton(
                                onClick = onHistory,
                                modifier = Modifier.weight(1f),
                                height = 44.dp,
                                shape = RoundedCornerShape(12.dp),
                            ) { Text("历史记录", fontSize = 14.sp) }
                            ReaderOutlinedButton(
                                onClick = onArticles,
                                modifier = Modifier.weight(1f),
                                height = 44.dp,
                                shape = RoundedCornerShape(12.dp),
                            ) { Text("文章库", fontSize = 14.sp) }
                        }
                        Spacer(Modifier.height(10.dp))
                        ReaderOutlinedButton(
                            onClick = onSettings,
                            modifier = Modifier.fillMaxWidth(),
                            height = 44.dp,
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("AI 设置", fontSize = 14.sp) }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "点左侧字库卡片即可进入字库增删内容，并设为「当前」字库。",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                if (libraries.isEmpty()) {
                    EmptyLibraries(onCreate = { showCreate = true })
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(libraries, key = { it.id }) { lib ->
                            LibraryCard(
                                library = lib,
                                onClick = {
                                    scope.launch { repo.setActive(lib.id) }
                                    onOpenLibrary(lib.id)
                                },
                                onRename = { renameTarget = lib },
                                onDelete = { deleteTarget = lib },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateLibraryDialog(
            onDismiss = { showCreate = false },
            onConfirm = { name, language ->
                showCreate = false
                scope.launch {
                    val id = repo.createLibrary(name, language)
                    onOpenLibrary(id)
                }
            },
        )
    }

    renameTarget?.let { target ->
        RenameLibraryDialog(
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                scope.launch { repo.renameLibrary(target.id, newName) }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除字库") },
            text = {
                Text("确定删除「${target.name}」吗？其中的 ${target.entryCount} ${target.language.unit}会一起删除，且无法恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        scope.launch { repo.deleteLibrary(target.id) }
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun EmptyLibraries(onCreate: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("还没有字库", fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "先新建一个字库，把你认识的字或单词存进来，就可以生成带拼音/音标的阅读材料了。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(14.dp))
            ReaderButton(
                onClick = onCreate,
                height = 46.dp,
                shape = RoundedCornerShape(12.dp),
            ) { Text("＋ 新建第一个字库", fontSize = 15.sp) }
        }
    }
}

@Composable
private fun LibraryCard(
    library: Library,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.985f)
    val elevation by animateDpAsState(
        targetValue = if (library.isActive) 1.dp else 1.dp,
        animationSpec = tween(Motion.Fast),
        label = "cardElevation",
    )
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        border = BorderStroke(
            1.dp,
            if (library.isActive) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            },
        ),
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = library.name,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    AnimatedVisibility(
                        visible = library.isActive,
                        enter = fadeIn(tween(Motion.Fast)) + scaleIn(tween(Motion.Fast), initialScale = 0.7f),
                        exit = fadeOut(tween(Motion.Fast)) + scaleOut(tween(Motion.Fast), targetScale = 0.7f),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "当前",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${library.language.label} · ${library.entryCount} ${library.language.unit}",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Text("⋮", fontSize = 20.sp)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        onClick = {
                            menu = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("删除") },
                        onClick = {
                            menu = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateLibraryDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Language) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(Language.ZH) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建字库") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("字库名称") },
                    placeholder = {
                        Text(if (language == Language.ZH) "如：一年级生字" else "如：Week 1 words")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "语言",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Language.entries.forEach { l ->
                        SelectChip(
                            text = l.label,
                            selected = language == l,
                            onClick = { language = l },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), language) },
                enabled = name.isNotBlank(),
            ) { Text("创建") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun RenameLibraryDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("重命名字库") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("字库名称") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
