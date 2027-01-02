package com.kidsreader.app.ui.character

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kidsreader.app.R
import com.kidsreader.app.core.text.PinyinProvider
import com.kidsreader.app.core.tts.TtsLanguage
import com.kidsreader.app.core.tts.TtsPlayer
import com.kidsreader.app.ui.components.ReaderButton

/**
 * 内置楷体字型：霞鹜文楷 GB（LXGW WenKai GB Lite Regular，整包 ttf，SIL OFL 1.1 授权）。
 *
 * 说明：Compose 的 [FontFamily] 只接受 Font 列表，无法显式追加 [FontFamily.Default]；
 * 自定义字型未收录的字符由 Android 文本引擎自动回退到系统字体，不会出现豆腐块。
 * 不使用字体自带 IVS/拼音字形，拼音统一由 [PinyinProvider] 生成后单独排版。
 */
val WenKaiGb: FontFamily = FontFamily(
    Font(R.font.wenkai_gb, FontWeight.Normal),
)

/** 朱红田字格线色。 */
val TianZiGeRed: Color = Color(0xFFD0454C)

/**
 * 田字格 + 居中楷体大字。
 *
 * 结构：外层固定正方形 [Box]；底层 [Canvas] 自绘朱红外框（实线 2dp）与横/竖中线虚线（1dp）；
 * 上层 [Text] 使用 [WenKaiGb] 楷体，字号约为格子边长的 0.6 倍，单行居中叠放。
 *
 * @param char 要展示的单个汉字。
 * @param size 田字格边长（默认 120dp）。
 */
@Composable
fun TianZiGe(
    char: String,
    size: Dp = 120.dp,
    modifier: Modifier = Modifier,
    fontFamily: FontFamily = WenKaiGb,
    gridColor: Color = TianZiGeRed,
) {
    val density = LocalDensity.current
    // 用像素换算成 sp，保证不同字体缩放下大字都约占格子边长的 60%，且不会溢出田字格
    val fontSize = with(density) { (size.toPx() * 0.6f).toSp() }
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val dashPx = 1.dp.toPx()
            val half = strokePx / 2f
            // 外框：朱红实线 2dp（向内缩半个线宽，避免被裁掉）
            drawRect(
                color = gridColor,
                topLeft = Offset(half, half),
                size = Size(this.size.width - strokePx, this.size.height - strokePx),
                style = Stroke(width = strokePx),
            )
            // 横、竖中线：朱红虚线 1dp
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            val midX = this.size.width / 2f
            val midY = this.size.height / 2f
            val lineColor = gridColor
            drawLine(
                color = lineColor,
                start = Offset(half, midY),
                end = Offset(this.size.width - half, midY),
                strokeWidth = dashPx,
                pathEffect = dashEffect,
            )
            drawLine(
                color = lineColor,
                start = Offset(midX, half),
                end = Offset(midX, this.size.height - half),
                strokeWidth = dashPx,
                pathEffect = dashEffect,
            )
        }
        Text(
            text = char,
            fontFamily = fontFamily,
            fontSize = fontSize,
            fontWeight = FontWeight.Normal,
            color = Color(0xFF2B2B2B),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 点击汉字后弹出的组词卡片：
 * 纵向居中排列 = 顶部拼音（20sp，#666，高 24dp）→ 田字格楷体大字（120dp）→ 组词（16sp，#333，行高 22sp，词间两空格）
 * → 底部「朗读」按钮（只朗读这个汉字，不朗读组词）。
 *
 * 点击卡片外部空白或按返回键关闭；卡片内容区吞掉点击事件防止误关。
 * 卡片退场时释放系统 TTS 引擎；引擎缺失或朗读失败通过 Toast 提示。
 */
@Composable
fun TianZiGeCard(
    char: String,
    pinyin: String?,
    words: List<String>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val speaker = remember(context) { TtsPlayer(context) }
    val ttsError by speaker.errorMessage.collectAsState()
    LaunchedEffect(ttsError) {
        val msg = ttsError ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        speaker.clearError()
    }
    DisposableEffect(speaker) {
        onDispose { speaker.shutdown() }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    // 点击卡片外的空白 / 遮罩区域关闭
                    detectTapGestures(onTap = { onDismiss() })
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 36.dp)
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .pointerInput(Unit) {
                        // 内容区消费点击，避免点卡片本身误触发外部关闭
                        detectTapGestures(onTap = {}, onLongPress = {})
                    }
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = pinyin.orEmpty(),
                    fontSize = 20.sp,
                    color = Color(0xFF666666),
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.height(24.dp),
                )
                TianZiGe(char = char, size = 120.dp)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (words.isEmpty()) "暂无组词" else words.joinToString("  "),
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = if (words.isEmpty()) Color(0xFF999999) else Color(0xFF333333),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                ReaderButton(
                    onClick = { speaker.play(char, TtsLanguage.ZH) },
                    height = 40.dp,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text("朗读", fontSize = 15.sp)
                }
            }
        }
    }
}

/**
 * 为单个汉字弹出 [TianZiGeCard]（由调用方维护选中状态，如字库页点字块、阅读页点字库外文字等）：
 * - 首次弹出时在后台（[WordProvider.loadLocal] 内部切到 IO）加载一次本地组词词库并缓存；
 * - 拼音走 [PinyinProvider]，组词按「AI 回传优先 + 本地词库兜底，去重取前 6 个」。
 *
 * @param annotationJson 可选：携带 AI 回传组词的标注 JSON（`words` 字段由 [WordProvider.parseAiWords] 解析）；
 *                       当前生成链路没有该字段时传 null，仅使用本地完整词库。
 * @param pinyinProvider 拼音数据源（与正文标注一致）。
 */
@Composable
fun CharacterCardForChar(
    char: String,
    annotationJson: String? = null,
    pinyinProvider: PinyinProvider = remember { PinyinProvider() },
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var localLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        WordProvider.loadLocal(context.applicationContext)
        localLoaded = true
    }

    val pinyin = remember(char, pinyinProvider) {
        pinyinProvider.resolve(char).readingAt(0)?.takeIf { it.isNotBlank() }
    }
    val words = remember(char, localLoaded, annotationJson) {
        WordProvider.wordsFor(
            char = char,
            aiWords = WordProvider.parseAiWords(annotationJson, char),
        )
    }
    TianZiGeCard(
        char = char,
        pinyin = pinyin,
        words = words,
        onDismiss = onDismiss,
    )
}

/**
 * 田字格卡片宿主：
 * - 管理当前选中的汉字 [selected]（点击正文汉字时由内容回调传入）；
 * - 进入时在后台（[WordProvider.loadLocal] 内部切到 IO）加载一次本地组词词库；
 * - 选中汉字后弹出 [TianZiGeCard]：拼音走 [PinyinProvider]，组词按
 *   「AI 回传优先 + 本地词库兜底，去重取前 6 个」。
 *
 * @param annotationJson 可选：携带 AI 回传组词的标注 JSON（`words` 字段由 [WordProvider.parseAiWords] 解析）；
 *                       当前生成链路没有该字段时传 null，仅使用本地完整词库。
 * @param pinyinProvider 与正文标注一致的拼音数据源。
 * @param content 内容区，回调参数为「点击了某个中文单字」。
 */
@Composable
fun RememberCharacterCardHost(
    annotationJson: String? = null,
    pinyinProvider: PinyinProvider = remember { PinyinProvider() },
    content: @Composable (onCharacterClick: (String) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        WordProvider.loadLocal(context.applicationContext)
    }

    val onCharacterClick: (String) -> Unit = remember {
        { ch -> if (ch.isNotEmpty()) selected = ch }
    }

    content(onCharacterClick)

    val ch = selected
    if (ch != null) {
        CharacterCardForChar(
            char = ch,
            annotationJson = annotationJson,
            pinyinProvider = pinyinProvider,
            onDismiss = { selected = null },
        )
    }
}
