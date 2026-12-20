package com.wilin.virtualstock

import com.sun.net.httpserver.HttpServer
import com.wilin.virtualstock.ai.AiEngine
import com.wilin.virtualstock.ai.LlmClient
import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.AiSettings
import com.wilin.virtualstock.data.Factor
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.StockQuote
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

class LlmClientScoreTest {

    @Test
    fun `online enhance consumes the model score and reports the online model`() = runBlocking {
        val content = """{"factor_scores":{"momentum":-0.52,"flow":-0.52,"technical":-0.52,"rates":-0.52,"dollar":-0.52,"china":-0.52,"news":-0.52,"short":-0.52},"summary":"在线结论","key_reasons":["技术转弱"],"risks":["波动"],"action":"谨慎"}"""
        val response = JSONObject().apply {
            put("choices", JSONArray().apply {
                put(JSONObject().apply {
                    put("message", JSONObject().apply { put("content", content) })
                })
            })
        }.toString()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.requestBody.readBytes()
            val bytes = response.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val settings = AiSettings(
                remoteEnabled = true,
                baseUrl = "http://127.0.0.1:${server.address.port}/v1",
                model = "mock-model",
                apiKey = "test-key"
            )
            val local = AiAnalysis(
                signal = Signal.BUY,
                confidence = 60,
                score = 0.20,
                summary = "本地结论",
                factors = listOf(
                    Factor("momentum", "动量", "v", 0.3, "d"),
                    Factor("flow", "买卖", "v", 0.3, "d"),
                    Factor("technical", "技术", "v", 0.3, "d"),
                    Factor("rates", "利率", "v", 0.3, "d"),
                    Factor("dollar", "美元", "v", 0.3, "d"),
                    Factor("china", "中国政策", "v", 0.3, "d"),
                    Factor("news", "个股资讯", "v", 0.3, "d"),
                    Factor("short", "淡仓", "v", 0.3, "d")
                ),
                actionPlan = "本地计划",
                risks = listOf("本地风险")
            )
            val quote = StockQuote(
                code = "09911", name = "赤子城科技", price = 8.46, prevClose = 8.63,
                open = 8.355, high = 8.60, low = 8.355, change = -0.17, changePct = -1.97,
                volume = 2_000_000, turnover = 17_000_000.0, lotSize = 2000
            )
            val result = LlmClient(settings).enhance(
                quote, local, MacroData(us10y = 4.3, us10yChangeBp = 2.0),
                null, emptyList()
            )
            assertEquals(Signal.SELL, result.signal)
            assertEquals(AiEngine.confidenceForScore(-0.52), result.confidence)
            assertEquals(-0.52, result.score, 0.0001)
            assertTrue(result.model.contains("在线模型"))
            assertTrue(result.summary.contains("在线结论"))
        } finally {
            server.stop(0)
        }
    }
}
