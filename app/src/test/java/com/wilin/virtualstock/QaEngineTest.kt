package com.wilin.virtualstock

import com.wilin.virtualstock.ai.QaContext
import com.wilin.virtualstock.ai.QaEngine
import com.wilin.virtualstock.ai.QaOptimizer
import com.wilin.virtualstock.ai.ReviewEngine
import com.wilin.virtualstock.data.AccountBook
import com.wilin.virtualstock.data.AccountKind
import com.wilin.virtualstock.data.AppData
import com.wilin.virtualstock.data.AutoTradeConfig
import com.wilin.virtualstock.data.AutoTradeLog
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Position
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QaEngineTest {

    private val quote = StockQuote(
        code = "00728",
        name = "中国电信",
        price = 4.455,
        prevClose = 4.350,
        open = 4.355,
        high = 4.480,
        low = 4.345,
        change = 0.105,
        changePct = 2.41,
        volume = 10_000_000,
        turnover = 44_000_000.0,
        lotSize = 2000
    )

    private val buyOrder = TradeRecord(
        id = "buy1",
        code = "00728",
        name = "中国电信",
        side = Side.BUY,
        quantity = 44_000,
        price = 4.445,
        gross = 195_580.0,
        fee = 271.29,
        net = -195_851.29,
        timestamp = 1_800_000_000_000,
        source = OrderSource.AUTO,
        note = "自动买入 · 评分 0.22 · 置信度 63%",
        costBasis = 195_851.29
    )

    private val buyLog = AutoTradeLog(
        id = "log1",
        code = "00728",
        message = "自动买入 中国电信 44000 股 @4.445，置信度 63%",
        timestamp = 1_800_000_000_000,
        action = "BUY",
        tradeId = "buy1",
        side = Side.BUY,
        quantity = 44_000,
        price = 4.445,
        reason = "AI 信号偏多（置信度 63%，评分 0.22）；买盘 66% · 卖盘 34%；价 > MA5；空仓建仓",
        signal = Signal.BUY,
        confidence = 63,
        score = 0.216
    )

    private fun data(
        aiBook: AccountBook = AccountBook(
            cash = 804_148.71,
            positions = mapOf("00728" to Position("00728", "中国电信", 44_000, 4.4511657)),
            orders = listOf(buyOrder),
            totalFees = 271.29
        ),
        manualBook: AccountBook = AccountBook(cash = 1_000_000.0)
    ): AppData = AppData(
        onboarded = true,
        initialCapital = 1_000_000.0,
        accounts = mapOf(AccountKind.AI to aiBook, AccountKind.MANUAL to manualBook),
        activeAccount = AccountKind.AI,
        autoConfigs = mapOf(
            "00728" to AutoTradeConfig(
                code = "00728", enabled = true, budgetHkd = 200_000.0,
                stopLossPct = 7.0, takeProfitPct = 14.0, minConfidence = 62
            )
        ),
        autoLogs = listOf(buyLog)
    )

    private fun context(
        data: AppData = data(),
        focusCode: String? = null,
        focusTradeId: String? = null
    ): QaContext {
        val review = ReviewEngine.review(
            aiBook = data.aiBook,
            manualBook = data.manualBook,
            initialCapital = data.initialCapital,
            autoLogs = data.autoLogs,
            quotes = mapOf("00728" to quote)
        )
        return QaContext(
            data = data,
            quotes = mapOf("00728" to quote),
            review = review,
            focusCode = focusCode,
            focusTradeId = focusTradeId
        )
    }

    @Test
    fun `why-buy answer cites the saved signal confidence and reason`() {
        val answer = QaEngine.answer("为什么买入中国电信？", context())
        assertTrue(answer.contains("买入"))
        assertTrue(answer.contains("偏多"))
        assertTrue(answer.contains("63%"))
        assertTrue(answer.contains("买盘 66%"))
        assertTrue(answer.contains("价 > MA5"))
        assertTrue(answer.contains("44,000"))
    }

    @Test
    fun `focused buy question explains this order`() {
        val answer = QaEngine.answer("为什么这笔买入？", context(focusCode = "00728", focusTradeId = "buy1"))
        assertTrue(answer.contains("成交价 4.445"))
        assertTrue(answer.contains("空仓"))
        assertTrue(answer.contains("自动策略"))
    }

    @Test
    fun `no-sell answer reports no sell orders and the current trigger lines`() {
        val answer = QaEngine.answer("为什么卖出？", context(focusCode = "00728"))
        assertTrue(answer.contains("没有") && answer.contains("卖出"))
        assertTrue(answer.contains("止损"))
        assertTrue(answer.contains("止盈"))
        assertTrue(answer.contains("4.451"))
    }

    @Test
    fun `manual order is not attributed to the model`() {
        val manualOrder = TradeRecord(
            id = "manual1",
            code = "09911",
            name = "赤子城科技",
            side = Side.BUY,
            quantity = 2000,
            price = 8.445,
            gross = 16_890.0,
            fee = 23.51,
            net = -16_913.51,
            timestamp = 1_800_000_000_000,
            source = OrderSource.MANUAL,
            note = "市价模拟成交"
        )
        val manualBook = AccountBook(
            cash = 983_086.49,
            positions = mapOf("09911" to Position("09911", "赤子城科技", 2000, 8.456755)),
            orders = listOf(manualOrder)
        )
        val emptyAi = AccountBook(cash = 1_000_000.0)
        val ctx = context(data(aiBook = emptyAi, manualBook = manualBook), focusTradeId = "manual1")
        val answer = QaEngine.answer("为什么这笔买入？", ctx)
        assertTrue(answer.contains("人工账户"))
        assertTrue(answer.contains("不是 AI 模型信号"))
        assertFalse(answer.contains("买盘 66%"))
    }

    @Test
    fun `online context includes trade reason and account facts`() {
        val ctx = context(focusCode = "00728", focusTradeId = "buy1")
        val text = QaEngine.buildContext(ctx)
        assertTrue(text.contains("买盘 66%"))
        assertTrue(text.contains("中国电信"))
        assertTrue(text.contains("AI 自动账户"))
        assertTrue(text.contains("当前关注的订单"))
    }

    @Test
    fun `optimizer increases multi-factor confirmation when asked`() {
        val ctx = context(focusCode = "00728")
        assertTrue(QaOptimizer.isOptimizationRequest("如何增加多因子"))
        val plan = QaOptimizer.localPlan("如何增加多因子", ctx)
        assertEquals(1, plan.changes.size)
        val change = plan.changes.first()
        assertEquals("00728", change.code)
        assertEquals(0, change.before.minConfirmingFactors)
        assertEquals(2, change.after.minConfirmingFactors)
        assertEquals(62, change.after.minConfidence)
        assertTrue(QaOptimizer.changeDescriptions(change).any { it.contains("同向因子") })
    }

    @Test
    fun `generic optimization tightens confidence frequency and off-hours`() {
        val plan = QaOptimizer.localPlan("帮我优化自动策略", context(focusCode = "00728"))
        val after = plan.changes.first().after
        assertEquals(70, after.minConfidence)
        assertEquals(2, after.minConfirmingFactors)
        assertEquals(3, after.maxTradesPerDay)
        assertFalse(after.allowOffHours)
    }

    @Test
    fun `online optimizer JSON is validated against existing strategies`() {
        val raw = """{"explanation":"提高置信度并增加因子确认","changes":[{"code":"00728","minConfidence":75,"minConfirmingFactors":2,"maxTradesPerDay":2,"allowOffHours":false},{"code":"99999","minConfidence":80}]}"""
        val plan = QaOptimizer.parseRemote(raw, context(focusCode = "00728"))
        assertNotNull(plan)
        assertEquals("提高置信度并增加因子确认", plan!!.explanation)
        assertEquals(1, plan.changes.size)
        val after = plan.changes.first().after
        assertEquals(75, after.minConfidence)
        assertEquals(2, after.minConfirmingFactors)
        assertEquals(2, after.maxTradesPerDay)
        assertFalse(after.allowOffHours)
    }

    @Test
    fun `merging a proposal preserves later manual edits to untouched fields`() {
        val before = AutoTradeConfig(
            code = "00728", enabled = true, budgetHkd = 200_000.0,
            stopLossPct = 7.0, takeProfitPct = 14.0, minConfidence = 62,
            minConfirmingFactors = 1, maxTradesPerDay = 6
        )
        val after = before.copy(minConfidence = 70, minConfirmingFactors = 2)
        val current = before.copy(maxTradesPerDay = 4, budgetHkd = 120_000.0)
        val merged = QaOptimizer.merge(before, current, after)
        assertEquals(70, merged.minConfidence)
        assertEquals(2, merged.minConfirmingFactors)
        assertEquals(4, merged.maxTradesPerDay)
        assertEquals(120_000.0, merged.budgetHkd, 0.001)
    }

    @Test
    fun `asking to modify parameters is recognised as optimization`() {
        assertTrue(QaOptimizer.isOptimizationRequest("帮我修改一下"))
        assertTrue(QaOptimizer.isOptimizationRequest("把最低置信度调高一点"))
        assertFalse(QaOptimizer.isOptimizationRequest("为什么止损是7%"))
    }

    @Test
    fun `normal question is not treated as strategy optimization`() {
        assertFalse(QaOptimizer.isOptimizationRequest("为什么卖出？"))
        assertFalse(QaOptimizer.isOptimizationRequest("这笔现在亏多少？"))
    }
}
