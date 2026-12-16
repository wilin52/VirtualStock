package com.wilin.virtualstock.ai

import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.AiSettings
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.QaMessage
import com.wilin.virtualstock.data.QaRole
import com.wilin.virtualstock.data.ShortPosition
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.StockQuote
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Optional OpenAI-compatible chat completions client (DeepSeek compatible).
 * The key is supplied by the user and stored only in app-private preferences.
 */
class LlmClient(private val settings: AiSettings) {

    suspend fun enhance(
        quote: StockQuote,
        local: AiAnalysis,
        macro: MacroData,
        short: ShortPosition?,
        news: List<NewsItem>
    ): AiAnalysis = withContext(Dispatchers.IO) {
        val endpoint = settings.baseUrl.trim().trimEnd('/').let {
            if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
        }
        val body = JSONObject().apply {
            put("model", settings.model.ifBlank { "deepseek-chat" })
            put("temperature", 0.2)
            put("max_tokens", 900)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put(
                        "content",
                        "你是严谨的港股模拟盘研究助手。只根据用户提供的数据分析，不编造事实，" +
                            "不承诺收益。输出必须是单个 JSON 对象，不要 Markdown。"
                    )
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", buildPrompt(quote, local, macro, short, news))
                })
            })
        }
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 40_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer ${settings.apiKey}")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (status !in 200..299) {
                throw IllegalStateException("模型接口 HTTP $status: ${text.take(160)}")
            }
            val root = JSONObject(text)
            val content = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?: throw IllegalStateException("模型未返回内容")
            val json = JSONObject(extractJson(content))
            val signal = runCatching {
                Signal.valueOf(json.optString("signal", local.signal.name).uppercase())
            }.getOrDefault(local.signal)
            val confidence = json.optInt("confidence", local.confidence).coerceIn(30, 95)
            val rawScore = json.optDouble("score", local.score)
            val score = when {
                rawScore.isNaN() -> local.score
                abs(rawScore) > 1.0 -> (rawScore / 100.0).coerceIn(-1.0, 1.0)
                else -> rawScore.coerceIn(-1.0, 1.0)
            }
            val summary = json.optString("summary", local.summary).ifBlank { local.summary }
            val action = json.optString("action", local.actionPlan).ifBlank { local.actionPlan }
            val reasons = json.optJSONArray("key_reasons").toStringList()
            val risks = json.optJSONArray("risks").toStringList()
            val remoteSummary = buildString {
                append(summary)
                if (reasons.isNotEmpty()) {
                    append(" 关键依据：")
                    append(reasons.take(3).joinToString("；"))
                    append("。")
                }
            }
            local.copy(
                signal = signal,
                confidence = confidence,
                score = score,
                summary = remoteSummary,
                actionPlan = action,
                risks = (risks + local.risks).distinct().take(6),
                model = "在线模型 · ${settings.model}"
            )
        } finally {
            connection.disconnect()
        }
    }

    /** Ask the configured chat model a follow-up question about simulated orders/reviews. */
    suspend fun chat(history: List<QaMessage>, question: String, systemPrompt: String): String =
        withContext(Dispatchers.IO) {
            val endpoint = settings.baseUrl.trim().trimEnd('/').let {
                if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
            }
            val body = JSONObject().apply {
                put("model", settings.model.ifBlank { "deepseek-chat" })
                put("temperature", 0.25)
                put("max_tokens", 1000)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    history.takeLast(8).forEach { message ->
                        put(JSONObject().apply {
                            put("role", if (message.role == QaRole.USER) "user" else "assistant")
                            put("content", message.text)
                        })
                    }
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", question)
                    })
                })
            }
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer ${settings.apiKey}")
                setRequestProperty("Accept", "application/json")
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (status !in 200..299) {
                    throw IllegalStateException("模型接口 HTTP $status")
                }
                val root = JSONObject(text)
                val content = root.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                    .orEmpty()
                if (content.isBlank()) throw IllegalStateException("模型未返回内容")
                content
            } finally {
                connection.disconnect()
            }
        }

    /**
     * OpenAI-compatible function-calling loop. The model decides which online
     * data tools to call; the app executes them and returns the results.
     */
    suspend fun chatWithTools(
        history: List<QaMessage>,
        question: String,
        systemPrompt: String,
        tools: JSONArray,
        executeTool: suspend (name: String, arguments: String) -> String
    ): String = withContext(Dispatchers.IO) {
        val endpoint = settings.baseUrl.trim().trimEnd('/').let {
            if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
        }
        val messages = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            })
            history.takeLast(8).forEach { message ->
                put(JSONObject().apply {
                    put("role", if (message.role == QaRole.USER) "user" else "assistant")
                    put("content", message.text)
                })
            }
            put(JSONObject().apply {
                put("role", "user")
                put("content", question)
            })
        }
        var lastContent = ""
        for (round in 0 until 4) {
            val body = JSONObject().apply {
                put("model", settings.model.ifBlank { "deepseek-chat" })
                put("temperature", 0.25)
                put("max_tokens", 1000)
                put("messages", messages)
                put("tools", tools)
                put("tool_choice", "auto")
            }
            val message = postChat(endpoint, body)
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

    private suspend fun postChat(endpoint: String, body: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer ${settings.apiKey}")
                setRequestProperty("Accept", "application/json")
            }
            try {
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (status !in 200..299) {
                    throw IllegalStateException("模型接口 HTTP $status")
                }
                val root = JSONObject(text)
                root.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?: throw IllegalStateException("模型未返回内容")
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
        appendLine("本地引擎信号：${local.signal}，评分 ${local.score}，置信度 ${local.confidence}%。")
        appendLine("因子：")
        local.factors.forEach { appendLine("- ${it.label}: ${it.value}; 评分 ${it.score}; ${it.detail}") }
        appendLine("近3日新闻标题：")
        news.take(10).forEach { appendLine("- [${it.topic}] ${it.title} (${it.source})") }
        appendLine()
        appendLine("必须只输出 JSON：")
        appendLine("""{"signal":"BUY|HOLD|SELL","confidence":0-100,"score":-1到1,"summary":"不超过120字的中文结论","key_reasons":["..."],"risks":["..."],"action":"不超过80字的中文操作计划"}""")
        appendLine("score 为综合评分，范围 -1 到 1；signal 需与 score 一致：score≥0.18 才能为 BUY，score≤-0.18 才能为 SELL，否则为 HOLD。")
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
