package com.kidsreader.app.domain

import com.kidsreader.app.core.model.Language
import com.kidsreader.app.core.text.TextNormalizer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * 客户端权威校验器：不信任模型自报的统计，全部在本地按已确认口径重算。
 *
 * 口径（PLAN §5.4）：
 * - 只统计正文，标点、空白、数字不计入分母；英文功能词白名单既不计入分母也不计入字库外。
 * - 字库外条目按「不同字/词」去重计数（同一个字库外字重复出现只算 1 个），分母仍是正文计分总字数/词数。
 * - 标题不计入比例，但「完全模式 / 0%」下标题中的字库外条目同样算不通过。
 * - 比例达标：目标为 0 时必须 out == 0；否则 out ≤ 目标个数 + max(1, 目标个数×25%)（「尽量少」原则）。
 * - 篇幅允许 ±15% 浮动；结尾必须自然完整。
 */
object GeneratorValidator {

    private val SENTENCE_SPLIT = Regex("[。！？!?…]+|\\.+(?=\\s|$)")

    fun validate(request: GenRequest, output: ParsedOutput): ValidationReport =
        when (request.language) {
            Language.ZH -> validateZh(request, output)
            Language.EN -> validateEn(request, output)
        }

    fun lengthRange(target: Int): IntRange {
        val t = target.coerceAtLeast(1)
        return max(1, floor(t * 0.85).toInt())..ceil(t * 1.15).toInt()
    }

    fun countSentences(text: String): Int =
        text.split(SENTENCE_SPLIT).count { seg -> seg.any { it.isLetterOrDigit() } }

    private fun endsCompletely(text: String): Boolean {
        val t = text.trim().trimEnd('”', '’', '"', '\'', '」', '』', '）', ')', '】', ']')
        if (t.isEmpty()) return false
        return t.last() in "。！？…!?."
    }

    private fun pct(v: Double): String = "%.1f%%".format(v * 100)

    private fun titleOutMap(units: List<String>, lib: Set<String>): LinkedHashMap<String, Int> {
        val map = LinkedHashMap<String, Int>()
        for (u in units) if (u !in lib) map[u] = (map[u] ?: 0) + 1
        return map
    }

    private fun validateZh(request: GenRequest, output: ParsedOutput): ValidationReport {
        val lib = request.entries.toHashSet()
        val bodyChars = TextNormalizer.scanZh(output.body)
        val titleChars = TextNormalizer.scanZh(output.title)
        val total = bodyChars.size
        val sentences = countSentences(output.body)

        val outMap = titleOutMap(bodyChars, lib)
        // 重复出现的字库外汉字只计一次（按不同字统计）
        val outCount = outMap.size
        val ratio = if (total > 0) outCount.toDouble() / total else 0.0

        val target = request.effectiveRatioTarget
        val targetCount = target * total
        val tol = max(1.0, targetCount * 0.25)
        val ratioMet = if (target <= 0.0) outCount == 0 else outCount <= targetCount + tol

        val issues = ArrayList<ValidationIssue>()

        val safety = SafetyFilter.zhHits(output.title + "\n" + output.body)
        if (safety.isNotEmpty()) {
            issues += ValidationIssue(
                "SAFETY",
                "内容包含不适合儿童的词语（${safety.joinToString("、")}），请改写为健康、积极、适合 6-12 岁儿童的内容。",
            )
        }

        val unitCount = when (request.lengthUnit) {
            LengthUnit.SENTENCES -> sentences
            LengthUnit.CHARS, LengthUnit.WORDS -> total
        }
        val range = lengthRange(request.targetValue)
        val lengthMet = unitCount in range
        if (!lengthMet) {
            issues += ValidationIssue(
                "LENGTH",
                "篇幅不符合要求：实际 $unitCount ${request.unitLabel}，要求约 ${request.targetValue} ${request.unitLabel}（允许 ${range.first}–${range.last} ${request.unitLabel}）。",
            )
        }

        if (!endsCompletely(output.body)) {
            issues += ValidationIssue("ENDING", "正文结尾不完整（没有以句号、问号或感叹号等结束），请在语义完整处自然收尾。")
        }

        if (!ratioMet) {
            val names = outMap.keys.take(12).joinToString("、")
            if (target <= 0.0) {
                issues += ValidationIssue(
                    "OUT_OF_LIBRARY",
                    "正文中有 $outCount 个不同的汉字不在字库内：$names。完全模式下正文的每一个汉字都必须来自字库，请改写这些字。",
                )
            } else {
                issues += ValidationIssue(
                    "RATIO",
                    "字库外汉字过多：不同汉字 $outCount 个（重复字只计一次）/ 正文共 $total 个（${pct(ratio)}），目标不超过 ${pct(target)}；请把超出目标、且不在字库内的汉字（$names）改掉或删减。",
                )
            }
        }

        val titleOut = titleOutMap(titleChars, lib)
        if (target <= 0.0 && titleOut.isNotEmpty()) {
            issues += ValidationIssue(
                "TITLE_OUT",
                "标题中有字库外汉字：${titleOut.keys.take(8).joinToString("、")}。请把标题改成全部由字库内汉字组成，或把 title 设为空字符串 \"\"。",
            )
        }

        val stats = GenStats(
            unitCount = unitCount,
            sentenceCount = sentences,
            countedTotal = total,
            outOfLibCount = outCount,
            ratio = ratio,
            targetRatio = target,
            ratioMet = ratioMet,
            lengthMet = lengthMet,
            titleOutCount = titleOut.size,
        )
        return ValidationReport(
            passed = issues.isEmpty(),
            issues = issues,
            stats = stats,
            bodyOutItems = outMap.map { (t, c) -> OutItem(t, c, output.readings[t]) },
            titleOutItems = titleOut.map { (t, c) -> OutItem(t, c, output.readings[t]) },
        )
    }

    private fun validateEn(request: GenRequest, output: ParsedOutput): ValidationReport {
        val lib = request.entries.map { it.lowercase() }.toHashSet()
        val tokens = TextNormalizer.scanEn(output.body)
        val titleTokens = TextNormalizer.scanEn(output.title)
        val sentences = countSentences(output.body)

        val countable = tokens.filter { it.first !in FunctionWords.EN }
        val total = countable.size
        val outMap = LinkedHashMap<String, Pair<String, Int>>() // norm -> (display, count)
        for ((norm, display) in countable) {
            if (norm !in lib) {
                val prev = outMap[norm]
                outMap[norm] = if (prev == null) display to 1 else prev.first to (prev.second + 1)
            }
        }
        val outCount = outMap.size // 重复出现的字库外单词只计一次（按不同单词统计）
        val ratio = if (total > 0) outCount.toDouble() / total else 0.0

        val target = request.effectiveRatioTarget
        val targetCount = target * total
        val tol = max(1.0, targetCount * 0.25)
        val ratioMet = if (target <= 0.0) outCount == 0 else outCount <= targetCount + tol

        val issues = ArrayList<ValidationIssue>()

        val safety = SafetyFilter.enHits(tokens)
        if (safety.isNotEmpty()) {
            issues += ValidationIssue(
                "SAFETY",
                "The content contains words that are not suitable for children (${safety.joinToString(", ")}). Rewrite it to be healthy and positive.",
            )
        }

        val unitCount = when (request.lengthUnit) {
            LengthUnit.SENTENCES -> sentences
            LengthUnit.WORDS, LengthUnit.CHARS -> tokens.size
        }
        val range = lengthRange(request.targetValue)
        val lengthMet = unitCount in range
        if (!lengthMet) {
            issues += ValidationIssue(
                "LENGTH",
                "Length mismatch: actual $unitCount ${request.unitLabel}(s), required about ${request.targetValue} (allowed ${range.first}-${range.last}).",
            )
        }

        if (!endsCompletely(output.body)) {
            issues += ValidationIssue("ENDING", "The text does not end with a complete sentence (missing . ! or ?). End it naturally.")
        }

        if (!ratioMet) {
            val names = outMap.values.take(12).joinToString(", ") { it.first }
            if (target <= 0.0) {
                issues += ValidationIssue(
                    "OUT_OF_LIBRARY",
                    "These words are not in the word library: $names. In strict mode every content word must come from the library (function words are exempt). Do not split words, misspell, or invent words.",
                )
            } else {
                issues += ValidationIssue(
                    "RATIO",
                    "Too many out-of-library words: $outCount distinct words (each distinct word counted once) out of $total content words (${pct(ratio)}), target at most ${pct(target)}. Replace or remove the extra words: $names.",
                )
            }
        }

        val titleCountable = titleTokens.filter { it.first !in FunctionWords.EN }
        val titleOutMap = LinkedHashMap<String, Pair<String, Int>>()
        for ((norm, display) in titleCountable) {
            if (norm !in lib) {
                val prev = titleOutMap[norm]
                titleOutMap[norm] = if (prev == null) display to 1 else prev.first to (prev.second + 1)
            }
        }
        if (target <= 0.0 && titleOutMap.isNotEmpty()) {
            issues += ValidationIssue(
                "TITLE_OUT",
                "The title contains out-of-library content words: ${titleOutMap.values.joinToString(", ") { it.first }}. Use only library words in the title, or set title to \"\".",
            )
        }

        val stats = GenStats(
            unitCount = unitCount,
            sentenceCount = sentences,
            countedTotal = total,
            outOfLibCount = outCount,
            ratio = ratio,
            targetRatio = target,
            ratioMet = ratioMet,
            lengthMet = lengthMet,
            titleOutCount = titleOutMap.size,
        )
        return ValidationReport(
            passed = issues.isEmpty(),
            issues = issues,
            stats = stats,
            bodyOutItems = outMap.map { (norm, v) -> OutItem(v.first, v.second, output.readings[norm] ?: output.readings[v.first]) },
            titleOutItems = titleOutMap.map { (norm, v) -> OutItem(v.first, v.second, output.readings[norm] ?: output.readings[v.first]) },
        )
    }
}
