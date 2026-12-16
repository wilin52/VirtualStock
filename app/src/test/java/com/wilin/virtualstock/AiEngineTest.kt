package com.wilin.virtualstock

import com.wilin.virtualstock.ai.AiEngine
import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.Candle
import com.wilin.virtualstock.data.Factor
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.PricePoint
import com.wilin.virtualstock.data.ShortPosition
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.StockQuote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEngineTest {

    private fun quote(changePct: Double): StockQuote {
        val prev = 8.0
        val price = prev * (1 + changePct / 100)
        return StockQuote(
            code = "09911",
            name = "赤子城科技",
            price = price,
            prevClose = prev,
            open = prev,
            high = price * 1.01,
            low = prev * 0.995,
            change = price - prev,
            changePct = changePct,
            volume = 4_000_000,
            turnover = 34_000_000.0,
            totalShares = 1_000_000_000.0,
            lotSize = 2000
        )
    }

    private fun risingCandles(): List<Candle> = (1..30).map { i ->
        val base = 7.0 + i * 0.06
        Candle(
            time = "2026-11-${(i % 28 + 1).toString().padStart(2, '0')}",
            open = base - 0.02,
            close = base,
            high = base + 0.05,
            low = base - 0.05,
            volume = 2_000_000
        )
    }

    private fun fallingCandles(): List<Candle> = (1..30).map { i ->
        val base = 10.0 - i * 0.06
        Candle(
            time = "2026-11-${(i % 28 + 1).toString().padStart(2, '0')}",
            open = base + 0.02,
            close = base,
            high = base + 0.05,
            low = base - 0.05,
            volume = 2_000_000
        )
    }

    private fun buyFlow(price: Double): List<PricePoint> = (1..30).map { i ->
        PricePoint(
            time = "%02d:%02d".format(9 + i / 60, i % 60),
            price = price + i * 0.01,
            volume = i * 100_000L,
            amount = 0.0
        )
    }

    private fun positiveNews(): List<NewsItem> = listOf(
        NewsItem("中国推出消费刺激政策，港股回暖", "测试", "", System.currentTimeMillis(), "中国政策"),
        NewsItem("公司宣布回购并上调盈利指引", "测试", "", System.currentTimeMillis(), "个股")
    )

    @Test
    fun `bullish setup produces buy or hold with positive score`() {
        val analysis = AiEngine.analyze(
            quote = quote(5.0),
            minute = buyFlow(8.2),
            candles = risingCandles(),
            macro = MacroData(
                us10y = 4.0,
                us10yChangeBp = -8.0,
                fedRate = 3.0,
                fedChangeBp = -5.0,
                dollarIndex = 120.0,
                dollarChangePct = -0.5,
                isLive = true
            ),
            short = ShortPosition("09911", 10_000_000, 80_000_000.0, "2026-12-04", 1.0),
            news = positiveNews()
        )
        assertTrue(analysis.score > 0.15)
        assertTrue(analysis.signal == Signal.BUY || analysis.signal == Signal.HOLD)
        assertTrue(analysis.confidence in 45..92)
        assertEquals(8, analysis.factors.size)
    }

    @Test
    fun `bearish setup has negative score`() {
        val analysis = AiEngine.analyze(
            quote = quote(-5.0),
            minute = buyFlow(3.0).map { it.copy(price = 8.0 - it.price * 0.1) },
            candles = fallingCandles(),
            macro = MacroData(
                us10y = 5.1,
                us10yChangeBp = 18.0,
                fedRate = 5.0,
                fedChangeBp = 15.0,
                dollarIndex = 130.0,
                dollarChangePct = 0.9,
                isLive = true
            ),
            short = ShortPosition("09911", 90_000_000, 700_000_000.0, "2026-12-04", 9.0),
            news = listOf(
                NewsItem("监管调查与关税风险升温，港股承压", "测试", "", System.currentTimeMillis(), "中国政策"),
                NewsItem("公司亏损扩大，遭机构减持", "测试", "", System.currentTimeMillis(), "个股")
            )
        )
        assertTrue(analysis.score < 0)
        assertTrue(analysis.signal == Signal.SELL || analysis.signal == Signal.HOLD)
    }

    @Test
    fun `analysis always reports risk and data quality`() {
        val analysis = AiEngine.analyze(
            quote = quote(0.0),
            minute = emptyList(),
            candles = emptyList(),
            macro = MacroData(isLive = false),
            short = null,
            news = emptyList()
        )
        assertTrue(analysis.risks.isNotEmpty())
        assertTrue(analysis.dataQuality.contains("资讯"))
        assertTrue(analysis.summary.isNotBlank())
    }

    @Test
    fun `confirming factors count only factors aligned with the signal`() {
        val factors = listOf(
            Factor("momentum", "动量", "v", 0.50, "d"),
            Factor("flow", "买卖", "v", 0.30, "d"),
            Factor("technical", "技术", "v", 0.15, "d"),
            Factor("rates", "利率", "v", -0.20, "d"),
            Factor("dollar", "美元", "v", 0.05, "d")
        )
        val buy = AiAnalysis(
            signal = Signal.BUY, confidence = 70, score = 0.2, summary = "", factors = factors,
            actionPlan = "", risks = emptyList()
        )
        assertEquals(3, AiEngine.confirmingFactorCount(buy))
        val sell = buy.copy(signal = Signal.SELL)
        assertEquals(1, AiEngine.confirmingFactorCount(sell))
        assertEquals(0, AiEngine.confirmingFactorCount(buy.copy(signal = Signal.HOLD)))
    }
}
