package com.kidsreader.app.domain

import com.kidsreader.app.ai.ChatMessage
import com.kidsreader.app.core.model.Language
import kotlin.math.roundToInt

/**
 * 把 [GenRequest] 编译成强约束 Prompt：
 * system = 角色 + 适龄/安全红线；user = 类型、篇幅、用字规则、字库清单、主题、上一轮失败原因、JSON 输出契约。
 */
object PromptBuilder {

    private const val ZH_SYSTEM =
        "你是一位为 6-12 岁小学生编写中文阅读材料的儿童读物作者。内容必须健康、积极、适龄，" +
            "不得出现暴力、恐怖、血腥、色情、赌博、毒品、歧视、自伤等内容，" +
            "不得出现真实人名、学校名、住址等个人信息。你必须严格遵守用户的用字、篇幅与输出格式要求。" +
            "输出必须是一个合法的 json 对象，不要输出 JSON 以外的任何文字，不要使用 Markdown 代码块。"

    private const val EN_SYSTEM =
        "You are a children's reading author writing for primary school students aged 6-12. " +
            "All content must be healthy, positive and age-appropriate: no violence, horror, blood, sexual content, " +
            "gambling, drugs, discrimination or self-harm, and no real names, school names or addresses. " +
            "Strictly follow the word library, length and output format requirements. " +
            "Your entire output must be a single valid json object with no extra text and no Markdown code fences."

    fun build(request: GenRequest, feedback: List<String> = emptyList()): List<ChatMessage> {
        val system = if (request.language == Language.ZH) ZH_SYSTEM else EN_SYSTEM
        val user = if (request.language == Language.ZH) zhUser(request, feedback) else enUser(request, feedback)
        return listOf(ChatMessage("system", system), ChatMessage("user", user))
    }

    /** 开启了「标注拼音/音标」的字库内的全部条目。 */
    private fun annotatedEntries(req: GenRequest): List<String> =
        req.effectiveSources()
            .filter { it.annotate }
            .flatMap { it.entries }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun zhUser(req: GenRequest, feedback: List<String>): String = buildString {
        val range = GeneratorValidator.lengthRange(req.targetValue)
        appendLine("请按以下要求写一篇中文阅读材料。")
        appendLine()
        appendLine(
            "【生成类型】" + if (req.genType == GenType.SENTENCE) {
                "单句：只写一句完整、通顺的话，title 填空字符串 \"\"。"
            } else {
                "文章：由若干句组成的一段或几段短文，需要一个简短、贴切的标题。"
            },
        )
        val lengthText = when (req.lengthUnit) {
            LengthUnit.SENTENCES -> "约 ${req.targetValue} 句话（允许 ${range.first}–${range.last} 句）"
            LengthUnit.CHARS, LengthUnit.WORDS -> "约 ${req.targetValue} 个汉字（允许 ${range.first}–${range.last} 个）"
        }
        appendLine("【篇幅】$lengthText。以句号、问号或感叹号自然结束，不得截断句子。")

        val target = req.effectiveRatioTarget
        val needAnnotated = annotatedEntries(req)
        if (target <= 0.0) {
            appendLine(
                "【用字规则｜完全模式】只能使用【允许字库】中出现的汉字；标点符号和阿拉伯数字不受限制。" +
                    "正文和标题中的每一个汉字都必须在字库内。不得用同义字替换来绕过限制。",
            )
            if (needAnnotated.isEmpty()) {
                appendLine("【readings】固定输出空对象 {}。")
            } else {
                appendLine(
                    "【readings】为以下需要标注拼音的字库内汉字给出带声调的拼音（多音字按语境取正确读音），" +
                        "其余字不要放进 readings：${needAnnotated.joinToString("")}。",
                )
            }
        } else {
            appendLine(
                "【用字规则｜允许少量字库外汉字】正文中字库外汉字的目标占比不超过 ${(target * 100).roundToInt()}%" +
                    "（不同的字库外汉字数 ÷ 正文汉字总数，标点不算，同一个字重复出现只计一次）。越少越好，不要为凑比例而硬塞字库外的字。" +
                    "必须优先使用最常见、最简单、6-12 岁儿童熟悉的字库外汉字。不得用同义字替换绕过限制。",
            )
            appendLine("【标题】标题中的字库外汉字不计入比例，但也尽量使用字库内汉字。")
            appendLine(
                "【readings】为正文和标题中每一个「不在字库内」的汉字给出带声调的拼音（多音字按语境取正确读音），" +
                    "字库内的汉字不要放进 readings。例如 {\"蚂\":\"mǎ\",\"粒\":\"lì\"}。",
            )
            if (needAnnotated.isNotEmpty()) {
                appendLine(
                    "【readings｜字库内标注】另外，为以下开启了拼音标注的字库内汉字也给出带声调的拼音：" +
                        needAnnotated.joinToString("") + "。",
                )
            }
        }

        if (req.topic.isNotBlank()) {
            appendLine("【主题或关键词】${req.topic.trim()}（围绕它来写，但用字约束优先；不要出现真实个人信息）")
        }
        appendLine()
        appendLine("【允许字库】（共 ${req.entries.size} 个汉字，只能用这些汉字）")
        appendLine(req.entries.joinToString(""))
        if (feedback.isNotEmpty()) {
            appendLine()
            appendLine("【上一版未通过的原因】请逐条修正，不要重复同样的错误：")
            feedback.forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("【输出格式】只输出一个 JSON 对象，不要 Markdown 代码块，不要任何解释文字；字符串内不要出现真实换行，换行请写成 \\n：")
        appendLine("{\"title\":\"标题或空字符串\",\"body\":\"正文，段落之间用换行符 \\n 分隔\",\"readings\":{}}")
    }

    private fun enUser(req: GenRequest, feedback: List<String>): String = buildString {
        val range = GeneratorValidator.lengthRange(req.targetValue)
        appendLine("Write an English reading passage for primary school children following these requirements:")
        appendLine()
        appendLine(
            "【Type】" + if (req.genType == GenType.SENTENCE) {
                "Single sentence: write exactly one complete, natural sentence and set title to \"\"."
            } else {
                "Article: one or more short paragraphs with a short, fitting title."
            },
        )
        val lengthText = when (req.lengthUnit) {
            LengthUnit.SENTENCES -> "about ${req.targetValue} sentences (allowed ${range.first}-${range.last})"
            LengthUnit.WORDS, LengthUnit.CHARS -> "about ${req.targetValue} words (allowed ${range.first}-${range.last})"
        }
        appendLine("【Length】$lengthText. End naturally with a period, question mark or exclamation mark; never cut a sentence.")
        appendLine("【Grammar】Use correct, natural English grammar and vocabulary suitable for ages 6-12.")

        val target = req.effectiveRatioTarget
        val needAnnotated = annotatedEntries(req)
        if (target <= 0.0) {
            appendLine(
                "【Word rules | strict mode】Only use words from the ALLOWED WORD LIBRARY below, plus the function words " +
                    "listed here which are always free: ${FunctionWords.EN_PROMPT_LIST}. " +
                    "Every other word in the body and title must be in the library. " +
                    "Do not split words, misspell words, or invent words.",
            )
            if (needAnnotated.isEmpty()) {
                appendLine("【readings】Always output an empty object {}.")
            } else {
                appendLine(
                    "【readings】For every word in the body or title that is one of these library words needing annotation, " +
                        "give its IPA transcription (${req.ipaAccent.promptDescription}) in readings, e.g. {\"apple\":\"ˈæp.əl\"}. " +
                        "Other library words must not be included in readings. Words: ${needAnnotated.joinToString(", ")}.",
                )
            }
        } else {
            appendLine(
                "【Word rules | small allowance】At most ${(target * 100).roundToInt()}% of the content words in the body may be outside the library " +
                    "(distinct out-of-library words ÷ content words, excluding punctuation and function words; each distinct out-of-library word is counted once no matter how often it repeats). " +
                    "Use as few as possible; prefer the simplest, most common words children know. " +
                    "Do not split words, misspell words, or invent words. " +
                    "These function words are always free and never counted: ${FunctionWords.EN_PROMPT_LIST}.",
            )
            appendLine("【Title】Out-of-library words in the title do not count toward the ratio, but prefer library words there too.")
            appendLine(
                "【readings】For every word in the body or title that is NOT in the library, give its IPA transcription " +
                    "(${req.ipaAccent.promptDescription}) in readings, e.g. {\"apple\":\"ˈæp.əl\"}. " +
                    "Do not include library words in readings.",
            )
            if (needAnnotated.isNotEmpty()) {
                appendLine(
                    "【readings | in-library annotation】Also give IPA transcriptions (${req.ipaAccent.promptDescription}) " +
                        "for these library words that need annotation: ${needAnnotated.joinToString(", ")}.",
                )
            }
        }

        if (req.topic.isNotBlank()) {
            appendLine("【Topic / keywords】${req.topic.trim()} (write about it, but the word rules come first; no real personal information)")
        }
        appendLine()
        appendLine("【ALLOWED WORD LIBRARY】(${req.entries.size} words; use these exactly as the content words)")
        appendLine(req.entries.joinToString(", "))
        if (feedback.isNotEmpty()) {
            appendLine()
            appendLine("【Problems in your previous version】Fix every one of them; do not repeat the same mistakes:")
            feedback.forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("【Output format】Output ONLY one JSON object. No Markdown code fences, no explanations. Do not put raw newlines inside strings; write them as \\n:")
        appendLine("{\"title\":\"title or empty string\",\"body\":\"body text, separate paragraphs with \\n\",\"readings\":{}}")
    }
}
