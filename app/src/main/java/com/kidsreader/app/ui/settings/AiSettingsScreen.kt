package com.kidsreader.app.ui.settings

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kidsreader.app.AppContainer
import com.kidsreader.app.ai.AiConfig
import com.kidsreader.app.ai.AiException
import com.kidsreader.app.ai.AiWire
import com.kidsreader.app.ui.components.AdaptiveContent
import com.kidsreader.app.ui.components.BackButton
import com.kidsreader.app.ui.components.ReaderButton
import com.kidsreader.app.ui.components.ReaderOutlinedButton
import com.kidsreader.app.ui.components.SelectChip
import com.kidsreader.app.ui.components.layoutFade
import com.kidsreader.app.ui.components.rememberLayoutFade
import com.kidsreader.app.ui.components.rememberWindowSize
import com.kidsreader.app.ui.theme.Motion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class ProviderPreset(val name: String, val baseUrl: String, val model: String)

private val PRESETS = listOf(
    ProviderPreset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-flash"),
    ProviderPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    ProviderPreset("通义千问", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
    ProviderPreset("MiniMax", "https://api.minimax.cn/v1", "MiniMax-M4"),
    ProviderPreset("智谱开放平台", "https://open.bigmodel.cn/api/paas/v4", "glm-4.7-flash"),
    ProviderPreset("Kimi", "https://api.moonshot.cn/v1", "kimi-k3.1-pro"),
    ProviderPreset("自定义", "", ""),
)

private data class TestStatus(val ok: Boolean, val text: String)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val prefs = container.prefs
    val secure = container.secureKeyStore
    val client = container.aiClient
    val scope = rememberCoroutineScope()
    val window = rememberWindowSize()
    val wide = window.isWideLayout
    val layoutFade = rememberLayoutFade(wide)

    var selectedPreset by remember { mutableStateOf<String?>(null) }
    var baseUrl by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var temperature by remember { mutableFloatStateOf(0.8f) }
    var apiKeyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var keyMasked by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<TestStatus?>(null) }

    LaunchedEffect(Unit) {
        val cfg = prefs.aiConfig.first()
        baseUrl = cfg.baseUrl
        model = cfg.model
        temperature = cfg.temperature.toFloat()
        keyMasked = secure.masked()
        selectedPreset = PRESETS.firstOrNull { it.baseUrl.isNotEmpty() && it.baseUrl == cfg.baseUrl }?.name
    }

    fun currentConfig() = AiConfig(
        baseUrl = baseUrl.trim(),
        model = model.trim(),
        temperature = ((temperature * 10).roundToInt() / 10.0),
    )

    fun validate(): String? = when {
        baseUrl.isBlank() -> "请填写 Base URL"
        !AiWire.isValidBaseUrl(baseUrl) -> "Base URL 需要以 http:// 或 https:// 开头，例如 https://api.openai.com/v1"
        model.isBlank() -> "请填写模型名"
        apiKeyInput.isBlank() && !secure.hasKey() -> "请填写 API Key"
        else -> null
    }

    fun save() {
        val err = validate()
        if (err != null) {
            saveMessage = err
            return
        }
        scope.launch {
            try {
                if (apiKeyInput.isNotBlank()) {
                    secure.save(apiKeyInput)
                    apiKeyInput = ""
                    keyMasked = secure.masked()
                }
                prefs.saveAiConfig(currentConfig())
                saveMessage = "已保存 ✓"
                status = null
            } catch (e: Exception) {
                saveMessage = "保存失败：${e.message ?: "未知错误"}，请重试。"
            }
        }
    }

    fun testConnection() {
        val err = validate()
        if (err != null) {
            status = TestStatus(false, err)
            return
        }
        val key = apiKeyInput.ifBlank { secure.load().orEmpty() }
        testing = true
        status = null
        scope.launch {
            val started = SystemClock.elapsedRealtime()
            try {
                val reply = client.testConnection(currentConfig(), key)
                val ms = SystemClock.elapsedRealtime() - started
                status = TestStatus(true, "连接成功（${ms} ms）\n模型回复：${reply.take(80)}")
            } catch (e: AiException) {
                val hint = if (e.error.retryable) "\n可修改后重试。" else ""
                status = TestStatus(false, e.error.message + hint)
            } catch (e: Exception) {
                status = TestStatus(false, "测试连接失败：${e.message ?: "未知错误"}\n请检查 Base URL 与网络后重试。")
            } finally {
                testing = false
            }
        }
    }

    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"
    }

    @Composable
    fun FormSection() {
        Text("服务商", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PRESETS.forEach { preset ->
                SelectChip(
                    text = preset.name,
                    selected = selectedPreset == preset.name,
                    fontSize = 13.sp,
                    onClick = {
                        selectedPreset = preset.name
                        if (preset.baseUrl.isNotEmpty()) {
                            baseUrl = preset.baseUrl
                            model = preset.model
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; saveMessage = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1", fontSize = 14.sp) },
            supportingText = { Text("填到接口根路径为止（如 …/v1；智谱为 …/api/paas/v4）；只填域名会自动补 /v1/chat/completions") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = apiKeyInput,
            onValueChange = { apiKeyInput = it; saveMessage = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") },
            placeholder = { Text(keyMasked ?: "sk-…", fontSize = 14.sp) },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "隐藏" else "显示", fontSize = 13.sp)
                }
            },
            supportingText = {
                Text(
                    if (keyMasked != null) "已保存：$keyMasked（留空则保持不变）"
                    else "仅保存在本机，使用 Android Keystore 加密",
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = model,
            onValueChange = { model = it; saveMessage = null },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("模型名") },
            placeholder = { Text("如 deepseek-flash / MiniMax-M4 / glm-4.7-flash / kimi-k3.1-pro", fontSize = 14.sp) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(14.dp))
        Text(
            text = "温度：${"%.1f".format(((temperature * 10).roundToInt() / 10.0))}（越低越稳定，越高越有变化）",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = temperature,
            onValueChange = { temperature = it },
            valueRange = 0f..1.5f,
            steps = 14,
        )

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReaderButton(
                onClick = { save() },
                enabled = !testing,
                modifier = Modifier.weight(1f),
                height = 50.dp,
                shape = RoundedCornerShape(14.dp),
            ) { Text("保存", fontWeight = FontWeight.Medium) }
            ReaderOutlinedButton(
                onClick = { testConnection() },
                enabled = !testing,
                modifier = Modifier.weight(1f),
                height = 50.dp,
                shape = RoundedCornerShape(14.dp),
            ) { Text(if (testing) "测试中…" else "测试连接") }
        }

        AnimatedVisibility(
            visible = saveMessage != null,
            enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium)),
            exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium)),
        ) {
            saveMessage?.let { msg ->
                Text(
                    text = msg,
                    fontSize = 14.sp,
                    color = if (msg.startsWith("已保存")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = status != null,
            enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium)),
            exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium)),
        ) {
            status?.let { s ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (s.ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                ) {
                    Text(
                        text = s.text,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = if (s.ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
    }

    @Composable
    fun InfoSection() {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("说明", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "• API Key 用 Android Keystore 加密后保存在本机，不写入日志、不随系统备份导出。\n" +
                        "• 请求只会发送到你填写的 Base URL；除模拟器本地联调外，仅允许 HTTPS。\n" +
                        "• 「测试连接」会用当前填写的内容（无需先保存）发一条极短消息，验证地址、Key 和模型名。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("关于与隐私", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "小字库 · 版本 $versionName\n" +
                        "• 不收集任何儿童个人信息：没有账号、云同步、广告或统计 SDK。\n" +
                        "• 字库、阅读历史、阅读偏好只保存在本机；导出文件写入本机「下载/小字库」。\n" +
                        "• 仅申请「网络访问」权限，只用于调用你自己配置的 AI 接口；不读取通讯录、位置、相册等。\n" +
                        "• 本应用楷体字型使用霞鹜文楷 GB，依 SIL OFL 1.1 授权。\n" +
                        "• 清理应用数据或在系统设置中卸载即可彻底删除本机数据。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("AI 设置", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { BackButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        if (wide) {
            // 横屏双栏：左侧配置表单，右侧说明与隐私信息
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
                        .verticalScroll(rememberScrollState()),
                ) {
                    Spacer(Modifier.height(4.dp))
                    FormSection()
                    Spacer(Modifier.height(28.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                ) {
                    Spacer(Modifier.height(4.dp))
                    InfoSection()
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
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    Spacer(Modifier.height(4.dp))
                    FormSection()
                    Spacer(Modifier.height(20.dp))
                    InfoSection()
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}
