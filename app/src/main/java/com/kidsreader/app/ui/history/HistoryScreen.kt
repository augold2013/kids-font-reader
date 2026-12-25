package com.kidsreader.app.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.kidsreader.app.core.model.HistoryEntry
import com.kidsreader.app.data.ArticleRepository
import com.kidsreader.app.data.HistoryRepository
import com.kidsreader.app.ui.article.SaveToArticleLibraryDialog
import com.kidsreader.app.ui.components.AdaptiveContent
import com.kidsreader.app.ui.components.BackButton
import com.kidsreader.app.ui.components.layoutFade
import com.kidsreader.app.ui.components.rememberLayoutFade
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.components.rememberWindowSize
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    repo: HistoryRepository,
    articleRepo: ArticleRepository,
    onBack: () -> Unit,
    onOpen: (HistoryEntry) -> Unit,
) {
    val history by repo.history.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val window = rememberWindowSize()
    val wide = window.isWideLayout
    val layoutFade = rememberLayoutFade(wide)
    var deleteTarget by remember { mutableStateOf<HistoryEntry?>(null) }
    var saveTarget by remember { mutableStateOf<HistoryEntry?>(null) }

    LaunchedEffect(Unit) { repo.refresh() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("历史记录", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { BackButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        AdaptiveContent(
            maxWidth = if (window.isLandscape) 860.dp else 960.dp,
            modifier = Modifier
                .padding(padding)
                .layoutFade(layoutFade),
        ) {
            if (history.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("还没有历史记录", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "成功生成的阅读材料会自动保存在本机，方便随时回看、导出或打印。回到首页点「生成阅读」试试看吧。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(history, key = { it.id }) { entry ->
                        HistoryCard(
                            entry = entry,
                            onClick = { onOpen(entry) },
                            onSaveToCollection = { saveTarget = entry },
                            onDelete = { deleteTarget = entry },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    item {
                        Text(
                            text = "共 ${history.size} 条记录 · 仅保存在本机",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 12.dp),
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除历史记录") },
            text = {
                Text("确定删除「${target.displayTitle}」这条记录吗？删除后无法恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.id
                        deleteTarget = null
                        scope.launch { repo.delete(id) }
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

    saveTarget?.let { target ->
        SaveToArticleLibraryDialog(
            subtitle = "「${target.displayTitle}」",
            articleRepo = articleRepo,
            onDismiss = { saveTarget = null },
            onSaved = { saveTarget = null },
            onSave = { id, _ -> articleRepo.saveArticle(id, target) },
        )
    }
}

@Composable
private fun HistoryCard(
    entry: HistoryEntry,
    onClick: () -> Unit,
    onSaveToCollection: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.985f)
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
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = entry.language.label,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = entry.displayTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "字库「${entry.libraryName}」 · ${formatTime(entry.createdAt)}",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = ratioText(entry) + if (entry.acceptedManually) " · 已视为合格" else "",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (entry.ratioMet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = onSaveToCollection,
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                ) {
                    Text("存入文章库", fontSize = 13.sp)
                }
            }
            TextButton(onClick = onDelete) {
                Text("删除", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun pct(v: Double): String = "%.1f%%".format(v * 100)

private fun ratioText(entry: HistoryEntry): String =
    if (entry.targetRatio <= 0.0) {
        "完全使用字库 · 字库外 ${pct(entry.ratio)} ✓"
    } else {
        "字库外 ${pct(entry.ratio)}（目标 ≤ ${pct(entry.targetRatio)}）· " +
            if (entry.ratioMet) "达标 ✓" else "未达标"
    }

private fun formatTime(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
