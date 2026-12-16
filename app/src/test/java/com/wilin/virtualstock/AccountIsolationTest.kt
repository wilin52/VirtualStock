package com.wilin.virtualstock

import com.wilin.virtualstock.ai.ReviewEngine
import com.wilin.virtualstock.data.AccountBook
import com.wilin.virtualstock.data.AccountKind
import com.wilin.virtualstock.data.AppData
import com.wilin.virtualstock.data.AutoTradeLog
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountIsolationTest {

    private val quote = StockQuote(
        code = "09911",
        name = "赤子城科技",
        price = 8.60,
        prevClose = 8.30,
        open = 8.35,
        high = 8.65,
        low = 8.30,
        change = 0.30,
        changePct = 3.61,
        volume = 5_000_000,
        turnover = 42_000_000.0,
        lotSize = 2000
    )

    @Test
    fun `manual and ai accounts keep independent positions and cash`() {
        val manual = AccountBook(cash = 1_000_000.0)
        val ai = AccountBook(cash = 1_000_000.0)
        val manualAfter = TradingEngine.execute(manual, quote.copy(price = 8.0), Side.BUY, 2000)
        val aiAfter = TradingEngine.execute(ai, quote.copy(price = 8.4), Side.BUY, 4000)
        val data = AppData(
            initialCapital = 1_000_000.0,
            accounts = mapOf(AccountKind.MANUAL to manualAfter, AccountKind.AI to aiAfter),
            activeAccount = AccountKind.AI
        )
        assertEquals(2000, data.manualBook.positions["09911"]?.quantity)
        assertEquals(4000, data.aiBook.positions["09911"]?.quantity)
        assertTrue(data.manualBook.cash > data.aiBook.cash)
        assertEquals(4000, data.positions["09911"]?.quantity) // active = AI
        assertEquals(1, data.manualBook.orders.size)
        assertEquals(1, data.aiBook.orders.size)
    }

    @Test
    fun `review counts closed trades win rate and reasons`() {
        val buy = TradingEngine.execute(
            AccountBook(cash = 1_000_000.0), quote.copy(price = 8.0), Side.BUY, 2000, OrderSource.AUTO
        )
        val sell = TradingEngine.execute(buy, quote.copy(price = 8.6), Side.SELL, 2000, OrderSource.TAKE_PROFIT)
        val buyOrder = buy.orders.first()
        val sellOrder = sell.orders.first()
        val logs = listOf(
            AutoTradeLog(
                id = "l1", code = "09911", message = "自动买入", timestamp = 2,
                action = "BUY", tradeId = buyOrder.id, side = Side.BUY,
                quantity = 2000, price = 8.0, reason = "AI 信号偏多，主动买盘 62%",
                confidence = 70, score = 0.4
            ),
            AutoTradeLog(
                id = "l2", code = "09911", message = "止盈卖出", timestamp = 3,
                action = "TAKE", tradeId = sellOrder.id, side = Side.SELL,
                quantity = 2000, price = 8.6, reason = "触发止盈", confidence = 70, score = 0.4
            )
        )
        val review = ReviewEngine.review(
            aiBook = sell,
            manualBook = AccountBook(cash = 1_000_000.0),
            initialCapital = 1_000_000.0,
            autoLogs = logs,
            quotes = mapOf("09911" to quote)
        )
        assertEquals(2, review.autoTrades)
        assertEquals(1, review.closedTrades)
        assertEquals(1, review.winningTrades)
        assertEquals(100.0, review.winRatePct, 0.001)
        assertTrue(review.realizedPnl > 0)
        assertEquals("AI 信号偏多，主动买盘 62%", review.trades.first { it.order.side == Side.BUY }.log?.reason)
        assertTrue(review.narrative.contains("胜率"))
        assertTrue(review.lessons.isNotEmpty())
    }

    @Test
    fun `empty ai review explains how to get a sample`() {
        val review = ReviewEngine.review(
            aiBook = AccountBook(cash = 1_000_000.0),
            manualBook = AccountBook(cash = 1_000_000.0),
            initialCapital = 1_000_000.0,
            autoLogs = emptyList(),
            quotes = emptyMap()
        )
        assertEquals(0, review.autoTrades)
        assertTrue(review.narrative.contains("还没有成交"))
        assertTrue(review.lessons.first().contains("启用"))
    }
}
