# 儿童自定义字库阅读生成 App —— 技术方案（V1 评审稿）

状态：**待评审，未动工**。本文件是实现前的完整落地方案，确认后按里程碑执行。

---

## 0. 一句话概述

一款 Kotlin + Jetpack Compose 的 Android 离线优先应用：本地管理中/英文字库 → 把「字库内容、目标篇幅、字库外内容比例、主题」编译成一份强约束 Prompt → 调用用户在设置页填写的 OpenAI 兼容云端接口 → 客户端用确定性校验器复核结果（字库外比例、篇幅、禁词、逐字对齐）→ 不合格则带着具体失败原因重试 → 渲染为「正文 + 拼音/音标逐字对齐」阅读页，可导出 PDF/图片。

---

## 1. 需求 → 实现要点对照表

<table class="mica-table"><tbody><tr><th>PRD 条款</th><th>实现方式</th><th>验收抓手</th></tr><tr><td>字库增删改查、切换、多字库</td><td>Room + LibraryEntity/EntryEntity，Kotlin Flow 驱动</td><td>V1-AC-1</td></tr><tr><td>中文字库（手动/粘贴/导入文件）</td><td>单字为条目；导入支持 .txt/.csv/.docx?（V1 只做 txt/csv/md，docx 放 V1.1）</td><td>V1-AC-1</td></tr><tr><td>英文字库（单词单位）</td><td>小写归一化存储，保留原形显示</td><td>V1-AC-1</td></tr><tr><td>去重</td><td>归一化后唯一索引</td><td>—</td></tr><tr><td>本地保存</td><td>Room + DataStore</td><td>V1-AC-1</td></tr><tr><td>严格字库模式</td><td>Prompt 硬约束 + 客户端校验器</td><td>V1-AC-2</td></tr><tr><td>字库外比例（滑块 0–30%，默认 5%）</td><td>比例进 Prompt，实际比例由客户端统计，不信任模型自报</td><td>V1-AC-4</td></tr><tr><td>允许模式下拼音/音标</td><td>渲染层 + 本地词典兜底，AI 也会回传读音做交叉校验</td><td>V1-AC-5/6</td></tr><tr><td>篇幅（字数/句数/单词数）</td><td>Prompt 指定 + 客户端统计，允许 ±15% 浮动</td><td>V1-AC-7</td></tr><tr><td>字号/行高/字距/段距/边距/阅读模式</td><td>全部本地排版参数，实时预览</td><td>V1-AC-7</td></tr><tr><td>重新生成/复制/保存记录/导出 PDF、图片</td><td>结果页操作条；PdfDocument 自绘 + View→Bitmap</td><td>V1-AC-8</td></tr><tr><td>导出保留拼音与对齐</td><td>导出与屏幕渲染共用同一套排版引擎</td><td>V1-AC-6</td></tr><tr><td>禁黄赌毒暴恐、不适龄</td><td>系统 Prompt + 禁词表校验 + 关键词命中即重试</td><td>V1-AC-8</td></tr><tr><td>不收集儿童个人信息</td><td>App 不申请任何个人身份权限；主题输入只做本地使用，不上传姓名/学校字段</td><td>非功能项</td></tr><tr><td>空字库/内容不足提示</td><td>生成前预检 + 生成后校验失败提示</td><td>V1-AC-8</td></tr><tr><td>服务端代理、不暴露 Key</td><td>见 §7「AI 接入模式」的两种实现，A 模式为默认</td><td>V1-AC-9</td></tr></tbody></table>

---

## 2. 技术选型

<table class="mica-table"><tbody><tr><th>项</th><th>选择</th><th>理由</th></tr><tr><td>语言</td><td>Kotlin 2.2.20+（AGP 9 内置 Kotlin 机制）</td><td>见 §2.1 版本矩阵</td></tr><tr><td>UI</td><td>Jetpack Compose + Material 3</td><td>排版/主题/护眼模式实现成本低</td></tr><tr><td>架构</td><td>单 Activity + MVVM + Repository + UDF(单向数据流)</td><td>规模适中，避免过度设计</td></tr><tr><td>异步</td><td>Kotlin Coroutines + Flow</td><td></td></tr><tr><td>网络</td><td>OkHttp + kotlinx.serialization</td><td>OpenAI 兼容接口只需一次手写</td></tr><tr><td>本地库</td><td>手写 SQLiteOpenHelper（M1/M5 落地）：library / entry / history（DB v2，onUpgrade 保留旧字库），对外暴露 LibraryRepository / HistoryRepository</td><td>避开 Room/KSP 与 AGP 9 内置 Kotlin 的耦合（见 §9 M1 落地调整）</td></tr><tr><td>轻量配置</td><td>DataStore Preferences</td><td>阅读偏好、当前字库、生成参数</td></tr><tr><td>密钥存储</td><td>手写 SecureKeyStore：Android Keystore 生成 AES-256-GCM 密钥（不可导出），密文+IV 存 SharedPreferences</td><td>与 EncryptedSharedPreferences 同等安全且不引入已弃用的 security-crypto 依赖；allowBackup=false 不随备份导出</td></tr><tr><td>网络与安全</td><td>OkHttp 5 + kotlinx.serialization；network<span data-mica-raw-punctuation="true">_</span>security<span data-mica-raw-punctuation="true">_</span>config 默认禁止明文 HTTP，仅放行 10.0.2.2 / 127.0.0.1 / localhost 供模拟器联调</td><td>Key 不会经明文 HTTP 发出</td></tr><tr><td>依赖注入</td><td>手动 ServiceLocator（Koin 可选）</td><td>减少 V1 复杂度</td></tr><tr><td>拼音</td><td>M4 落地：Android 内置 ICU Han-Latin 按连续汉字上下文转写 + 内置多音字/轻声词表（PinyinPhrases，最长匹配）优先 + 模型 readings 兜底/交叉校验</td><td>无需新增依赖；多音字结合语境，词表修正高频错误</td></tr><tr><td>音标</td><td>M4 落地：模型返回 IPA 为主（Prompt 按所选美/英口音要求）+ 内置常见词美/英双口音词典（IpaDictionary，173 词）兜底；缺失时不猜测不显示</td><td>美/英音标均可控，离线兜底常见词</td></tr><tr><td>PDF</td><td>M5 落地：PdfExporter（Android PdfDocument 自绘，A4 595×842pt，PaintLayoutMeasurer 复用 AnnotatedLayoutEngine 排版结果，ExportPaginator 整行分页、页脚「第 x / N 页」）</td><td>可控、与屏幕同一排版坐标，标注对齐不漂移</td></tr><tr><td>图片</td><td>M5 落地：ImageExporter 直接绘制到 Bitmap（宽 1080px 单张长图，超长自动降密度，超过 10000px 明确报错引导用 PDF，不截屏不截断）</td><td>不截屏，保证清晰</td></tr><tr><td>打印</td><td>M5 落地：PrintHelper 复用 PdfExporter.exportBytes 生成 PDF 交给系统 PrintManager（A4，固定浅色白底省墨；当前主题/字号设置对 PDF/图片生效）</td><td>与 PDF 导出同一分页与绘制逻辑</td></tr><tr><td>导出文件</td><td>ExportStore 经 MediaStore 写入 Download/小字库/小字库<span data-mica-raw-punctuation="true">_&lt;</span>标题<span data-mica-raw-punctuation="true">&gt;_&lt;</span>时间戳<span data-mica-raw-punctuation="true">&gt;</span>.<span data-mica-raw-punctuation="true">&lt;</span>ext<span data-mica-raw-punctuation="true">&gt;</span>（API 29+ 无需存储权限；旧系统写应用外部文档目录）</td><td>无需申请存储权限，文件名可读</td></tr><tr><td>安全过滤</td><td>M6 落地：SafetyFilter 中文子串匹配（50+ 词）+ 英文词元匹配（70+ 词），覆盖暴力/恐怖/色情/毒品烟酒赌博/歧视霸凌/自伤；校验器命中即判不通过并回灌重试（不静默放过）</td><td>模型之外的第二道适龄防线</td></tr><tr><td>隐私</td><td>仅 INTERNET 权限；allowBackup=false；无账号/云同步/广告/统计 SDK；源码无任何日志输出；设置页内置「关于与隐私」说明并显示版本</td><td>不收集儿童个人信息</td></tr><tr><td>图标与应用名</td><td>M6 落地：自适应图标 mipmap-anydpi-v26/ic<span data-mica-raw-punctuation="true">_</span>launcher(<span data-mica-raw-punctuation="true">_</span>round)（绿底 + 奶油色打开的书 + 太阳 + 红书签，含 monochrome），应用名「小字库」，版本 1.0.0</td><td>儿童友好、可交付安装包</td></tr><tr><td>release 签名</td><td>app/build.gradle.kts 读取根目录 keystore.properties（storeFile/storePassword/keyAlias/keyPassword，口令不入脚本）配置 signingConfigs.release；密钥 kidsreader-release.jks（PKCS12，RSA 2048，别名 kidsreader，有效期 10000 天）；文件缺失时退回未签名输出，assembleDebug 不受影响</td><td>assembleRelease 直接产出可安装正式包</td></tr><tr><td>朗读（TTS）</td><td>M7 落地：系统 TextToSpeech 封装 core/tts/TtsPlayer.kt + 纯 Kotlin 分段器 TtsSegmenter.kt：按语言分块、逐块 setLanguage(Locale.CHINA/Locale.US) 朗读，UtteranceProgressListener.onRangeStart 回传高亮区间（不估算进度），不接云 TTS、不新增权限、无正文日志；暂停=stop+记住高亮起点，继续/调速从该偏移重读；语速与音调 0.5~2.0 写入 DataStore；引擎或语音数据缺失提示「请在系统设置中安装语音数据」</td><td>系统朗读 + 逐字高亮，离线可用</td></tr><tr><td>测试</td><td>JUnit + kotlinx-coroutines-test + Turbine + Paparazzi(可选)</td><td>校验器与排版引擎是核心，必须有单测</td></tr></tbody></table>

Gradle / AGP / JDK 版本矩阵（**基于本机实测与官方兼容表确定**，见 §2.1）：

<table class="mica-table"><tbody><tr><th>组件</th><th>版本</th><th>依据</th></tr><tr><td>Android Gradle Plugin</td><td>9.5.3（9.5.x 最新稳定补丁）</td><td>官方兼容表：AGP 9.5 支持最高 API 37</td></tr><tr><td>Gradle</td><td>9.6.0</td><td>AGP 9.5 要求的最低与默认 Gradle 版本</td></tr><tr><td>SDK Build-Tools</td><td>36.0.0（本机已装）</td><td>AGP 9.5 默认值</td></tr><tr><td>compileSdk / targetSdk</td><td>37（platform android-37.0，API 37.0，Android 17）</td><td>本机已装平台</td></tr><tr><td>minSdk</td><td>26</td><td>满足 Keystore/EncryptedSharedPreferences 与现代 API</td></tr><tr><td>Kotlin</td><td>2.2.20+（AGP 9 内置 Kotlin，KGP ≥ 2.2.10）</td><td>AGP 9.6+ 拒绝 <span data-mica-raw-punctuation="true">&lt;</span> 2.2.10</td></tr><tr><td>Java 源/目标</td><td>11（AGP 9 默认）</td><td>避免依赖未安装的 JDK 17 toolchain</td></tr><tr><td>Gradle 运行时 JDK</td><td>Studio 自带 JBR 25.0.4</td><td>本机无独立 JDK 17；AGP 最低要求 17</td></tr></tbody></table>

---

## 2.1 本机开发环境实测（2026-12-19 核查）

<table class="mica-table"><tbody><tr><th>项</th><th>实际值</th><th>说明</th></tr><tr><td>Android Studio</td><td>A:\Android Studio，版本 2026.2.3（build AI-262.10968.63）</td><td>已是较新版本，与 AGP 9.5 匹配</td></tr><tr><td>自带 JBR</td><td>OpenJDK 25.0.4.1（A:\Android Studio\jbr）</td><td>用作 Gradle 运行时 JDK</td></tr><tr><td>系统独立 JDK</td><td>C:\Program Files\Java\jdk-25.0.5.0.3、jdk-27.0.1.0.3</td><td>无 JDK 17；不依赖它，AGP 默认 Java 11 目标即可</td></tr><tr><td>Android SDK</td><td>C:\Users\jxy<span data-mica-raw-punctuation="true">_</span>1\AppData\Local\Android\Sdk</td><td>Studio jdk.table.xml 已登记</td></tr><tr><td>Platform</td><td>android-37.0（Android 17，API 37.0，ext 22）</td><td>✅ 满足 AGP 9.5 最高 API 37</td></tr><tr><td>Build-Tools</td><td>36.0.0</td><td>✅ AGP 9.5 默认要求</td></tr><tr><td>Platform-Tools / adb</td><td>已安装（adb 启动正常，当前无设备连接）</td><td></td></tr><tr><td>Emulator + System Image</td><td>android-37.0 / google<span data-mica-raw-punctuation="true">_</span>apis<span data-mica-raw-punctuation="true">_</span>playstore / x86<span data-mica-raw-punctuation="true">_</span>64</td><td>✅ 可做真机模拟器验证</td></tr><tr><td>AVD</td><td>Medium<span data-mica-raw-punctuation="true">_</span>Phone<span data-mica-raw-punctuation="true">_</span>API<span data-mica-raw-punctuation="true">_</span>37.0</td><td>可直接用于联调</td></tr><tr><td>cmdline-tools</td><td>未安装（无 sdkmanager）</td><td>需装新 SDK 组件时用 Studio 的 SDK Manager，暂不需要</td></tr><tr><td>Gradle 发行版</td><td>未安装（<span data-mica-raw-punctuation="true">~</span>/.gradle 为空），工程用 Gradle Wrapper 拉取 9.6.0</td><td>首次构建需下载，网络已验证可达（Google Maven / Maven Central / services.gradle.org 均通）</td></tr><tr><td>Gradle 缓存</td><td>无</td><td>首次构建下载 AGP/Kotlin/Compose 依赖，耗时较长属正常</td></tr></tbody></table>

**M0 现场验证结果（2026-12-19，全部已定案）**：

1. **AGP 9 内置 Kotlin 与 Compose 插件接法：✅ 直接可用**。不 apply `org.jetbrains.kotlin.android`，只 apply `com.android.application` 9.5.3 + `org.jetbrains.kotlin.plugin.compose` **2.4.20**，Kotlin 编译由 AGP 内置机制完成，构建成功。无需退回经典组合。
2. **compileSdk 写法：✅ `compileSdk = 37`** 直接解析到本机 `android-37.0`，不需要 `compileSdkMinor`。但**踩到一个坑**：最新 Compose BOM `2026.12.00`（Compose 1.13.1）要求 `compileSdk ≥ 37.1`，本机只有 37.0 平台 → 失败。**定案：`composeBom = 2026.09.00`**（映射 Compose 1.12.1），与 37.0 平台兼容。若以后要升级 Compose 到 1.13+，需先用 Studio SDK Manager 装 `android-37.1` 平台。
3. **JDK 25 构建稳定性：✅ Debug 与 Release（含 lintVital）均通过**，无 `generateReleaseRFile` 警告。

**构建配置固化值**：`gradle.properties` 中 `org.gradle.java.home=A:/Android Studio/jbr`（本机 PATH 上的 Java 是 27，必须显式指向 JBR 25）；wrapper 的 `distributionUrl` 指向腾讯镜像（官方源本机实测仅 ~30KB/s，镜像 ~68MB/s）。换机器时这两项需按环境调整。

> 本节所有路径均为**本机实测值**，可直接用于 `local.properties`（`sdk.dir`）与 Gradle JVM 配置。

---

## 3. 目录结构

```
kids-font-reader/
├─ app/                       # 单模块，V1 不拆多模块
│  ├─ src/main/java/com/example/kidsreader/
│  │  ├─ core/
│  │  │  ├─ model/            # Library, LibraryEntry, ReadingPrefs, GenParams, GenResult...
│  │  │  ├─ text/
│  │  │  │  ├─ PinyinProvider.kt      # 词组级拼音
│  │  │  │  ├─ IpaProvider.kt          # 音标来源与英/美切换
│  │  │  │  ├─ WordTokenizer.kt        # 中英分词/切分
│  │  │  │  └─ Normalizer.kt           # 去重、全半角、大小写归一
│  │  │  └─ layout/
│  │  │     ├─ AnnotatedLayout.kt      # ★ 逐字/逐词排版引擎（屏幕与导出共用）
│  │  │     └─ AnnotatedLayoutEngine.kt
│  │  ├─ data/
│  │  │  ├─ db/  (AppDatabase, LibraryDao, EntryDao, HistoryDao)
│  │  │  ├─ prefs/ (ReadingPrefsDataStore, AiConfigStore)
│  │  │  └─ repo/ (LibraryRepository, HistoryRepository)
│  │  ├─ ai/
│  │  │  ├─ OpenAiClient.kt            # OkHttp + SSE/普通 JSON
│  │  │  ├─ AiModels.kt                # ProviderPreset(OpenAI/DeepSeek/Qwen/自定义)
│  │  │  ├─ PromptBuilder.kt           # ★ 把参数编译成约束 Prompt
│  │  │  ├─ GenRequest/GenResponse
│  │  │  └─ AiError.kt
│  │  ├─ domain/
│  │  │  ├─ GenerationValidator.kt     # ★ 字库外统计/比例/篇幅/禁词校验
│  │  │  ├─ RatioCounter.kt
│  │  │  ├─ SafetyFilter.kt
│  │  │  └─ RetryPolicy.kt             # 带失败原因反馈的重试
│  │  ├─ ui/
│  │  │  ├─ theme/ (ColorScheme 浅色/护眼/夜间, TypeScale)
│  │  │  ├─ nav/ (NavGraph)
│  │  │  ├─ library/ (LibraryListScreen, LibraryEditScreen)
│  │  │  ├─ generate/ (GenerateSetupScreen)
│  │  │  ├─ reader/ (ReaderScreen + AnnotatedLayout renderer)
│  │  │  ├─ history/ (HistoryScreen)
│  │  │  └─ settings/ (AiSettingsScreen, ReadingPrefsScreen)
│  │  └─ export/ (PdfExporter, ImageExporter, PrintHelper)
│  └─ src/test/  (校验器、比例统计、排版引擎、Prompt 快照测试)
```

---

## 4. 数据模型（Room）

```kotlin
@Entity(tableName = "library")
data class LibraryEntity(
  @PrimaryKey val id: String,            // UUID
  val name: String,
  val language: String,                  // "zh" | "en"
  val createdAt: Long, val updatedAt: Long,
  val isActive: Boolean
)

@Entity(tableName = "entry", primaryKeys = ["libraryId","norm"])
data class EntryEntity(
  val libraryId: String,
  val norm: String,                      // 归一化去重键：中文=字；英文=小写词
  val display: String,                   // 展示原形
  val sortIndex: Int
)
// 索引：libraryId；英文按 norm 查；中文按字精确查

@Entity(tableName = "history")
data class HistoryEntity(
  @PrimaryKey val id: String,
  val createdAt: Long,
  val language: String, val libraryId: String, val libraryName: String,
  val title: String?, val body: String,
  val annotationJson: String,            // 逐条目：原文 + 读音 + 是否字库外
  val paramsJson: String,                // 生成参数快照
  val actualChars: Int, val actualWords: Int, val actualSentences: Int,
  val outOfLibCount: Int, val outOfLibRatio: Double,
  val ratioTarget: Double?, val ratioMet: Boolean
)
```

DataStore 存：`当前字库 id`、`阅读偏好（字号/行高/字距/段距/边距/主题模式）`、`默认生成参数（比例、篇幅、类型）`、`英/美音标偏好`。

---

## 5. 生成链路（核心）

```
用户点「生成」
  ↓ 预检
字库非空？条目数≥下限？篇幅是否与字库规模匹配？（预估：正文汉字数 ≤ 字库字数×可复用上限）
  ↓ PromptBuilder
编译 Prompt（含字库清单、约束、输出 JSON Schema）
  ↓ OpenAiClient.chat
  ↓ 解析 JSON
  ↓ GenerationValidator 校验  ← 失败则把「失败原因列表」回灌 Prompt，最多重试 2 次
  ↓ GenResult（正文 + 字库外条目 + 读音 + 实际统计）
  ↓ 落库 History + 渲染
```

### 5.1 输出 JSON 契约（要求模型严格返回）

> **M3 落地调整**：原稿的 `annotations[{start,length}]` 字符偏移量对模型（尤其中文）出错率高，已简化为「正文纯文本 + 字库外条目→读音 的字典」。客户端校验只依赖 `title` 与 `body` 重新计算，`readings` 仅用于展示/后续标注排版；`OutputParser` 仍兼容 `paragraphs` 数组与 Markdown 代码块包裹。

```json
{
  "title": "小蚂蚁搬米粒",
  "body": "小蚂蚁在草地上搬米粒。\n另一段……",
  "readings": {"蚂": "mǎ", "粒": "lì"}
}
```

- `readings` 只需包含**字库外**条目：中文为带声调拼音（多音字按语境），英文为所选口音 IPA（如 `ˈæp.əl`，默认美式）；字库内条目不放进去。完全模式 / 0% 时固定为 `{}`。
- 英文 `readings` 的键统一按小写归一化后匹配。
- 客户端**自己**再算一遍字库外比例、篇幅、结尾与安全词，不使用模型自报的任何统计。

### 5.2 Prompt 约束要点（中文）

```
你是一位儿童阅读材料的编撰者。请严格遵守：
1. 只能使用【允许字库】中的汉字；标点、阿拉伯数字除外。
2. 句子必须语义完整通顺，适合 6-12 岁儿童；不得出现暴力、恐怖、色情、赌博、毒品、歧视等不良内容。
3. 不得用同义词替换绕过字库限制。
4. 目标篇幅：约 N 字 / N 句，允许 ±15% 浮动；在自然语义处结束，不得截断句子。
5. 字库外比例：≤ R%（若 R=0 则为零）。
6. 只输出 JSON，结构为 {...}。
允许字库：...
```
英文同构，额外给出：`功能词策略`（见 §6 待确认项）、大小写与词形规则（不得拆分单词/造词）。

### 5.3 校验器规则（客户端权威）

<table class="mica-table"><tbody><tr><th>校验项</th><th>中文</th><th>英文</th></tr><tr><td>字库外检测</td><td>逐字查库（忽略标点/空白/数字）</td><td>分词后小写查库</td></tr><tr><td>比例计算</td><td>字库外汉字数 ÷ 正文汉字总数（不含标点、数字）</td><td>字库外词数 ÷ 正文词总数（不含标点）</td></tr><tr><td>达标判定</td><td><span class="mica-inline-escape-source" data-mica-inline-escape="true">\|</span>实际 − 目标<span class="mica-inline-escape-source" data-mica-inline-escape="true">\|</span> ≤ max(1 个, 目标×20%)，完全模式要求 = 0</td><td>同左</td></tr><tr><td>篇幅</td><td>汉字数/句数在 ±15% 内</td><td>词数/句数在 ±15% 内</td></tr><tr><td>结尾完整</td><td>以 。！？.!? 结尾</td><td>同左</td></tr><tr><td>安全</td><td>禁词表 + 分类器式关键词</td><td>同左</td></tr><tr><td>越界处理</td><td>违反「不得用同义替换规避」时无法自动判定，靠 Prompt + 抽查</td><td>单词拆分/错拼：校验词形（已知词表 + Levenshtein 提示，但不自动判违规，仅提示）</td></tr></tbody></table>

失败原因以结构化列表回灌 Prompt（如：「上一版有 4 个字库外汉字超出目标：蚂、粒、搬…请减少至 ≤2」），这是提升一次通过率的关键手段。

### 5.4 已确认的统计口径（2026-12-19 拍板）

1. **比例只统计正文**：分母为正文汉字数 / 正文词数，标点、空白、数字全部排除。
2. **标题不计入比例**：标题单独统计并单独显示（例：「标题含 2 个字库外字」），但不影响正文比例与达标判定；完全模式下标题同样必须遵守字库约束。
3. **英文功能词白名单豁免**：`the / a / an / is / are / am / was / were / be / been / being / do / does / did / has / have / had / of / to / in / on / at / for / and / or / but / with / as / it / he / she / they / we / you / my / his / her / their / our / your / this / that / there / here` 等高频功能词在完全模式下允许使用，**不计入字库外比例**；其余实义词必须来自字库。白名单可在设置中查看（V1 只读）。
4. **AI 接入**：模式 A（本地直连 + Keystore 加密存 Key）为 V1 唯一实现路径，模式 B（后端代理）保留接口不实现。
5. **导出**：PDF + 图片 + 系统打印三者全部实现，且共用同一排版内核。

### 5.5 重试与兜底

- 最多 3 次调用（1 + 2 反馈重试），每次带上一轮失败原因。
- 仍不达标：**不静默修改条件**，展示「当前结果超出设定比例（实际 12% > 目标 5%）」+ 提供「按实际比例重新生成」「放宽到实际比例」「查看结果」三个入口。
- 网络/鉴权错误：分类提示（Key 错误 / 余额 / 超时 / 模型名不存在），提供重试与去设置页。

---

## 6. 排版引擎（拼音/音标对齐的实现核心）

**不使用 `InlineTextContent` / `BaselineShift` 的技巧做法**，改为自研两遍排版：

1. **分词成 Token**：中文 = 单字 token；英文 = 单词 token（含标点独立 token）。
2. **测量与断行**：用 Compose `TextMeasurer` 逐 token 测量宽度，按可用宽度逐行装箱；支持字间距、标点避头尾（简单规则：行首不出现 `，。！？；：`）。
3. **标注绘制**：每个 token 有 `(baseText, annotationText?)`；对有标注的 token，先在行内分配「正文/标注共同槽位」，宽度取 `max(baseWidth, annotationWidth)`（避免重叠/挤压）；base 与 annotation 各自在槽位内**水平居中**（中文单字标注居中于字正上方，英文音标居中于整个单词正上方），annotation 字号独立可调且默认随正文等比（`annotationScale = 0.62`）。
4. **行高**：同一段落内只要有任一标注，整段行高 = `max(字号像素 × 行距系数, 实测字高) + 标注带高度（实测标注高 + 2sp 间距）`，段内统一预留顶部空间，保证标注不被上一行裁切；无标注段落不预留标注带。
5. **同一引擎输出两套结果**（M4 已落地前半部分）：
   - 排版引擎 `AnnotatedLayoutEngine` 不依赖 Compose/Android 图形类，宽度测量抽象为 `LayoutTextMeasurer`，产出 `AnnotatedLayout`（标题行 + 段落行 + 每个 token 的槽位/正文/标注坐标）；
   - 屏幕：Compose 实现 `ComposeLayoutMeasurer`（`TextMeasurer`）+ `Canvas` 绘制（`AnnotatedReadingView`）；
   - 导出（M5 已落地）：`PaintLayoutMeasurer` 用 `android.graphics.Paint` 实现同一个 `LayoutTextMeasurer`，`AnnotatedLayoutDrawer` 复用同一排版结果绘制到 `PdfDocument`/`Bitmap`（PDF/打印按行分页平移，仅 `pageTopY` 变化）。
     → 天然保证「导出后仍保持正确对齐」。

英文标注对齐粒度 = 单词（音标置于整个单词正上方，居中于单词宽度）。

### 拼音/音标数据源

<table class="mica-table"><tbody><tr><th>需求</th><th>主源</th><th>兜底 / 交叉校验</th></tr><tr><td>中文拼音（多音字）</td><td>内置多音字/轻声词表 PinyinPhrases（158 个常用词，最长匹配，优先级最高）→ ICU Han-Latin 对连续未命中汉字做上下文转写</td><td>单字 ICU → 模型 readings（兼容数字声调如 hua1）；词典与模型冲突时以词典为准并记入 PinyinResolution.conflicts（ReadingSource 标记来源）</td></tr><tr><td>英文 IPA</td><td>模型 readings（Prompt 按所选口音要求：美式 General American / 英式 RP；只采用与生成口音一致的结果，归一化去 /.../、[...] 与多候选）</td><td>内置 IpaDictionary 173 个小学高频词的美/英双口音词典；模型漏给时按所选口音查词典；切换口音时只取本地词典对应口音，不张冠李戴；都没有时不显示，不猜测</td></tr></tbody></table>

**已知局限（如实说明）**：ICU 对极少数生僻多音字/词组分词可能不准，内置词表只覆盖高频词；本地 IPA 词典只覆盖 173 个常见词，生僻词依赖模型返回。V1 策略是「词表/词典优先 + 模型交叉校验」；「一键换读音/查看候选」留待 V1.1。

---

## 7. AI 接入方式（PRD 存在冲突，此处给出可落地方案）

PRD 5 要求「AI 接口应通过服务端调用，不得在客户端暴露 API 密钥」；用户要求「提供一个可输入 Base URL / API Key 的窗口，直接调用云端模型」。二者不冲突的方式是**双模式**：

**模式 A：本地直连（V1 唯一实现路径，已确认）**
- 用户在「AI 设置」填 Base URL、API Key、模型名、温度、超时、Provider 预设（OpenAI / DeepSeek / 通义千问 / 自定义）。
- Key 存 EncryptedSharedPreferences（Keystore AES 加密），**不写进源码、不随 APK 分发、不打日志**；网络请求走 HTTPS；UI 明示「Key 保存在本机」。
- 满足「不在客户端暴露（给第三方）」的实质，同时满足「直接调用云端」。
- 需在设置页加风险提示文案。

**模式 B：自建后端代理（可选，V1 预留接口，V1.1 实现）**
- App 只填「后端 Base URL + 设备标识」，Key 存服务端；App 走同一 `OpenAiClient` 协议（后端做透传），改动极小。
- 需要一台服务器与域名，V1 不部署。

> 若你的意思是「V1 必须模式 B 且我已有服务器」，请在评审时指出，我会把方案调整为后端优先。

接口形态：默认 `POST {baseUrl}/v1/chat/completions`，OpenAI 兼容；DeepSeek/Qwen 等同样兼容。兼容 Anthropic 原生 `/v1/messages` 可作为可选项（Provider 预设里切换请求体格式）。

---

## 8. 页面与交互

1. **首页/字库列表**：卡片式，多语言标签（中文/英文），显示条目数，新建/编辑/删除/重命名/设为当前；底部「生成阅读」主按钮。
2. **字库编辑**：条目列表（可搜索）、添加输入框（中文单字；英文单词，支持逗号/换行批量粘贴）、粘贴导入、文件导入（txt/csv/md）、一键去重、条目计数。
3. **生成设置页**（生成前展示当前语言、字库名称、篇幅、比例）：
   - 语言切换（中文/英文，随之切换可用字库）
   - 字库选择器
   - 生成类型：单句 / 文章
   - 篇幅：短/中/长 快捷 + 自定义（句数 / 字数 / 单词数）
   - 「允许字库外内容」开关 + 滑块 0–30%（默认 5%）
   - 主题/关键词（选填）
   - 字号、标注字号、行高、字距、段距、边距、阅读模式（浅色/护眼/夜间）
   - 底部「生成」+ 参数摘要卡
4. **阅读结果页**：标题、正文（拼音/音标逐字对齐）、底部工具条（重新生成 / 复制 / 保存 / 导出 PDF / 导出图片 / 打印）；顶部显示「字库外实际比例 4.8%（目标 5%）✓」。
5. **历史记录**：列表（语言、字库、标题、日期、比例是否达标），点击回看，支持删除。
6. **AI 设置**：Base URL、API Key（密码框，带显示/隐藏与「测试连接」按钮）、模型名、Provider 预设、温度、最大 token、超时、并发、是否流式。
7. **阅读偏好设置**（可并入生成设置页的折叠区）。

儿童友好性：大字号、大按钮、少量文字；关键操作二次确认；色彩柔和、无闪烁动画。

---

## 9. 实施里程碑（含每步产出与自测）

<table class="mica-table"><tbody><tr><th>阶段</th><th>内容</th><th>产出</th><th>自测</th></tr><tr><td>M0 环境 ✅</td><td>用本机现成环境建工程：SDK=C:\Users\jxy<span data-mica-raw-punctuation="true">_</span>1\AppData\Local\Android\Sdk，Gradle JVM=A:\Android Studio\jbr；落地 AGP 9.5.3 / Gradle 9.6.0 / Kotlin(内置) / compose plugin 2.4.20 / Compose BOM 2026.09.00 / compileSdk 37 / minSdk 26；assembleDebug、assembleRelease 通过；已装进 Medium<span data-mica-raw-punctuation="true">_</span>Phone<span data-mica-raw-punctuation="true">_</span>API<span data-mica-raw-punctuation="true">_</span>37.0 模拟器并启动</td><td>可运行空壳 App</td><td>✅ assembleDebug 24s 通过；✅ 模拟器冷启动 1.8s 进入首页（截图 docs/m0-home.png）；✅ Release 1m16s 通过</td></tr><tr><td>M1 骨架+字库 ✅</td><td>Compose 主题、轻量栈式导航、SQLite（AppDatabase）+ DataStore、字库 CRUD/重命名/删除/切换、手动添加/批量粘贴/文件导入(SAF)、归一化去重、条目网格与删除</td><td>可管理字库的可用 App</td><td>✅ 单测 10/10（TextNormalizerTest）；✅ 模拟器实测：新建中/英字库、添加、批内+库内去重（新增 4 去重 3）、单条移除、批量粘贴、txt 导入（18 汉字）、重命名、切换当前、删除后回退当前、强杀重启数据保留；截图 docs/m1-<span data-mica-raw-punctuation="true">*</span>.png</td></tr></tbody></table>

**M1 相对原方案的三处落地调整（均因 AGP 9 内置 Kotlin / compileSdk 37.0 约束，功能等价）**：

1. **持久化用 `SQLiteOpenHelper` 而非 Room + KSP**：避开 KSP 与 AGP 9 内置 Kotlin 的版本耦合；表结构（`library` / `entry`）与 §4 一致，对外仅暴露 `LibraryRepository`，后续可平滑替换 Room。
2. **导航用轻量栈式状态（`AppRoot` 内 `List<Screen>` + `BackHandler`）而非 navigation-compose**：屏少栈浅，避免再引入一组必须与 compileSdk 37.0 对齐的依赖。
3. **不用 material-icons**：新版 material3 不再传递依赖图标库，界面用文字按钮/符号（「←」「⋮」「×」「＋ 新建字库」），对儿童更直白。

**M1 新增依赖**：仅 `androidx.datastore:datastore-preferences:1.3.0`。
| **M2 AI 接入** ✅ | `AiSettingsScreen`（服务商预设 DeepSeek/OpenAI/通义千问/MiniMax/智谱开放平台/Kimi/自定义（后三个为 M7 追加）、Base URL、API Key 掩码输入、模型名、温度滑块、保存/测试连接、结果卡片）；`SecureKeyStore`（Android Keystore AES-256-GCM，密文+IV 存 SharedPreferences）；`OpenAiClient`（OkHttp 5，OpenAI 兼容 `/chat/completions`，Bearer 鉴权，JSON 请求/响应 kotlinx.serialization）；`AiWire`（URL 归一化 + 错误分类 400/401/403/404/408/429/5xx/超时/网络/空响应）；network security config（默认仅 HTTPS，回环地址允许明文联调） | 能真实调用云端模型 | ✅ 单测 19/19（新增 `AiWireTest` 9 项）；✅ 模拟器 + 宿主机 mock OpenAI 服务（`adb reverse tcp:8765`）实测：测试连接 80 ms 成功并显示模型回复；错误 Key 返回 401 中文提示+服务端原文；保存后 `secure_ai.xml` 仅 base64 密文+IV、prefs/files 无明文 Key；强杀重启后配置回填、留空 Key 仍可用已存 Key 测试成功；截图 `docs/m2-settings.png` |
| **M3 生成+校验** ✅ | `PromptBuilder`（中/英，system 安全红线 + 用户约束：类型/篇幅/用字规则/字库清单/主题/上轮失败原因/JSON 契约）；`OutputParser`（容错解析 title/body/readings，兼容代码块与 paragraphs 数组）；`GeneratorValidator`（客户端权威重算：汉字/单词计分、英文功能词白名单、±15% 篇幅、结尾完整、安全词、标题在 0% 模式下同样受限）；`SafetyFilter`；`GenerationEngine`（最多 3 次、失败原因回灌重试、不静默放宽）；`GenerateSetupScreen`（语言/字库/单句·文章/短中长+自定义/允许字库外 Switch+0–30% 滑杆/主题/生成前确认卡/预检）；`GenResultScreen`（正文、统计卡、字库外条目+读音、达标状态、重新生成、复制全文；失败/错误态展示原因与草稿） | 能生成并通过比例/篇幅校验 | ✅ 单测 53/53（新增校验器 17、解析 6、引擎+Prompt 11）；✅ 模拟器 + 脚本化 mock（首次故意违规、收到反馈后才给合规稿）实测：完全模式第 1 次被拦、带反馈第 2 次通过（13 字/2 句/0.0% 达标）；允许模式 5% → 3.8% 达标并展示字库外条目与拼音（花 huā / 标题春 chūn 单列）；不可能篇幅 30 字 → 3 次后明确失败并列出原因与草稿；截图 `docs/m3-result-*.png` |
| **M4 排版标注** ✅ | `PinyinProvider`（多音/轻声词表 158 词与 ICU Han-Latin 上下文 + 模型兜底、数字声调归一、冲突留痕、`ReadingSource` 来源）；`IpaProvider` + `IpaDictionary`（173 个常见词美/英双口音兜底、模型 IPA 归一化、口音切换不混用）；`AnnotatedDocumentBuilder`（逐字/逐词 token，仅字库外条目标注，英文功能词不标注，缺读音容忍）；`AnnotatedLayoutEngine`（两遍排版：测量断行 + 避头尾/空格断行 + 共同槽位居中 + 段内统一标注带 + 字距/段距/标题间距，测量接口与屏幕/导出解耦）；`AnnotatedReadingView`（Compose TextMeasurer + Canvas 绘制）；`ReadingSettingsPanel`（右上角 Aa：字号/标注字号等比/行高/字距/段距/页边距/浅色·护眼·夜间，实时生效并写 DataStore）；`ReadingPalette` 三套配色；生成设置页英文「美式/英式」口音并写入 Prompt（`GenRequest.ipaAccent`） | 满足 §1 排版与对齐要求 | ✅ 单测 82/82（新增拼音 8、音标 6、文档构建 6、排版 8、口音 Prompt 1）；✅ 模拟器 + mock 实测：中文允许 30% → 25.9% 达标，正文/标题字库外汉字上方拼音对齐（词表纠正模型误给的「一 yì」「长 zhǎng」「花 huā」「朵 duǒ」），`docs/m4-zh-allow.png`；英文美式 30% → 25.0% 达标（happy/yellow/banana 模型 IPA + apple 词典兜底 ˈæp.əl），`docs/m4-en-us.png`、`docs/m4-en-setup.png`；英文英式同稿 ˈjel.əʊ、bəˈnɑːn.ə，`docs/m4-en-uk.png`；护眼 30sp 标注 ≈19sp 重新断行仍对齐 `docs/m4-settings-eye.png`；夜间模式 `docs/m4-night.png`、`docs/m4-settings-night.png`；DataStore 文件实测写入 font=22.0/theme=EYE_CARE/accent=BRITISH 等值 |
| **M5 导出与历史** ✅ | `export/`：`ExportColors`+`ReadingPalette.toExportColors`、`AnnotatedLayoutDrawer`（直接按 layout 的 `baseLeft/annotationLeft` 与 `bodyTop/annotationTop` 平移绘制，不重新排版；跳过 SPACE、仅非空标注绘制）、`ExportPagination`（整行分页不拆行，页内保留段距，跨页首行贴顶）、`PaintExport`（`PaintLayoutMeasurer` 实现与屏幕相同的 `LayoutTextMeasurer`，`PaintTextSink` 换算基线）、`PdfExporter`（A4 多页+页脚）、`ImageExporter`（1080px 长图、10000px 上限明确报错）、`PrintHelper`（系统 PrintManager + A4 浅色打印）、`ExportNaming`/`ExportStore`（下载/小字库，MediaStore 免权限）；历史：`HistoryModels`/`HistoryCodec`（GenRequest+ParsedOutput JSON）、`AppDatabase` v1→v2 迁移建 `history` 表+索引、`HistoryRepository`（按时间倒序、损坏记录跳过）、`HistoryScreen`（语言/标题/字库/时间/比例达标/删除二次确认/空态）、`AppRoot` 历史回看用 `GeneratorValidator` 本地重算报告且不重复入库；`GenResultScreen` 成功自动入历史 + 导出 PDF/图片/打印按钮与结果提示卡 | 完成结果操作闭环 | ✅ 单测 101/101（新增 M5 19 项：`HistoryCodecTest` 5、`ExportPaginationTest` 6、`ExportDrawerTest` 3、`ExportNamingTest` 5）；✅ 模拟器端到端：旧 v1 数据库升级 v2 后 `Grade1`/`English1` 与 28 条条目保留；中文允许 29% → 25.9% 生成成功自动入历史；导出 PDF（1 页）与 PNG（1080×697）取回渲染核对拼音对齐（`docs/m5-export-zh.pdf`、`docs/m5-export-zh.png`、`docs/m5-export-zh-pdf-p1.png`）；英文英式 30% → 25.0% 导出 PDF/PNG 核对 IPA 对齐（`docs/m5-export-en.pdf`、`docs/m5-export-en.png`、`docs/m5-export-en-pdf-p1.png`）；将字号/标注/行高/字距/段距调至最大后导出 2 页 PDF（第 1/2、2/2 页，跨页后标注仍对齐，`docs/m5-export-zh-2page-pdf-p1.png`/`-p2.png`）；点击打印打开系统打印预览（ISO A4、1/1 页、白底浅色、标注对齐，`docs/m5-print-preview.png`）；历史列表 2 条→回看不重复保存（DB 仍 1 条）→删除二次确认（取消保留、确认删除）→强杀重启后记录保留；截图 `docs/m5-result-export.png`、`docs/m5-result-print-notice.png`、`docs/m5-history-list.png`、`docs/m5-history-list-two.png`、`docs/m5-history-reopen.png`、`docs/m5-history-delete-confirm.png` |
| **M6 加固** ✅ | 禁词表 `SafetyFilter` 扩充（中文 50+ 词子串、英文 70+ 词元，覆盖暴力/恐怖/色情/毒品烟酒赌博/歧视霸凌/自伤）；异常路径：`GenerationEngine` 捕获未预期异常转 `AiError.Unknown`（不吞协程取消），开始生成/重新生成/测试连接/保存配置/字库增删/文件导入全链路 try-catch 中文提示；空态引导：生成设置页无字库/空字库卡片 + 「去添加内容」跳转 + 禁用「生成」与原因提示，字库编辑页字库不存在时友好返回，首页空态新增「＋ 新建第一个字库」按钮且无字库时禁用「生成阅读」；篇幅上限按单位限制（句 100 / 字 500 / 词 300）并动态提示；性能：`AnnotatedReadingView` 在 remember 中预测量并缓存每个唯一 (文本, 样式) 的 `TextLayoutResult`，Canvas 只做 `drawText(已测结果, 偏移)`；隐私：合并清单仅 INTERNET 权限、`allowBackup=false`、无日志/统计/广告，设置页「关于与隐私」+ 版本号 1.0.0；图标：自适应图标（绿底书本+太阳+书签）与 roundIcon | 可交付安装包 | ✅ 单测 108/108（新增禁词 5、引擎异常兜底 1、1500 字长文排版 1）；✅ 模拟器 + mock：应用列表显示新图标与「小字库」、应用信息页无运行时权限；设置页隐私卡显示「版本 1.0.0」；网络不可用 → 生成失败页给出网络提示与「重试 / 返回修改条件」；关键词 `unsafe-test` 触发禁词 → 连续 3 次被拦并列出「内容包含不适合儿童的词语（炸弹）」、条件未放宽并展示草稿；目标 500 字长文生成 459 字 / 68 句 / 25.9% 达标（拼音含词表纠正 yì qǐ），`dumpsys gfxinfo` 采样 250 帧卡顿 14 帧（5.6%，90th 36ms，模拟器软件 GPU），导出 PDF 3 页并自动入历史；空字库 `Empty1` → 生成页错误卡片 + 禁用「生成」+「去添加内容」跳转正常，删除后数据恢复；英文英式 25.0% 回归通过（标注重排后 IPA 仍正上方对齐）并自动入历史（共 3 条）；release 签名：`assembleRelease` 产出 `app-release.apk`（9,777,017 字节，SHA-256 `D6A1375F929A8CE868FF65C3DF9E70A6959B5D3E2DB68E5F0F0E468F1854C73A`），`apksigner verify` 通过（APK Signature Scheme v2，证书 CN=KidsReader），`zipalign -c 4` 通过；模拟器卸载 debug 后安装 release 成功并冷启动 898ms，顺带实测首次启动无字库首页空态（「还没有字库」+「＋ 新建第一个字库」+ 禁用「生成阅读」，截图 `docs/m6-release-home.png`）；截图 `docs/m6-app-icon-list.png`、`docs/m6-privacy.png`、`docs/m6-error-network.png`、`docs/m6-safety-blocked.png`、`docs/m6-long-text-scroll.png`、`docs/m6-empty-library.png`、`docs/m6-empty-setup.png`、`docs/m6-empty-setup-bottom.png`、`docs/m6-en-regression.png`、`docs/m6-history-list.png` |
| **M7 系统朗读（TTS）与 AI 预设** ✅ | **TTS**：新增 `core/tts/TtsSegmenter.kt`（纯 Kotlin：连续中文/连续英文分块，标点/空白/数字归入相邻块，纯标点碎片不送 TTS，`remaining()` 支持暂停/调速后从偏移截断）与 `core/tts/TtsPlayer.kt`（仅 Android 系统 TextToSpeech：init 成功后再入队、逐块 `setLanguage(Locale.CHINA/Locale.US)`、`onRangeStart(start,end,frame)` 回传 `[start,end)` 高亮、StateFlow 暴露 IDLE/PLAYING/PAUSED 与高亮、暂停=stop+记住高亮起点后继续、播放中调速/音调从当前位置重读、引擎/语音数据缺失提示「请在系统设置中安装语音数据」、`shutdown()` 释放且可再次惰性初始化）；**高亮联动**：`DocToken`/`PositionedToken` 增加 `charRange`（`AnnotatedDocument.speechText` 为唯一朗读纯文本，仅 token.text 拼接，不含拼音/音标），`AnnotatedReadingView` 仅在渲染层为命中 token 绘主题色圆角底纹（annotation 28% alpha），不改排版坐标与导出；`GenResultScreen`（本工程实际阅读页，无独立 ReaderScreen 文件）新增底部 `TtsControlBar`（播放/暂停/继续、停止、语速 0.5~2.0 滑条、可展开音调滑条），语速/音调写入 `PrefsStore` 记忆，长文朗读自动滚动跟随高亮，`DisposableEffect` 在 ON_STOP/onDispose 停止并释放，重新生成前先 stop。**AI 预设**：`AiSettingsScreen` 服务商改为 FlowRow，新增 MiniMax（https://api.minimax.cn/v1 · MiniMax-M4）、智谱开放平台（https://open.bigmodel.cn/api/paas/v4 · glm-4.7-flash）、Kimi（https://api.moonshot.cn/v1 · kimi-k3.1-pro） | 系统朗读 + 逐字高亮 + 预设 | ✅ 单测 120/120（新增 `TtsSegmenterTest` 9、builder charRange 2、排版透传 1）；✅ 模拟器（debug，历史长文 459 字；模拟器假在线导致 Google TTS 网络合成超时后，开飞行模式强制离线语音成功）：点播放后标题「春天」→正文逐字高亮，高亮随朗读自动滚动；暂停后 2 秒内高亮冻结（仅状态栏分钟变化）、按钮变播放/继续，继续后恢复推进；停止回到播放态并清空高亮；语速调到 1.6× 立即继续、标签与滑条更新，返回重进与冷启动后仍为 1.6×（DataStore，prefs 文件由无到 19 字节）；音调展开调至 1.4 播放继续（prefs 39 字节）；切后台日志出现 `Unbinding TTS engine: com.google.android.tts ... client disconnection request`，无崩溃日志；临时禁用 com.google.android.tts 后播放显示「未找到可用的系统语音引擎，请在系统设置中安装语音数据并开启文字转语音服务。」且不崩溃，恢复引擎后点播放自动重新初始化成功；AI 设置页 `docs/ai-presets.png`，三个新预设逐个点击均正确填充 Base URL 与模型名；模拟器仅中文长文实测了真实朗读，英文/中英混排的 Locale 切换由单测覆盖未实机朗读；截图 `docs/tts-reader.png`、`docs/tts-highlight-title.png`、`docs/tts-highlight-body.png`、`docs/tts-auto-scroll.png`、`docs/tts-paused.png`、`docs/tts-stopped.png`、`docs/tts-speed.png`、`docs/tts-pitch.png`、`docs/tts-no-engine.png`；`tests=120 failures=0 errors=0`；release APK `app-release.apk` 9,809,782 字节 SHA-256 `86A7B078997235CEAC9EC600FE04FB62736C2463169F8E4CDA17EAF1EA3AC2F5`，apksigner v2 校验通过，badging 仅 INTERNET + AndroidX 内部权限（未新增 RECORD_AUDIO 等任何权限），模拟器卸载 debug 后安装 release 成功冷启动 854ms |
| **M8 UI 动效与控件样式优化** ✅ | **动效**：新增 `ui/theme/Motion.kt`（统一时长/缓动/按压缩放弹簧）；`AppRoot` 页面切换改用 `AnimatedContent`（前进从右侧滑入并淡入、返回反向滑出，`SizeTransform(clip = false)`）；`GenResultScreen` 阅读设置面板、重新生成遮罩、导出提示、错误提示改用 `AnimatedVisibility` 展开/淡入，Aa 按钮颜色渐变 + 按压缩放；`TtsControlBar` 播放/暂停图标 `AnimatedContent` 缩放淡入、播放中呼吸光环（`rememberInfiniteTransition`）、音调滑条与错误卡展开/收起、音调 chip 箭头旋转与颜色渐变；`GenerateSetupScreen` 允许字库外滑杆区/英文口音区/预检错误 `AnimatedVisibility`，生成按钮文案 `AnimatedContent`；`AiSettingsScreen` 保存/测试结果卡展开淡入；`LibraryListScreen`/`HistoryScreen`/`LibraryEditScreen` 列表项 `animateItem()`，「当前」徽标缩放淡入；**控件样式**：`Theme.kt` 补齐奶油绿色系（secondaryContainer/surfaceContainer*/errorContainer 等，修复 chip 选中态、弹窗、菜单的默认淡紫）与 `Shapes`；新增 `ui/components/Controls.kt`：`rememberPressScale`（按压缩放回弹）、`SelectChip`（选中浅绿底 + 森林绿描边 + 半粗字 + 颜色动画，替换全部 `FilterChip`）、`ReaderButton`/`ReaderOutlinedButton`（统一圆角/轻投影/按压回弹）、`BackButton`（圆形按压反馈）；字库/历史卡片加描边、按压微缩放与「当前」主色描边；阅读模式 chip 加主题色小色点；TTS 控制条顶部圆角 20dp + 阴影、播放键 42dp；输入框统一圆角 12dp。未新增依赖（`androidx.compose.animation` 原本已在 Compose BOM 依赖图中） | 保持原有米白/森林绿风格、不大改布局的前提下提升过渡与控件质感 | ✅ 单测 120/120；✅ 模拟器实测（debug 包 + 注入历史库）：页面转场中间帧确认右滑淡入（临时将系统动画倍率设为 5x 抓帧后恢复 1x）；首页点 Grade1 卡片后「当前」徽标动画出现且卡片主色描边；生成设置页 chip 选中态为奶油绿；开关「允许字库外内容」后滑杆区平滑展开；AI 设置页点击 Kimi 预设的选中态与表单回填正常；结果页朗读控制条圆角阴影、播放中呼吸光环、暂停/继续/停止语义正常（播放→暂停后 desc「继续」、停止 disabled），朗读高亮与自动滚动、自动入历史等原有功能不受影响；Aa 面板展开与主题 chip 色点（浅色/护眼/夜间）正常、夜间模式适配正常；历史删除弹窗为奶油色圆角；无 `FATAL EXCEPTION`；截图 `docs/ui-home.png`、`docs/ui-transition-mid.png`、`docs/ui-setup.png`、`docs/ui-ai-settings.png`、`docs/ui-history.png`、`docs/ui-result-buttons.png`、`docs/ui-reading-settings.png`、`docs/ui-tts-playing.png`、`docs/ui-dialog.png`；`assembleDebug assembleRelease` 成功，release APK `app-release.apk` 9,826,177 字节 SHA-256 `E1FDFB29DAECCC44ADE42090A06DB7BA3CF5968CFE94E760647F9DF631E7DA80`，apksigner v2 校验通过、badging 仍仅 INTERNET 权限；模拟器卸载 debug 后安装 release 冷启动 950ms |
| **M9 横屏与平板适配** ✅ | **清单**：`MainActivity` 移除 `screenOrientation="portrait"`，改为 `configChanges="orientation|screenSize|smallestScreenSize|screenLayout|keyboardHidden|uiMode"` + `resizeableActivity="true"`（旋转不重建 Activity，状态与 TTS 不中断、无闪烁）；**尺寸工具**：新增 `ui/components/Adaptive.kt`（`WindowSize`/`rememberWindowSize` 按 LocalConfiguration 实时响应；`isWideLayout = 横屏 && width≥760dp && height≥480dp` 对 3:2 平板横屏 1280×800dp/960×640dp 生效、手机横屏 914×411dp 仍为单栏；`rememberLayoutFade` 布局模式切换时新布局 25%→100% 快速淡入配合系统旋转；`AdaptiveContent` 单栏最大宽度居中约束）；**横屏双栏**：首页（左字库列表 + 右「开始生成」操作面板：当前字库、生成阅读、新建、历史、AI 设置；顶栏操作与 FAB/底栏在宽屏隐藏）、结果页（左正文阅读区 + 右侧面板：统计卡/字库外条目/重新生成·复制/导出 PDF·图片·打印，点 Aa 右侧面板切换为阅读设置；底部朗读条横屏紧凑内边距、不再叠加导航栏 padding）、生成设置页（左语言/字库/类型/篇幅，右比例/口音/主题/确认/生成，双栏独立滚动）、字库编辑页（左输入/粘贴/导入，右字/词网格卡片）、AI 设置页（左表单，右说明/隐私卡）；历史页与单栏页面统一 `AdaptiveContent` 宽度约束；`TtsControlBar` 增加 `navigationBarPadding`/`compact` 参数，`ReadingSettingsPanel` 增加 `maxHeight`/`scrollable` 参数供侧栏复用。生成链路、校验器、导出逻辑、TTS 核心与数据层均未改动，未新增依赖与权限 | 横屏 + 3:2 平板适配、旋转丝滑、横屏布局优化 | ✅ 单测 120/120；✅ 模拟器（`wm size 1600x2560` + `wm density 320` = 800×1280dp 即 3:2 平板；另测手机 1080×2400）实测：平板竖屏首页单栏居中 → 旋转横屏双栏（左列表 + 右操作面板）；横屏首页→生成设置双栏（切中文后右栏确认文案联动、开「允许字库外内容」右栏滑杆展开、切英文出现音标口音）；横屏历史页/结果页双栏（左侧正文 459 字可滚动，右侧统计 25.9%/字库外条目/按钮完整；点 Aa 右侧面板切换为阅读设置且全部滑杆可见）；横屏字库编辑左输入右网格、横屏 AI 设置左表单右说明；横屏朗读：控制条紧凑、点播放离线朗读成功（desc 暂停/停止可用）、播放中旋转竖屏后仍保持「暂停」播放态、高亮与正文继续推进（未重建、logcat 无 ActivityTaskManager 重建与 FATAL）；竖屏→横屏及横屏→竖屏旋转中间帧抓到系统旋转 + 布局淡入（临时 5x/10x 动画倍率抓帧后恢复 1x）；手机横屏（914×411dp）保持单栏并限宽 720dp，生成设置、结果页显示正常；恢复手机分辨率后竖屏各页回归正常；release APK 9,858,959 字节 SHA-256 `82D580260F0A0CCA299023CC1A12164170183D0D2BF45036AF3CADE3C3F5185C`，apksigner v2 通过、zipalign 通过、badging 仍仅 INTERNET 权限且 `supports-screens: small normal large xlarge`；模拟器卸载 debug 后安装 release 冷启动 958ms，在 3:2 平板横屏下验证双栏空态首页，并在 AI 设置页横屏→竖屏旋转验证布局切换与状态保留；截图 `docs/land-tablet-home.png`、`docs/land-tablet-setup.png`、`docs/land-tablet-result.png`、`docs/land-tablet-result-settings.png`、`docs/land-tablet-history.png`、`docs/land-tablet-libedit.png`、`docs/land-tablet-ai.png`、`docs/land-tablet-playing.png`、`docs/land-tablet-portrait-home.png`、`docs/land-phone-home.png`、`docs/land-phone-result.png`、`docs/land-phone-setup.png`、`docs/land-rotate-mid.png`、`docs/land-release-home.png` |

预计工作量：M0–M6 共 6 步，M3 之后即可给家长/孩子试用；M7 为追加的系统朗读（TTS）与 AI 服务商预设；M8 为 UI 动效与控件样式优化；M9 为横屏与平板（3:2）适配（只改 UI 层与清单配置，不动生成/校验/导出/TTS 核心逻辑与依赖）。

**M7 改动/新增文件清单**：新增 `core/tts/TtsSegmenter.kt`、`core/tts/TtsPlayer.kt`、`ui/reader/TtsControlBar.kt`、`test/.../core/tts/TtsSegmenterTest.kt`；修改 `core/layout/AnnotatedDocument.kt`（`DocToken.charRange`、`AnnotatedDocument.speechText`、builder 回填区间）、`core/layout/AnnotatedLayout.kt`（`PositionedToken.charRange`）、`core/layout/AnnotatedLayoutEngine.kt`（透传 charRange 一行）、`ui/reader/AnnotatedReadingView.kt`（高亮底纹 + 锚点回调）、`ui/generate/GenResultScreen.kt`（TtsPlayer 生命周期/控制条/高亮/自动滚动）、`data/PrefsStore.kt`（ttsRate/ttsPitch）、`ui/settings/AiSettingsScreen.kt`（3 个新预设 + FlowRow）；生成链路、校验器、导出文件均未改动。未新增依赖与权限。

**M8 改动/新增文件清单**：新增 `ui/theme/Motion.kt`（动效参数）、`ui/components/Controls.kt`（按压缩放/SelectChip/ReaderButton/ReaderOutlinedButton/BackButton）；修改 `ui/theme/Theme.kt`（补齐配色与 Shapes）、`ui/AppRoot.kt`（AnimatedContent 页面转场）、`ui/library/LibraryListScreen.kt`（卡片描边/按压缩放/当前徽标动画/animateItem/SelectChip/新按钮）、`ui/library/LibraryEditScreen.kt`（新按钮/BackButton/结果提示动画/animateItem/EntryChip 按压）、`ui/history/HistoryScreen.kt`（卡片描边/按压缩放/animateItem/BackButton）、`ui/generate/GenerateSetupScreen.kt`（SelectChip/展开收起动画/生成按钮动画）、`ui/generate/GenResultScreen.kt`（设置面板与遮罩/提示动画/Aa 按钮动画/新按钮/BackButton）、`ui/reader/ReadingSettingsPanel.kt`（主题 chip 色点与颜色动画）、`ui/reader/TtsControlBar.kt`（播放状态动画/呼吸光环/音调与错误展开动画/新样式）、`ui/settings/AiSettingsScreen.kt`（SelectChip/新按钮/结果卡动画/BackButton）。生成链路、校验器、导出逻辑、TTS 核心逻辑、数据层均未改动；未新增依赖与权限，单测无需变更（120/120 通过）。`docs/` 新增 `ui-*.png` 截图 9 张。

**M9 改动/新增文件清单**：新增 `ui/components/Adaptive.kt`（`WindowSize`、`rememberWindowSize`、`rememberLayoutFade`/`Modifier.layoutFade`、`AdaptiveContent`）；修改 `AndroidManifest.xml`（去掉竖屏锁定，加 configChanges 与 resizeableActivity）、`ui/reader/TtsControlBar.kt`（`navigationBarPadding`/`compact` 参数）、`ui/reader/ReadingSettingsPanel.kt`（`maxHeight`/`scrollable` 参数）、`ui/library/LibraryListScreen.kt`、`ui/library/LibraryEditScreen.kt`、`ui/history/HistoryScreen.kt`、`ui/generate/GenerateSetupScreen.kt`、`ui/generate/GenResultScreen.kt`（抽出 `ReadingSection`/`SuccessInfoSection`/`ResultActions`，横屏左右双栏 + 侧栏切换阅读设置）、`ui/settings/AiSettingsScreen.kt`。生成链路、校验器、导出逻辑、TTS 核心逻辑、数据层均未改动；未新增依赖与权限。`docs/` 新增 `land-*.png` 截图 14 张。

---

## 10. 风险与对策

<table class="mica-table"><tbody><tr><th>风险</th><th>影响</th><th>对策</th></tr><tr><td>模型不严格遵守「只用字库内字」</td><td>完全模式偶发越界</td><td>客户端校验器兜底 + 反馈重试；必要时完全模式改为「模板组装 + 模型仅填连接词」</td></tr><tr><td>字库太小撑不起目标篇幅</td><td>生成质量差</td><td>生成前预估覆盖率并提示「字库仅 N 字，建议缩短篇幅或增补条目」</td></tr><tr><td>多音字/音标错误</td><td>阅读体验受损</td><td>词典优先 + 模型交叉校验 + 家长可改；V1.1 加「点击查音标」</td></tr><tr><td>Key 泄露</td><td>安全风险</td><td>Keystore 加密存储、日志脱敏、截屏保护（可选）</td></tr><tr><td>长文排版性能</td><td>卡顿</td><td>逐行惰性绘制 + token 缓存；单篇上限 1500 字/300 词</td></tr><tr><td>导出与屏幕不一致</td><td>验收失败</td><td>屏幕与导出共用同一绘制内核</td></tr></tbody></table>

---

## 11. 已确认口径（2026-12-19 评审通过）

见 §5.4，五项全部确认：正文口径统计 / 标题不计入比例 / 英文功能词白名单豁免 / 本地直连+Keystore 加密 / PDF+图片+打印全做。其余按本文档默认执行，评审无异议即进入 M0。

---

## 12. 交付物定义（V1 验收对照）

- [x] AC-1 中英文库可创建/保存/切换/编辑/导入/去重，重启后仍在（M1 全流程模拟器实测；M5 数据库 v1→v2 迁移与 M6 重新安装升级后 `Grade1`/`English1` 与 28 条条目均保留）
- [x] AC-2 中文完全模式除标点数字外无字库外汉字（客户端校验器可复算）（M3 单测 17 项 + 模拟器完全模式违规拦截/重试通过；M6 禁词拦截同样由校验器复算）
- [x] AC-3 英文完全模式遵守已确认的字库范围与功能词规则（`GeneratorValidatorTest` 覆盖：功能词白名单豁免且不计入分母、实义词越界判不通过、标题严格模式、readings 查找；Prompt 严格模式写出字库与功能词清单）
- [x] AC-4 开启比例后实际比例接近设定值并显示实际值与达标状态（M3 目标 5% → 3.8%；M4/M5/M6 目标 30%/29% → 25.0%/25.9%，结果页与历史均显示实际比例、目标与达标标记）
- [x] AC-5 字库外汉字上方拼音正确、字库外单词上方显示所选英/美音标（M4 屏幕端实测：多音词表优先 + ICU/模型兜底；美式/英式口音均已验证）
- [x] AC-6 拼音/音标与正文逐字对齐，导出 PDF/图片后保持正确（M5 导出与屏幕共用 `AnnotatedLayoutEngine` 排版结果，`AnnotatedLayoutDrawer` 直接按 token 坐标平移绘制；模拟器导出的中/英文 PDF 与 PNG 取回渲染核对：标题与正文拼音/音标均在对应字词正上方、不重叠不截断；最大排版设置下 2 页 PDF 跨页后第 2 页标注仍对齐；`ExportDrawerTest` 单测验证绘制坐标与槽位居中）
- [x] AC-7 篇幅、字号、行高、字距、标注字号设置真实生效（M3 篇幅校验；M4 字号/标注等比字号/主题实测，行高/字距/段距/页边距单测 + 滑杆写 DataStore）
- [x] AC-8 内容通顺适龄；字库为空/内容不足/比例无法达成时明确提示并可重试（系统 Prompt 适龄红线 + `SafetyFilter` 命中即拦截重试，M6 模拟器 3 次失败明确列出「内容包含不适合儿童的词语（炸弹）」且不放宽条件；空字库卡片 + 禁用生成 + 去添加内容；M3 篇幅不可能达成 3 次失败页；网络错误页可重试/返回修改）
- [x] AC-9 Key 以 Keystore 加密保存在本机，源码与日志中无明文（M2 实测 `secure_ai.xml` 仅密文+IV、prefs/files 无明文、重启后可用；M6 复核合并清单仅 INTERNET 权限、`allowBackup=false`、全源码 grep 无 `Log.`/`println`/`printStackTrace`，APK badging 版本 1.0.0 / 应用名小字库）


