package com.kidsreader.app.ui.generate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kidsreader.app.AppContainer
import com.kidsreader.app.ai.AiConfig
import com.kidsreader.app.core.model.IpaAccent
import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.model.Library
import com.kidsreader.app.domain.GenRequest
import com.kidsreader.app.domain.GenType
import com.kidsreader.app.domain.GenerationOutcome
import com.kidsreader.app.domain.LengthUnit
import com.kidsreader.app.domain.LibrarySource
import com.kidsreader.app.ui.components.AdaptiveContent
import com.kidsreader.app.ui.components.BackButton
import com.kidsreader.app.ui.components.ReaderButton
import com.kidsreader.app.ui.components.SelectChip
import com.kidsreader.app.ui.components.layoutFade
import com.kidsreader.app.ui.components.rememberLayoutFade
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.components.rememberWindowSize
import com.kidsreader.app.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private fun presetValues(language: Language, unit: LengthUnit): List<Int> = when (unit) {
    LengthUnit.SENTENCES -> listOf(2, 4, 6)
    LengthUnit.CHARS -> if (language == Language.ZH) listOf(30, 60, 100) else listOf(20, 40, 70)
    LengthUnit.WORDS -> listOf(20, 40, 70)
}

private val PRESET_LABELS = listOf("短", "中", "长")

private fun defaultUnit(language: Language): LengthUnit =
    if (language == Language.ZH) LengthUnit.CHARS else LengthUnit.WORDS

private fun unitOptions(language: Language): List<LengthUnit> =
    if (language == Language.ZH) listOf(LengthUnit.SENTENCES, LengthUnit.CHARS)
    else listOf(LengthUnit.SENTENCES, LengthUnit.WORDS)

private fun unitLabel(language: Language, unit: LengthUnit): String = when (unit) {
    LengthUnit.SENTENCES -> "句子数"
    LengthUnit.CHARS -> "字数"
    LengthUnit.WORDS -> if (language == Language.ZH) "字数" else "单词数"
}

/** 单次生成的目标篇幅上限：按单位给出，避免超出模型输出长度与校验能力。 */
private fun targetLimit(unit: LengthUnit): Int = when (unit) {
    LengthUnit.SENTENCES -> 100
    LengthUnit.CHARS -> 500
    LengthUnit.WORDS -> 300
}

/** 字库字体颜色的可选色板（名称仅用于无障碍描述）。 */
private val LIBRARY_COLOR_PRESETS: List<Pair<String, Int>> = listOf(
    "红色" to 0xFFD24B3E.toInt(),
    "橙色" to 0xFFD97706.toInt(),
    "绿色" to 0xFF2E8B57.toInt(),
    "蓝色" to 0xFF2B6CB0.toInt(),
    "紫色" to 0xFF7C4DBE.toInt(),
    "棕色" to 0xFF8B5A2B.toInt(),
    "粉色" to 0xFFC2417A.toInt(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerateSetupScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLibrary: (String) -> Unit,
    onGenerated: (GenRequest, GenerationOutcome) -> Unit,
) {
    val libraries by container.repository.libraries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val window = rememberWindowSize()
    val wide = window.isWideLayout
    val layoutFade = rememberLayoutFade(wide)

    var language by remember { mutableStateOf(Language.ZH) }
    var selectedIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var colorByLib by remember { mutableStateOf<Map<String, Int?>>(emptyMap()) }
    var annotateByLib by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var initialized by remember { mutableStateOf(false) }

    var genType by remember { mutableStateOf(GenType.ARTICLE) }
    var lengthUnit by remember { mutableStateOf(LengthUnit.CHARS) }
    var targetText by remember { mutableStateOf("60") }
    var allowOut by remember { mutableStateOf(false) }
    var ratioPercent by remember { mutableFloatStateOf(5f) }
    var ipaAccent by remember { mutableStateOf(IpaAccent.AMERICAN) }
    var topic by remember { mutableStateOf("") }

    var aiConfig by remember { mutableStateOf(AiConfig()) }
    var hasKey by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var precheckError by remember { mutableStateOf<String?>(null) }

    val leftScroll = rememberScrollState()
    val rightScroll = rememberScrollState()

    LaunchedEffect(libraries) {
        if (!initialized && libraries.isNotEmpty()) {
            val active = libraries.firstOrNull { it.isActive } ?: libraries.first()
            language = active.language
            selectedIds = listOf(active.id)
            lengthUnit = defaultUnit(active.language)
            targetText = presetValues(active.language, lengthUnit)[1].toString()
            initialized = true
        }
    }

    LaunchedEffect(Unit) {
        aiConfig = container.prefs.aiConfig.first()
        hasKey = container.secureKeyStore.hasKey()
        ipaAccent = container.prefs.ipaAccent.first()
    }

    val libsForLanguage = libraries.filter { it.language == language }
    val selectedLibs = libsForLanguage.filter { it.id in selectedIds }

    fun resetLength(lang: Language, unit: LengthUnit) {
        lengthUnit = unit
        targetText = if (genType == GenType.SENTENCE) "1"
        else presetValues(lang, unit)[1].toString()
    }

    fun switchLanguage(newLang: Language) {
        if (newLang == language) return
        language = newLang
        selectedIds = listOfNotNull(
            (libraries.firstOrNull { it.language == newLang && it.isActive }
                ?: libraries.firstOrNull { it.language == newLang })?.id,
        )
        val unit = when {
            genType == GenType.SENTENCE -> LengthUnit.SENTENCES
            lengthUnit == LengthUnit.CHARS && newLang == Language.EN -> LengthUnit.WORDS
            lengthUnit == LengthUnit.WORDS && newLang == Language.ZH -> LengthUnit.CHARS
            else -> lengthUnit
        }
        resetLength(newLang, unit)
        precheckError = null
    }

    fun toggleLibrary(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
        precheckError = null
    }

    fun switchGenType(newType: GenType) {
        if (newType == genType) return
        genType = newType
        if (newType == GenType.SENTENCE) {
            resetLength(language, LengthUnit.SENTENCES)
        } else {
            resetLength(language, defaultUnit(language))
        }
    }

    fun startGenerate() {
        precheckError = null
        val libs = selectedLibs
        if (libs.isEmpty()) {
            precheckError = "请先选择至少一个${language.label}字库。"
            return
        }
        val emptyLib = libs.firstOrNull { it.entryCount == 0 }
        if (emptyLib != null) {
            precheckError = "字库「${emptyLib.name}」还是空的，请先添加内容再生成。"
            return
        }
        val value = targetText.toIntOrNull()
        val limit = targetLimit(lengthUnit)
        if (value == null || value !in 1..limit) {
            precheckError = "篇幅请输入 1–$limit 之间的整数。"
            return
        }
        scope.launch {
            try {
                val cfg = container.prefs.aiConfig.first()
                val key = container.secureKeyStore.load()
                if (!cfg.isComplete || key.isNullOrBlank()) {
                    precheckError = "还没有配置 AI 接口（Base URL / API Key / 模型名）。"
                    return@launch
                }
                val sources = ArrayList<LibrarySource>(libs.size)
                val merged = LinkedHashSet<String>()
                for (lib in libs) {
                    val entries = container.repository.entries(lib.id).map { it.display }
                    merged.addAll(entries)
                    sources += LibrarySource(
                        libraryId = lib.id,
                        libraryName = lib.name,
                        entries = entries,
                        colorArgb = colorByLib[lib.id],
                        annotate = annotateByLib[lib.id] == true,
                    )
                }
                val request = GenRequest(
                    language = language,
                    libraryId = libs.joinToString(",") { it.id },
                    libraryName = libs.joinToString("、") { it.name },
                    entries = merged.toList(),
                    allowOutOfLibrary = allowOut,
                    targetRatio = if (allowOut) ratioPercent / 100.0 else 0.0,
                    genType = genType,
                    lengthUnit = lengthUnit,
                    targetValue = value,
                    topic = topic.trim(),
                    ipaAccent = ipaAccent,
                    sources = sources,
                )
                generating = true
                try {
                    val outcome = container.generationEngine.generate(request, cfg, key)
                    onGenerated(request, outcome)
                } finally {
                    generating = false
                }
            } catch (e: CancellationException) {
                generating = false
                throw e
            } catch (e: Exception) {
                generating = false
                precheckError = "生成过程中出现异常：${e.message ?: "未知错误"}，请重试。"
            }
        }
    }

    val canGenerate = selectedLibs.isNotEmpty() && selectedLibs.all { it.entryCount > 0 } && !generating
    val needAiConfig = !aiConfig.isComplete || !hasKey
    val targetUnitChar = if (lengthUnit == LengthUnit.SENTENCES) "句" else if (language == Language.ZH) "字" else "词"
    val confirmText = buildString {
        append(language.label).append(" · ")
        append(
            if (selectedLibs.isNotEmpty()) {
                "字库「${selectedLibs.joinToString("、") { it.name }}」共 ${selectedLibs.sumOf { it.entryCount }} ${language.unit}"
            } else {
                "未选择字库"
            },
        )
        append(" · ").append(genType.label)
        append(" · 约 ${targetText.ifBlank { "?" }} $targetUnitChar")
        append(" · ")
        append(if (!allowOut || ratioPercent < 1f) "完全使用字库" else "字库外目标 ≤ ${ratioPercent.toInt()}%")
        if (language == Language.EN && allowOut && ratioPercent >= 1f) {
            append(" · 音标").append(ipaAccent.label)
        }
        val styled = selectedLibs.filter { lib ->
            colorByLib[lib.id] != null || annotateByLib[lib.id] == true
        }
        if (styled.isNotEmpty()) {
            append(" · 自定义样式 ").append(styled.size).append(" 个字库")
        }
    }
    val disabledHint = when {
        canGenerate || generating -> null
        libsForLanguage.isEmpty() -> "请先返回首页新建字库并添加内容。"
        selectedLibs.isEmpty() -> "请先选择至少一个字库（可多选）。"
        else -> "所选字库中有空字库，请先添加内容或取消选择。"
    }

    // ---------- 可复用的分区 ----------

    @Composable
    fun AiBanner() {
        if (needAiConfig) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "还没有配置 AI 接口（Base URL / API Key / 模型名）",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenSettings) { Text("去设置") }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    @Composable
    fun LanguageAndLibrary() {
        SectionLabel("语言")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Language.entries.forEach { l ->
                SelectChip(
                    text = l.label,
                    selected = language == l,
                    onClick = { switchLanguage(l) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionLabel("字库（可多选，共同生成）")
        if (libsForLanguage.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "还没有${language.label}字库。请先新建字库并添加内容，再回来生成。",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onBack) { Text("返回首页去新建字库") }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                libsForLanguage.forEach { lib ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SelectChip(
                            text = (if (lib.id in selectedIds) "✓ " else "") +
                                "${lib.name}（${lib.entryCount} ${lib.language.unit}）",
                            selected = lib.id in selectedIds,
                            onClick = { toggleLibrary(lib.id) },
                        )
                        if (lib.isActive) {
                            Spacer(Modifier.width(6.dp))
                            Text("当前", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Text(
                text = "可多选同语言的多个字库，生成时合并为一个允许字库。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            selectedLibs.filter { it.entryCount == 0 }.forEach { emptyLib ->
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "字库「${emptyLib.name}」还是空的，先添加内容才能生成。",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            lineHeight = 19.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = { onOpenLibrary(emptyLib.id) }) {
                            Text("去添加内容")
                        }
                    }
                }
            }
            if (selectedLibs.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                SectionLabel(
                    if (language == Language.ZH) "所选字库样式（字体颜色 / 是否标注拼音）"
                    else "所选字库样式（字体颜色 / 是否标注音标）",
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    selectedLibs.forEach { lib ->
                        LibraryStyleRow(
                            name = lib.name,
                            countText = "${lib.entryCount} ${lib.language.unit}",
                            colorArgb = colorByLib[lib.id],
                            annotate = annotateByLib[lib.id] == true,
                            annotateLabel = if (language == Language.ZH) "标注拼音" else "标注音标",
                            onColor = { c -> colorByLib = colorByLib + (lib.id to c) },
                            onAnnotate = { a -> annotateByLib = annotateByLib + (lib.id to a) },
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun TypeAndLength() {
        Spacer(Modifier.height(10.dp))
        SectionLabel("生成类型")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GenType.entries.forEach { t ->
                SelectChip(
                    text = t.label,
                    selected = genType == t,
                    onClick = { switchGenType(t) },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        SectionLabel("篇幅")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            unitOptions(language).forEach { u ->
                SelectChip(
                    text = unitLabel(language, u),
                    selected = lengthUnit == u,
                    enabled = genType != GenType.SENTENCE,
                    fontSize = 13.sp,
                    onClick = { resetLength(language, u) },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (genType != GenType.SENTENCE) {
                val presets = presetValues(language, lengthUnit)
                PRESET_LABELS.forEachIndexed { i, label ->
                    SelectChip(
                        text = "$label ${presets[i]}",
                        selected = targetText == presets[i].toString(),
                        fontSize = 13.sp,
                        onClick = { targetText = presets[i].toString(); precheckError = null },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = targetText,
                onValueChange = { input -> targetText = input.filter { it.isDigit() }.take(3); precheckError = null },
                modifier = Modifier.width(120.dp),
                label = { Text(if (genType == GenType.SENTENCE) "句子数" else unitLabel(language, lengthUnit), fontSize = 13.sp) },
                singleLine = true,
                enabled = genType != GenType.SENTENCE,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = if (genType == GenType.SENTENCE) "单句固定为 1 句"
                else "允许 ±15% 浮动；约 ${targetText.ifBlank { "?" }} $targetUnitChar",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    fun AllowOutAndAccent() {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("允许字库外内容", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    text = if (allowOut) "字库外内容的目标占比，越少越好" else "完全使用字库内容（100% 字库内）",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = allowOut, onCheckedChange = { allowOut = it; precheckError = null })
        }
        AnimatedVisibility(
            visible = allowOut,
            enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium, easing = Motion.EnterEase)),
            exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium, easing = Motion.ExitEase)),
        ) {
            Column {
                Text(
                    text = "目标占比：${ratioPercent.toInt()}%" + if (ratioPercent < 1f) "（0% 等同完全使用字库）" else "",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = ratioPercent,
                    onValueChange = { ratioPercent = it },
                    valueRange = 0f..30f,
                    steps = 29,
                )
                Text(
                    text = "按实际生成结果计算：字库外汉字数 ÷ 正文汉字总数（英文：字库外单词数 ÷ 正文单词总数，功能词与标点不计）。标题不计入比例。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp,
                )
            }
        }

        if (language == Language.EN) {
            Spacer(Modifier.height(12.dp))
            SectionLabel("英文音标口音")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IpaAccent.entries.forEach { accent ->
                    SelectChip(
                        text = accent.label,
                        selected = ipaAccent == accent,
                        fontSize = 13.sp,
                        onClick = {
                            ipaAccent = accent
                            scope.launch { container.prefs.saveIpaAccent(accent) }
                        },
                    )
                }
            }
            Text(
                text = if (allowOut && ratioPercent >= 1f) {
                    "字库外英文单词上方将标注所选口音的 IPA；模型漏给时用内置常见词词典兜底。"
                } else {
                    "完全使用字库时没有字库外单词；如所选字库开启了「标注音标」，字库内单词也会按所选口音标注。"
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
        }
    }

    @Composable
    fun TopicAndConfirm() {
        Spacer(Modifier.height(12.dp))
        SectionLabel("主题或关键词（选填）")
        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it.take(40) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("如：春天、小动物、上学路上", fontSize = 14.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(14.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("生成前确认", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = confirmText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }

    @Composable
    fun GenerateFooter() {
        disabledHint?.let {
            Spacer(Modifier.height(10.dp))
            Text(
                text = it,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 19.sp,
            )
        }
        AnimatedVisibility(
            visible = precheckError != null,
            enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium)),
            exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium)),
        ) {
            precheckError?.let {
                Text(
                    text = it,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.error,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        ReaderButton(
            onClick = { startGenerate() },
            enabled = canGenerate,
            modifier = Modifier.fillMaxWidth(),
            height = 52.dp,
            shape = RoundedCornerShape(14.dp),
        ) {
            AnimatedContent(
                targetState = generating,
                transitionSpec = {
                    (fadeIn(tween(Motion.Fast)) togetherWith fadeOut(tween(Motion.Fast)))
                },
                label = "generateButton",
            ) { isGenerating ->
                if (isGenerating) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("生成中…（校验不通过会自动重试）", fontSize = 15.sp)
                    }
                } else {
                    Text("生成", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    // ---------- 页面骨架 ----------

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("生成阅读", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { BackButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (wide) {
            // 横屏双栏（平板 / 宽屏）：左侧选语言、字库、类型与篇幅；右侧设比例、口音、主题、确认与生成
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
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(leftScroll),
                ) {
                    Spacer(Modifier.height(4.dp))
                    AiBanner()
                    LanguageAndLibrary()
                    TypeAndLength()
                    Spacer(Modifier.height(28.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rightScroll),
                ) {
                    Spacer(Modifier.height(4.dp))
                    AllowOutAndAccent()
                    TopicAndConfirm()
                    GenerateFooter()
                    Spacer(Modifier.height(28.dp))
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
                        .verticalScroll(leftScroll)
                        .padding(horizontal = 16.dp),
                ) {
                    AiBanner()
                    LanguageAndLibrary()
                    TypeAndLength()
                    AllowOutAndAccent()
                    TopicAndConfirm()
                    GenerateFooter()
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

/** 单个已选字库的样式设置：字体颜色（默认 / 预设色板）与是否标注拼音（英文为音标）。 */
@Composable
private fun LibraryStyleRow(
    name: String,
    countText: String,
    colorArgb: Int?,
    annotate: Boolean,
    annotateLabel: String,
    onColor: (Int?) -> Unit,
    onAnnotate: (Boolean) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "$name（$countText）",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(annotateLabel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Switch(
                    checked = annotate,
                    onCheckedChange = onAnnotate,
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "颜色",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectChip(
                        text = "默认",
                        selected = colorArgb == null,
                        fontSize = 12.sp,
                        onClick = { onColor(null) },
                    )
                    LIBRARY_COLOR_PRESETS.forEach { (label, argb) ->
                        ColorSwatch(
                            label = label,
                            argb = argb,
                            selected = colorArgb == argb,
                            onClick = { onColor(argb) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSwatch(label: String, argb: Int, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val scale = rememberPressScale(interaction, pressedScale = 0.86f)
    Box(
        modifier = Modifier
            .size(28.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(Color(argb))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = CircleShape,
            )
            .semantics { contentDescription = label }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    )
}
