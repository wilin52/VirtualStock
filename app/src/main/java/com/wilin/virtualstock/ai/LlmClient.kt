package com.wilin.virtualstock.ai

import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.AiApiStyle
import com.wilin.virtualstock.data.AiSettings
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.QaMessage
import com.wilin.virtualstock.data.QaRole
import com.wilin.virtualstock.data.ShortPosition
import com.wilin.virtualstock.data.StockQuote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Multi-provider LLM client. DeepSeek/Codex use OpenAI-compatible
 * chat/completions, Claude uses Anthropic Messages, Gemini uses generateContent.
 */
class LlmClient(private val settings: AiSettings) {

    private val style: AiApiStyle get() = settings.providerInfo.style
    private val model: String get() = settings.model.ifBlank { settings.providerInfo.defaultModel }
    private val base: String get() = settings.baseUrl.trim().trimEnd('/')

    suspend fun enhance(
        quote: StockQuote,
        local: AiAnalysis,
        macro: MacroData,
        short: ShortPosition?,
        news: List<NewsItem>
    ): AiAnalysis = withContext(Dispatchers.IO) {
        val system = "你是严谨的港股模拟盘研究助手。只根据用户提供的数据分析，不编造事实，" +
            "不承诺收益。输出必须是单个 JSON 对象，不要 Markdown。"
        val user = buildPrompt(quote, local, macro, short, news)
        val text = when (style) {
            AiApiStyle.OPENAI_COMPATIBLE -> {
                val body = JSONObject().apply {
                    put("model", model)
                    put("temperature", 0.2)
                    put("max_tokens", 900)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply { put("role", "system"); put("content", system) })
                        put(JSONObject().apply { put("role", "user"); put("content", user) })
                    })
                }
                val root = JSONObject(httpText(openAiEndpoint(), "POST", openAiHeaders(), body))
                root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                    ?: throw IllegalStateException("模型未返回内容")
            }
            AiApiStyle.ANTHROPIC -> anthropicText(system, JSONArray().apply {
                put(JSONObject().apply { put("role", "user"); put("content", user) })
            }, 900, 0.2)
            AiApiStyle.GEMINI -> geminiText(system, listOf(user))
        }
        applyRemote(local, text)
    }

    /** Ask the configured chat model a follow-up question about simulated orders/reviews. */
    suspend fun chat(history: List<QaMessage>, question: String, systemPrompt: String): String =
        withContext(Dispatchers.IO) {
            when (style) {
                AiApiStyle.OPENAI_COMPATIBLE -> {
                    val body = JSONObject().apply {
                        put("model", model)
                        put("temperature", 0.25)
                        put("max_tokens", 1000)
                        put("messages", JSONArray().apply {
                            put(JSONObject().apply { put("role", "system"); put("content", systemPrompt) })
                            history.takeLast(8).forEach { m ->
                                put(JSONObject().apply {
                                    put("role", if (m.role == QaRole.USER) "user" else "assistant")
                                    put("content", m.text)
                                })
                            }
                            put(JSONObject().apply { put("role", "user"); put("content", question) })
                        })
                    }
                    val root = JSONObject(httpText(openAiEndpoint(), "POST", openAiHeaders(), body))
                    val content = root.optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("message")?.optString("content")?.trim().orEmpty()
                    if (content.isBlank()) throw IllegalStateException("模型未返回内容")
                    content
                }
                AiApiStyle.ANTHROPIC -> {
                    val messages = JSONArray().apply {
                        history.takeLast(8).forEach { m ->
                            put(JSONObject().apply {
                                put("role", if (m.role == QaRole.USER) "user" else "assistant")
                                put("content", m.text)
                            })
                        }
                        put(JSONObject().apply { put("role", "user"); put("content", question) })
                    }
                    anthropicText(systemPrompt, messages, 1000, 0.25)
                }
                AiApiStyle.GEMINI -> {
                    val parts = history.takeLast(8).map { m ->
                        m.role to m.text
                    } + (QaRole.USER to question)
                    geminiChatText(systemPrompt, parts)
                }
            }
        }

    /**
     * OpenAI-compatible function-calling loop. Providers that do not expose the
     * same tools format throw here, so the caller falls back to app-side
     * retrieval followed by a normal chat call.
     */
    suspend fun chatWithTools(
        history: List<QaMessage>,
        question: String,
        systemPrompt: String,
        tools: JSONArray,
        executeTool: suspend (name: String, arguments: String) -> String
    ): String = withContext(Dispatchers.IO) {
        if (style != AiApiStyle.OPENAI_COMPATIBLE) {
            throw IllegalStateException("当前服务商暂不支持工具调用，已回退应用在线查询")
        }
        val messages = JSONArray().apply {
            put(JSONObject().apply { put("role", "system"); put("content", systemPrompt) })
            history.takeLast(8).forEach { m ->
                put(JSONObject().apply {
                    put("role", if (m.role == QaRole.USER) "user" else "assistant")
                    put("content", m.text)
                })
            }
            put(JSONObject().apply { put("role", "user"); put("content", question) })
        }
        var lastContent = ""
        for (round in 0 until 4) {
            val body = JSONObject().apply {
                put("model", model)
                put("temperature", 0.25)
                put("max_tokens", 1000)
                put("messages", messages)
                put("tools", tools)
                put("tool_choice", "auto")
            }
            val message = JSONObject(httpText(openAiEndpoint(), "POST", openAiHeaders(), body))
                .optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                ?: throw IllegalStateException("模型未返回内容")
            val rawContent = message.opt("content")
            val content = if (rawContent == null || rawContent == JSONObject.NULL) {
                ""
            } else {
                rawContent.toString().trim()
            }
            lastContent = content
            val toolCalls = message.optJSONArray("tool_calls")
            if (toolCalls == null || toolCalls.length() == 0) {
                if (content.isBlank()) throw IllegalStateException("模型未返回内容")
                return@withContext content
            }
            messages.put(JSONObject().apply {
                put("role", "assistant")
                put("content", if (content.isBlank()) JSONObject.NULL else content)
                put("tool_calls", toolCalls)
            })
            for (i in 0 until toolCalls.length()) {
                val call = toolCalls.optJSONObject(i) ?: continue
                val callId = call.optString("id")
                val function = call.optJSONObject("function")
                val name = function?.optString("name").orEmpty()
                val arguments = function?.optString("arguments").orEmpty()
                val result = try {
                    executeTool(name, arguments)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "工具执行失败：${e.message ?: "未知错误"}"
                }
                messages.put(JSONObject().apply {
                    put("role", "tool")
                    put("tool_call_id", callId)
                    put("content", result)
                })
            }
        }
        if (lastContent.isNotBlank()) lastContent else throw IllegalStateException("模型工具调用次数过多")
    }

    /** List model IDs exposed by the configured provider. */
    suspend fun listModels(): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = when (style) {
                AiApiStyle.OPENAI_COMPATIBLE -> "$base/models"
                AiApiStyle.ANTHROPIC -> "$base/models"
                AiApiStyle.GEMINI -> "$base/models"
            }
            val headers = when (style) {
                AiApiStyle.OPENAI_COMPATIBLE -> openAiHeaders()
                AiApiStyle.ANTHROPIC -> anthropicHeaders()
                AiApiStyle.GEMINI -> geminiHeaders()
            }
            val root = JSONObject(httpText(url, "GET", headers))
            val dataArr = root.optJSONArray("data")
            val result = mutableListOf<String>()
            if (dataArr != null) {
                for (i in 0 until dataArr.length()) {
                    val id = dataArr.optJSONObject(i)?.optString("id").orEmpty()
                    if (id.isNotBlank()) result += id
                }
            } else {
                val modelsArr = root.optJSONArray("models")
                if (modelsArr != null) {
                    for (i in 0 until modelsArr.length()) {
                        val name = modelsArr.optJSONObject(i)?.optString("name").orEmpty()
                        val id = name.substringAfterLast("models/", name)
                        if (id.isNotBlank()) result += id
                    }
                }
            }
            result.distinct().sorted()
        }.getOrDefault(emptyList())
    }

    // ------------------------------------------------------------------ adapters

    private fun openAiEndpoint(): String =
        if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

    private fun openAiHeaders(): Map<String, String> = mapOf(
        "Authorization" to "Bearer ${settings.apiKey}"
    )

    private fun anthropicHeaders(): Map<String, String> = mapOf(
        "x-api-key" to settings.apiKey,
        "anthropic-version" to "2023-06-01"
    )

    private fun geminiHeaders(): Map<String, String> = mapOf(
        "x-goog-api-key" to settings.apiKey
    )

    private suspend fun anthropicText(
        system: String,
        messages: JSONArray,
        maxTokens: Int,
        temperature: Double
    ): String {
        val body = JSONObject().apply {
            put("model", model)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("system", system)
            put("messages", messages)
        }
        val root = JSONObject(httpText("$base/messages", "POST", anthropicHeaders(), body))
        val content = root.optJSONArray("content")?.optJSONObject(0)?.optString("text")?.trim().orEmpty()
        if (content.isBlank()) throw IllegalStateException("模型未返回内容")
        return content
    }

    private suspend fun geminiText(system: String, userParts: List<String>): String {
        val body = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().apply { put(JSONObject().apply { put("text", system) }) })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        userParts.forEach { put(JSONObject().apply { put("text", it) }) }
                    })
                })
            })
        }
        return geminiGenerate(body)
    }

    private suspend fun geminiChatText(system: String, parts: List<Pair<QaRole, String>>): String {
        val body = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().apply { put(JSONObject().apply { put("text", system) }) })
            })
            put("contents", JSONArray().apply {
                parts.forEach { (role, text) ->
                    put(JSONObject().apply {
                        put("role", if (role == QaRole.USER) "user" else "model")
                        put("parts", JSONArray().apply { put(JSONObject().apply { put("text", text) }) })
                    })
                }
            })
        }
        return geminiGenerate(body)
    }

    private suspend fun geminiGenerate(body: JSONObject): String {
        val url = "$base/models/$model:generateContent"
        val root = JSONObject(httpText(url, "POST", geminiHeaders(), body))
        val text = root.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
            ?.optString("text")?.trim().orEmpty()
        if (text.isBlank()) throw IllegalStateException("模型未返回内容")
        return text
    }

    private fun applyRemote(local: AiAnalysis, content: String): AiAnalysis {
        val json = JSONObject(extractJson(content))
        val summary = json.optString("summary", local.summary).ifBlank { local.summary }
        val action = json.optString("action", local.actionPlan).ifBlank { local.actionPlan }
        val reasons = json.optJSONArray("key_reasons").toStringList()
        val risks = json.optJSONArray("risks").toStringList()
        val remoteFactors = json.optJSONObject("factor_scores")
        val factors = local.factors.map { factor ->
            val remoteFactorScore = remoteFactors?.optDouble(factor.key, Double.NaN) ?: Double.NaN
            if (factor.available && remoteFactorScore.isFinite() && remoteFactorScore in -1.0..1.0) {
                factor.copy(
                    score = remoteFactorScore,
                    detail = "在线模型复核：${factor.detail}"
                )
            } else {
                // Use the deterministic local value when the model omits a factor.
                factor.copy(
                    score = if (factor.available) factor.score else 0.0,
                    detail = if (factor.available) {
                        "在线模型未提供有效评分，沿用本地评分；${factor.detail}"
                    } else {
                        "该因子数据缺失或质量不足，不参与评分；${factor.detail}"
                    }
                )
            }
        }
        val score = AiEngine.aggregateFactorScore(
            factors.associate { it.key to it.score },
            factors.filter { it.available }.map { it.key }.toSet()
        )
        val signal = AiEngine.signalForScore(score)
        val confidence = AiEngine.confidenceForScore(score)
        val remoteSummary = buildString {
            append(summary)
            if (reasons.isNotEmpty()) {
                append(" 关键依据：")
                append(reasons.take(3).joinToString("；"))
                append("。")
            }
        }
        return local.copy(
            signal = signal,
            confidence = confidence,
            score = score,
            summary = remoteSummary,
            factors = factors,
            actionPlan = action,
            risks = (risks + local.risks).distinct().take(6),
            model = "在线模型 · ${settings.providerInfo.label} · ${settings.model}"
        )
    }

    private suspend fun httpText(
        url: String,
        method: String,
        headers: Map<String, String>,
        body: JSONObject? = null
    ): String = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = body != null
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }
        try {
            if (body != null) {
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("模型接口 HTTP $status: ${text.take(160)}")
            }
            text
        } finally {
            connection.disconnect()
        }
    }

    private fun buildPrompt(
        quote: StockQuote,
        local: AiAnalysis,
        macro: MacroData,
        short: ShortPosition?,
        news: List<NewsItem>
    ): String = buildString {
        appendLine("请分析港股 ${quote.code} ${quote.name} 的短线走势，并给出 BUY/HOLD/SELL 建议。")
        appendLine("当前快照：现价 ${quote.price}，昨收 ${quote.prevClose}，涨跌幅 ${quote.changePct}%，")
        appendLine("日内高低 ${quote.high}/${quote.low}，成交额 ${quote.turnover}，换手率 ${quote.turnoverRate}%。")
        appendLine("宏观：10年期美债 ${macro.us10y}%（5日 ${macro.us10yChangeBp}bp），")
        appendLine("美联储有效利率 ${macro.fedRate}%，美元指数 ${macro.dollarIndex}（5日 ${macro.dollarChangePct}%），")
        appendLine("恒指 ${macro.hsi}（${macro.hsiChangePct}%）。")
        appendLine("SFC 淡仓：${short?.shares ?: "无数据"} 股，占已发行股本 ${short?.pctOfShares ?: "未知"}%，申报日 ${short?.reportDate ?: "无"}。")
        appendLine("本地引擎信号：${local.signal}，评分 ${local.score}，信号强度 ${local.confidence}/100。")
        appendLine("因子：")
        local.factors.forEach { appendLine("- ${it.label}: ${it.value}; 评分 ${it.score}; ${it.detail}") }
        appendLine("近3日新闻标题：")
        news.take(10).forEach { appendLine("- [${it.topic}] ${it.title} (${it.source})") }
        appendLine()
        appendLine("必须只输出 JSON：")
        appendLine("""{"factor_scores":{"momentum":-1到1,"flow":-1到1,"technical":-1到1,"rates":-1到1,"dollar":-1到1,"china":-1到1,"news":-1到1,"short":-1到1},"summary":"不超过120字的中文结论","key_reasons":["..."],"risks":["..."],"action":"不超过80字的中文操作计划"}""")
        appendLine("factor_scores 中每个分数必须是 -1 到 1 的数值。系统会使用统一权重汇总所有因子，再自动推导总分、信号与信号强度；不要输出总分、signal 或 confidence。对数据缺失或无法判断的因子不要猜测，省略该项。")
        appendLine("不要给出保证收益的表述。")
    }

    private fun extractJson(content: String): String {
        val fenced = content.replace("```json", "```")
        val start = fenced.indexOf('{')
        val end = fenced.lastIndexOf('}')
        if (start < 0 || end <= start) throw IllegalStateException("模型返回不是 JSON")
        return fenced.substring(start, end + 1)
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until length()) {
            val value = optString(i).trim()
            if (value.isNotBlank()) result += value
        }
        return result
    }
}
