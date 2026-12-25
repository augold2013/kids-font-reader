package com.kidsreader.app.ui.article

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kidsreader.app.data.ArticleRepository
import com.kidsreader.app.ui.components.SelectChip
import kotlinx.coroutines.launch

/**
 * 选择（或新建）一个文章库并保存一篇文章：
 * 历史记录、生成结果页（含「视为合格文章」）共用同一套弹窗。
 *
 * @param subtitle 弹窗顶部展示的文章标题（如「小明」）
 * @param onSave 真正的保存动作，由调用方决定保存哪份快照；成功后弹窗提示并回调 [onSaved]
 */
@Composable
fun SaveToArticleLibraryDialog(
    subtitle: String,
    articleRepo: ArticleRepository,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onSave: suspend (collectionId: String, collectionName: String) -> Unit,
) {
    val collections by articleRepo.collections.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selectedId by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { articleRepo.refresh() }
    LaunchedEffect(collections) {
        if (selectedId == null || collections.none { it.id == selectedId }) {
            selectedId = collections.firstOrNull()?.id
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("存入文章库") },
        text = {
            Column {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (collections.isEmpty()) "还没有文章库，在下方输入名称新建一个：" else "选择要存入的文章库：",
                    fontSize = 13.sp,
                )
                if (collections.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        collections.forEach { c ->
                            SelectChip(
                                text = "${c.name}（${c.articleCount} 篇）",
                                selected = selectedId == c.id && newName.isBlank(),
                                onClick = {
                                    selectedId = c.id
                                    newName = ""
                                },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("或新建文章库：", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.take(30) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("新文章库名称（选填）", fontSize = 14.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && (newName.isNotBlank() || selectedId != null),
                onClick = {
                    if (saving) return@TextButton
                    saving = true
                    scope.launch {
                        try {
                            val trimmed = newName.trim()
                            val targetId: String
                            val targetName: String
                            if (trimmed.isNotEmpty()) {
                                targetId = articleRepo.createCollection(trimmed)
                                targetName = trimmed
                            } else {
                                targetId = selectedId ?: return@launch
                                targetName = collections.firstOrNull { it.id == targetId }?.name ?: ""
                            }
                            onSave(targetId, targetName)
                            saving = false
                            Toast.makeText(context, "已存入文章库「$targetName」", Toast.LENGTH_SHORT).show()
                            onSaved()
                        } catch (e: Exception) {
                            saving = false
                            Toast.makeText(context, "保存失败：${e.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
                        }
                    }
                },
            ) { Text(if (saving) "保存中…" else "保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("取消") }
        },
    )
}
