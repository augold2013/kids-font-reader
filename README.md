# 小字库 · KidsFontReader

> 把孩子认识的字 / 单词存成本地字库，让 AI 只用这些字写出带拼音、音标的阅读材料。

小字库是一款 **Android 离线优先** 的儿童阅读材料生成 App（Kotlin + Jetpack Compose）。家长在本地管理中 / 英文字库，把「字库内容、目标篇幅、字库外比例、主题」编译成强约束 Prompt，调用**你自己配置的 OpenAI 兼容接口**生成文章；客户端用确定性校验器复核结果（字库外比例、篇幅、安全禁词、逐字对齐），不合格自动带着具体原因重试；通过后渲染为「正文 + 拼音 / 音标逐字对齐」的阅读页，支持系统朗读逐字高亮，并可导出 PDF / 图片 / 打印。

- 版本：**1.1.0**
- 许可证：[MIT License](LICENSE)（内置字体与词库等第三方组件见文末「许可证」）
- 包名：`com.kidsreader.app`
- 系统要求：Android 8.0+（minSdk 26），targetSdk 37
- 权限：仅 `INTERNET`（只用于调用你自己配置的 AI 接口）

---

## 功能特性

### 字库管理
- 多字库：新建（中文 / 英文）、单击字库卡片直接进入编辑并设为「当前」、重命名、删除（二次确认）
- 录入方式：手动输入、批量粘贴、导入文本文件（UTF-8 的 txt / csv / md，自动提取）
- 中文按汉字单字、英文按单词提取；自动去重（英文不区分大小写，保留首次出现拼写）
- 字库编辑页网格展示；删除条目使用「选字删除」：点「选字删除」进入删除模式，单击字块选中要删除的条目，点底部「确定」后在确认框二次确认，确认后删除并自动退出删除模式（字块不再带 `×`，避免误触）
- 字库编辑页支持「转移字库」：把全部条目合并转移到另一个同语言字库（已有条目自动跳过），可选转移后删除当前字库
- 生成页支持多选同语言字库共同生成，每个字库可单独设置字体颜色与是否标注拼音 / 音标

### AI 生成与确定性校验
- 服务商预设：DeepSeek、OpenAI、通义千问、MiniMax、智谱开放平台、Kimi、自定义（OpenAI 兼容 `/chat/completions`）
- 生成类型：单句 / 文章；篇幅按句子数 / 字数 / 单词数（短中长预设或自定义，单次上限：句 100 / 字 500 / 词 300）
- 可设「允许字库外内容」开关与目标占比（0–30%，默认 5%）；完全使用字库时 0%
- 可选主题或关键词；英文可选美式 / 英式音标口音
- 客户端权威校验：字库外比例、篇幅 ±15%、安全禁词、结尾完整、标题规则、逐字对齐
- 校验不通过时把失败原因回灌给模型自动重试（最多 3 次），**不悄悄放宽条件**；失败页列出原因与草稿
- 字库外字数按「不同的字 / 词」去重计数，重复出现的只计一次（结果页列表仍显示出现次数）
- 失败页可「视为合格文章」继续查看、朗读、导出，并在统计中注明「已手动视为合格」；历史记录保留该状态
- 生成前预检：未配置 AI、未选字库、空字库等情况给出明确提示并禁用生成

### 排版与标注
- 中文：仅字库外汉字上方标拼音（内置 158 词多音字 / 轻声词表 + 系统 ICU 上下文转写 + 模型 readings 兜底与交叉校验）
- 英文：仅字库外实义词上方标 IPA（模型为主 + 内置 173 词美 / 英双口音词典兜底），功能词不标注
- 屏幕与导出共用同一套两遍排版引擎（测量断行 + 避头尾 + 槽位居中 + 段内统一标注带），逐字 / 逐词对齐不漂移
- 阅读设置（右上角「Aa」）：字号、标注字号等比、行高、字距、段距、页边距；浅色 / 护眼 / 夜间主题
- 所有设置实时生效并持久化到本机（DataStore）
- 在生成结果页、历史回看页或文章库回看页，点按（或长按）带下划线的字库外字 / 词，可直接添加到同语言的任一文字库，当前页面立即按新字库重建

### 田字格识字卡片与下划线
- 生成结果页、历史回看页、文章库回看页只给「字库外」的字 / 词下方画一条与主题协调的浅色圆角下划线作为提示（仅屏幕显示，不影响导出）；点按（或长按）带下划线的字 / 词弹出「添加到字库」对话框
- 字库内文字、标点、空白与数字没有下划线，点按 / 长按都不会弹出任何内容
- 在字库编辑页短按中文字块弹出「田字格卡片」：朱红田字格 + 内置楷体大字（霞鹜文楷 GB）+ 上方拼音 + 下方组词 + 「朗读」按钮（只朗读该汉字，不朗读组词）；点卡片外空白或返回键关闭；删除条目请用上方「选字删除」
- 拼音由 `PinyinProvider` 生成（与正文标注同一来源）；组词优先使用 AI 回传，本地完整词库兜底，去重后取前 6 个
- 英文单词、标点、数字不弹卡；与朗读高亮互不冲突
- 内置字体为霞鹜文楷 GB 轻便版整包（SIL OFL 1.1，`res/font/wenkai_gb.ttf`，不子集化）；未收录的字由系统字体兜底，不出现豆腐块

### 系统朗读（TTS）
- 仅使用 Android 系统 `TextToSpeech`：不接云 TTS、不下载模型、**不新增权限**
- 播放 / 暂停 / 继续 / 停止；语速、音调 0.5–2.0（默认 1.0），调整后记忆到本机
- 中英文自动按语言分块切换 `Locale.CHINA` / `Locale.US`，逐块串行朗读
- 逐字高亮：区间完全来自系统 `onRangeStart` 回调，不估算进度；朗读时高亮移出视口会自动滚动跟随
- 退出阅读页或切后台自动停止并释放引擎；引擎缺失 / 未安装语音数据时友好提示「请在系统设置中安装语音数据」

### 导出与历史
- 导出 PDF：A4 多页，整行分页不拆行，页脚「第 x / N 页」
- 导出图片：1080px 宽单张长图（超过 10000px 明确提示改用 PDF）
- 系统打印：A4 版式，固定浅色白底省墨
- 文件保存到 `下载/小字库/`（MediaStore，无需存储权限；旧系统写应用外部文档目录）
- 历史记录：成功生成自动保存；支持回看（不重复保存）、删除（二次确认）、存入文章库
- 文章库：可新建 / 重命名 / 删除文章库并回看收藏的文章；生成结果页（含视为合格后）与历史记录均可直接存入文章库；打开文章时按所关联字库的当前最新条目重新匹配，生成后才加入字库的字会按字库内样式显示

### 界面与适配
- 暖米白 + 森林绿 Material 3 主题；统一圆角、按压回弹、页面转场与展开 / 收起动画
- 横屏版与 3:2 平板适配：横屏双栏布局（首页、生成设置、结果页、字库编辑、AI 设置），结果页右侧为统计 / 导出面板，点「Aa」切换为阅读设置
- 手机横屏保持单栏并限制内容宽度；旋转 / 分屏不重建 Activity，输入、滚动位置与朗读进度不中断

### 隐私与安全
- 仅申请 `INTERNET` 权限；`android:allowBackup="false"`
- API Key 使用 Android Keystore 生成的 AES-256-GCM 密钥加密后保存在本机，不写入日志、不随系统备份导出
- 默认仅允许 HTTPS；仅对模拟器回环地址（`10.0.2.2` / `127.0.0.1` / `localhost`）放行明文联调
- 无账号、无云同步、无广告、无统计 SDK；源码中无任何日志输出
- 田字格卡片与组词词库完全离线：组词只读取 APK 内置的 `assets/words/ci_ku.json`，运行期不联网、不分词、不新增权限（不申请录音等权限）
- 内置安全禁词过滤（中文 50+ 词、英文 70+ 词元），命中即判不通过并重试
- 不收集任何儿童个人信息

---

## 界面截图

| 平板横屏首页（双栏） | 平板横屏结果页（左正文 + 右统计导出） |
|---|---|
| ![平板横屏首页](docs/land-tablet-home.png) | ![平板横屏结果页](docs/land-tablet-result.png) |

| 横屏结果页 · 阅读设置 | 平板横屏朗读（逐字高亮） |
|---|---|
| ![横屏阅读设置](docs/land-tablet-result-settings.png) | ![平板横屏朗读](docs/land-tablet-playing.png) |

| 竖屏首页 | 带拼音 / 音标阅读 |
|---|---|
| ![竖屏首页](docs/ui-home.png) | ![阅读页](docs/m4-zh-allow.png) |

| 朗读控制条 | 导出 PDF 预览 |
|---|---|
| ![朗读控制条](docs/tts-reader.png) | ![导出 PDF](docs/m5-export-zh-pdf-p1.png) |

| 字库页田字格卡片（朗读） | 只给字库外文字加下划线 |
|---|---|
| ![字库页田字格卡片](docs/feat7-card-speak.png) | ![字库外下划线](docs/feat7-read-out.png) |

| 首页字库卡片（单击直接进入） | 字库编辑页「选字删除」模式 |
|---|---|
| ![首页字库](docs/feat8-home.png) | ![选字删除模式](docs/feat8-delete-mode.png) |

> 更多截图（各里程碑、横屏 / 平板、UI 动效、TTS 降级提示等）见 [`docs/`](docs/)。

---

## 快速开始

### 直接安装
从 GitHub Releases 下载 `app-release.apk` 安装（Android 8.0+）。

### 从源码构建
环境：Android Studio（自带 JBR 25）或 JDK 17+、Android SDK Platform 37、Build-Tools 36.0.0。

```powershell
# 调试包
.\gradlew.bat assembleDebug
# 正式包（读取根目录 keystore.properties 签名，缺失时产出未签名包）
.\gradlew.bat assembleRelease
# 单元测试
.\gradlew.bat testDebugUnitTest
```

- `gradle.properties` 中的 `org.gradle.java.home` 是原开发机的 Android Studio JBR 路径，换机器请改成自己的 JDK 路径或删除该行并设置 `JAVA_HOME`。
- `gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl` 指向腾讯云镜像（Gradle 9.6.0），可按需改回官方源。
- release 签名文件与口令文件（`keystore.properties`、`*.jks`）已列入 `.gitignore`，不会提交到仓库。

### 配置 AI 接口
打开 App → 首页「设置」→ AI 设置：选择服务商预设或填写 Base URL / API Key / 模型名 → 保存 → 测试连接。
支持所有 OpenAI 兼容接口（OpenAI、DeepSeek、通义千问、MiniMax、智谱开放平台、Kimi 等）。API Key 仅保存在本机。

---

## 使用流程

1. 首页「＋ 新建字库」，选择中文 / 英文，输入、批量粘贴或导入文本文件
2. 点「生成阅读」，选择语言、字库、生成类型、篇幅、是否允许字库外内容与主题
3. 等待生成（校验不通过会自动重试），进入结果页：阅读、朗读（逐字高亮）、调整排版与主题、导出 PDF / 图片 / 打印
4. 历史记录里可随时回看或删除

---

## 字库导入格式

「导入文件」「批量粘贴」「添加」走同一套纯文本提取规则，没有固定模板，也不解析 CSV 列：

- 文件类型：`text/*`（txt / csv / md 等），按普通文本读取
- 编码：**UTF-8**（带不带 BOM 均可）；GBK / ANSI 请先另存为 UTF-8
- 中文库：提取文本中所有汉字单字（CJK 统一表意文字，含扩展 A/B 区、兼容表意文字），标点、空格、数字、字母、拼音全部忽略，按首次出现顺序追加
- 英文库：提取单词 `[A-Za-z]+(?:['’\-][A-Za-z]+)*`（允许词内撇号 / 连字符，如 `don't`、`ice-cream`），小写去重，展示保留首次出现拼写
- 去重：与文件内重复、与库内已有条目重复的都会跳过，导入完成后提示「本次新增 X 条，去重 Y 条」

示例：

```
# 中文库导入
春天来了，小鸟在天上飞。花园里的花朵笑了。
→ 春 天 来 了 小 鸟 在 上 飞 花 园 里 的 朵 笑

# 英文库导入
I don't like ice-cream. Apple, apple, banana!
→ I, don't, like, ice-cream, Apple, banana
```

> 注意：按字库语言提取，文件内容不会被自动识别语言；往中文库导入纯英文文件会得到 0 条。

---

## 组词词库与字体（构建期工具）

- **字体**：`app/src/main/res/font/wenkai_gb.ttf` 为霞鹜文楷 GB 轻便版 Regular 整包（约 13.3 MB，SIL OFL 1.1），许可原文保留在 `app/src/main/assets/fonts/OFL.txt`。Compose 通过 `Font(R.font.wenkai_gb)` 直接加载，不子集化、不动态下载、不依赖系统楷体。
- **组词词库**：运行期只读取 `app/src/main/assets/words/ci_ku.json`（结构 `{"字":["词1","词2",...]}`，数组已按词频降序），首次访问在 IO 线程解析并缓存。当前仓库内的完整词库由 `thuocl/` 下 9 个 THUOCL 分类词表（129,799 行、84,950 个唯一词）生成：**5,339 字 / 64,702 条组词，约 886 KB**，首次解析为百毫秒级；若补齐 THUOCL 全部分类词表重新生成，完整词库约 2–4 MB。运行期只做「读 JSON + 合并」，不分词、不联网。
- **词库生成脚本**（构建期 Python 工具，不进 App 运行期、不打进 APK）：

```powershell
# 1) 下载 THUOCL 分类词表（每行「词<TAB>词频DF」，UTF-8），放到 thuocl/ 目录
#    来源：https://github.com/thunlp/THUOCL
# 2) 生成完整组词词库（词长 2~4、纯中文、过滤不适龄词、非首字也可查、每字最多 24 个）
python scripts/build_ci_ku.py --dict thuocl --out app/src/main/assets/words/ci_ku.json --also-index-nonhead
# 可选优化：从字库数据库导出用字，只生成字库用字的精简词库（主线不依赖）
python scripts/export_library_chars.py --db kids_reader.db --out my_library_chars.txt
python scripts/build_ci_ku.py --dict thuocl --out app/src/main/assets/words/ci_ku.json --keep-chars my_library_chars.txt
```

- 常用参数：`--dict`（文件或目录，可多次传入）、`--format thuocl`、`--out`、`--max-per-char 24`、`--min-word-len 2`、`--max-word-len 4`、`--also-index-nonhead`、`--keep-chars`（可选）。脚本运行结束会在 stderr 打印「生成 X 字 / Y 条组词」。

---

## 技术栈

| 项 | 选型 |
|---|---|
| 语言 / UI | Kotlin 2.4.20 + Jetpack Compose（BOM 2026.09.00）+ Material 3 |
| 构建 | AGP 9.5.3（内置 Kotlin）、Gradle 9.6.0、compileSdk / targetSdk 37、minSdk 26 |
| 本地数据库 | 手写 `SQLiteOpenHelper`（library / entry / history，v1→v2 迁移保留旧字库） |
| 轻量配置 | DataStore Preferences（阅读偏好、语速 / 音调、AI 配置、当前字库） |
| 密钥存储 | Android Keystore AES-256-GCM（手写 `SecureKeyStore`，不引入已弃用的 security-crypto） |
| 网络 | OkHttp 5 + kotlinx.serialization（OpenAI 兼容接口，仅 HTTPS） |
| 朗读 | Android 系统 `TextToSpeech` + `UtteranceProgressListener.onRangeStart` |
| 导出 | `PdfDocument` 自绘 A4 多页 / `Bitmap` 长图 / 系统 `PrintManager`，与屏幕共用排版引擎 |
| 测试 | JUnit 4（JVM 单元测试 152 项） |

---

## 项目结构

```
kids-font-reader/
├─ app/src/main/java/com/kidsreader/app/
│  ├─ ai/            # OpenAI 兼容客户端、URL 归一化与错误分类
│  ├─ core/
│  │  ├─ layout/     # AnnotatedDocument 构建 + 两遍排版引擎（屏幕与导出共用）
│  │  ├─ text/       # 拼音（多音词表 + ICU）、IPA（词典 + 模型）与文本归一化
│  │  ├─ tts/        # 系统 TTS 封装（分块、高亮、暂停 / 调速）
│  │  └─ model/      # 字库、阅读偏好、历史等数据模型
│  ├─ data/          # SQLite 仓库、DataStore、Keystore 密钥存储
│  ├─ domain/        # Prompt 编译、输出解析、确定性校验器、安全禁词、生成引擎
│  ├─ export/        # PDF / 图片 / 打印导出与分页
│  └─ ui/            # Compose 页面（library / generate / reader / character / history / settings / theme）
├─ app/src/main/assets/
│  ├─ fonts/OFL.txt  # 霞鹜文楷 GB 字体许可（SIL OFL 1.1）
│  └─ words/ci_ku.json # 组词词库（构建期生成）
├─ scripts/          # 构建期 Python 工具（THUOCL 转词库、导出字库用字）
├─ app/src/test/     # JVM 单元测试（152 项）
├─ docs/             # 开发过程截图与导出样例
├─ PLAN.md           # 技术方案、里程碑与验收记录（M0–M9）
└─ CHANGELOG.md      # 版本更新日志
```

---

## 文档

- [`PLAN.md`](PLAN.md)：需求对照、技术选型、里程碑 M0–M9 的实现与验收记录
- [`CHANGELOG.md`](CHANGELOG.md)：版本更新日志（v1.1.0 内容可直接作为 GitHub Release 说明）
- [`docs/`](docs/)：各阶段界面截图、导出 PDF / PNG 样例

---

## 已知限制

- 生成质量取决于你配置的模型；客户端校验器只能保证字库外比例、篇幅、禁词与对齐等确定性规则，不能保证文采。
- 英文 / 中英混排的真实朗读在模拟器上未实测，仅由单元测试覆盖分段与 Locale 映射；中文长文已实测。
- 系统朗读依赖设备自带的 TTS 引擎与语音数据，未安装时按提示引导去系统设置安装。
- 图片导出单张上限 10000px，超长内容请使用 PDF 导出。
- 3:2 平板横屏通过模拟器修改分辨率 / 密度模拟验证，尚未在真实平板硬件上实测。

---

## 许可证

本项目源码以 [MIT License](LICENSE) 开源，Copyright (c) 2026-2027 augold2013。你可以自由使用、复制、修改、合并、发布、分发、再许可和/或销售本项目的软件副本，但需保留上述版权声明与许可声明。

### 第三方组件与数据

- **霞鹜文楷 GB 字体**：`app/src/main/res/font/wenkai_gb.ttf` 为霞鹜文楷 GB 轻便版整包，依 **SIL Open Font License 1.1** 授权，版权归 LXGW 及 The Klee Project Authors 所有；许可原文见 [`app/src/main/assets/fonts/OFL.txt`](app/src/main/assets/fonts/OFL.txt)。该字体许可独立于本项目源码的 MIT 许可证。
- **组词词库**：`app/src/main/assets/words/ci_ku.json` 由 `scripts/build_ci_ku.py` 基于 THUOCL 分类词表构建生成；THUOCL 数据的版权与使用条款归其原作者（清华大学自然语言处理与社会人文计算实验室等）所有，再分发或商用请遵循 THUOCL 原始许可。
- **AI 服务**：应用本身不内置任何 AI 模型或 API Key，用户需自行配置兼容 OpenAI 接口的服务商，并遵守对应服务商的条款与隐私政策。
