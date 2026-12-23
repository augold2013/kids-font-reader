package com.kidsreader.app.domain

import com.kidsreader.app.ai.AiConfig
import com.kidsreader.app.ai.AiError
import com.kidsreader.app.ai.AiException
import com.kidsreader.app.ai.ChatCompleter
import com.kidsreader.app.core.model.Language
import kotlinx.coroutines.CancellationException

/**
 * 生成编排：调用模型 -> 解析 JSON -> 客户端校验 -> 不通过则把具体原因回灌 Prompt 重试。
 * 最多 [MAX_ATTEMPTS] 次；仍不达标时返回 [GenerationOutcome.Failed]（不静默放宽条件）。
 */
class GenerationEngine(private val client: ChatCompleter) {

    suspend fun generate(
        request: GenRequest,
        config: AiConfig,
        apiKey: String,
        maxAttempts: Int = MAX_ATTEMPTS,
    ): GenerationOutcome {
        if (request.entries.isEmpty()) {
            return GenerationOutcome.Error(request, com.kidsreader.app.ai.AiError.NotConfigured("字库是空的，请先添加内容"))
        }
        var feedback: List<String> = emptyList()
        var lastOutput: ParsedOutput? = null
        var lastReport: ValidationReport? = null
        var lastIssues: List<String> = emptyList()

        for (attempt in 1..maxAttempts) {
            val messages = PromptBuilder.build(request, feedback)
            val raw = try {
                client.chat(
                    config = config,
                    apiKey = apiKey,
                    messages = messages,
                    maxTokens = computeMaxTokens(request),
                    jsonMode = true,
                )
            } catch (e: AiException) {
                // 模型返回空内容（如 DeepSeek JSON 模式把非 JSON 输出替换为空格）：把原因回灌后自动重试，
                // 仍失败再返回错误；其余错误（Key 无效、额度不足等）直接返回，不浪费重试次数。
                if (e.error is AiError.EmptyResponse && attempt < maxAttempts) {
                    feedback = listOf(
                        "上一次模型返回了空内容。请直接输出一个合法 JSON 对象（包含 title、body、readings 字段），" +
                            "不要输出任何解释文字或 Markdown 代码块，字符串内不要出现真实换行。",
                    )
                    continue
                }
                return GenerationOutcome.Error(request, e.error)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 兜底：任何未预期的异常都转成可展示的错误，不让 App 崩溃
                return GenerationOutcome.Error(
                    request,
                    AiError.Unknown(null, "调用模型时出现未预期的异常：${e.message ?: e.javaClass.simpleName}"),
                )
            }

            when (val parsed = OutputParser.parse(raw, request.language)) {
                is OutputParser.Result.Error -> {
                    lastIssues = listOf("上一次输出无法解析为约定的 JSON（${parsed.message}）。请只输出一个合法的 JSON 对象，字段为 title、body、readings。")
                    feedback = lastIssues
                    lastOutput = null
                    lastReport = null
                }

                is OutputParser.Result.Ok -> {
                    val report = GeneratorValidator.validate(request, parsed.output)
                    lastOutput = parsed.output
                    lastReport = report
                    if (report.passed) {
                        return GenerationOutcome.Success(request, parsed.output, report, attempt)
                    }
                    lastIssues = report.issues.map { it.message }
                    feedback = lastIssues
                }
            }
        }
        return GenerationOutcome.Failed(
            request = request,
            output = lastOutput,
            report = lastReport,
            issues = lastIssues,
            attempts = maxAttempts,
        )
    }

    companion object {
        const val MAX_ATTEMPTS = 3

        /** 按目标篇幅估算 max_tokens：中文约 1 字 1.5–2 token，英文约 1 词 2 token，再留 JSON 与余量。 */
        fun computeMaxTokens(req: GenRequest): Int {
            val base = when (req.lengthUnit) {
                LengthUnit.CHARS -> req.targetValue * 3
                LengthUnit.WORDS -> req.targetValue * 4
                LengthUnit.SENTENCES ->
                    if (req.language == Language.ZH) req.targetValue * 70 else req.targetValue * 30
            }
            return (base + 320).coerceIn(400, 4096)
        }
    }
}
