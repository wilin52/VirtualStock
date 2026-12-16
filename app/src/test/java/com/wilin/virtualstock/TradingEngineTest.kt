package com.wilin.virtualstock

import com.wilin.virtualstock.data.AccountBook
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Position
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TradingEngineTest {

    private val quote = StockQuote(
        code = "09911",
        name = "赤子城科技",
        price = 8.57,
        prevClose = 8.17,
        open = 8.225,
        high = 8.67,
        low = 8.225,
        change = 0.40,
        changePct = 4.90,
        volume = 4_152_000,
        turnover = 35_138_640.0,
        lotSize = 2000,
        totalShares = 1_388_079_391.0
    )

    @Test
    fun `fees use hk retail assumptions`() {
        val fee = TradingEngine.fees(100_000.0, Side.BUY)
        assertEquals(30.0, fee.commission, 0.001)
        assertEquals(100.0, fee.stampDuty, 0.001)
        assertEquals(5.65, fee.tradingFee, 0.001)
        assertEquals(2.70, fee.sfcLevy, 0.001)
        assertEquals(0.15, fee.afrcLevy, 0.001)
        assertEquals(138.50, fee.total, 0.001)
    }

    @Test
    fun `buy updates cash position and fees`() {
        val data = AccountBook(cash = 1_000_000.0)
        val after = TradingEngine.execute(data, quote, Side.BUY, 2000, OrderSource.MANUAL)
        val position = after.positions["09911"]
        assertNotNull(position)
        assertEquals(2000, position!!.quantity)
        assertTrue(position.avgCost > 8.57)
        assertTrue(after.cash < 1_000_000.0)
        assertEquals(1, after.orders.size)
        assertTrue(after.totalFees > 0)
    }

    @Test
    fun `sell realises pnl and removes empty position`() {
        val bought = TradingEngine.execute(
            AccountBook(cash = 1_000_000.0),
            quote,
            Side.BUY,
            2000
        )
        val sold = TradingEngine.execute(
            bought.copy(cash = bought.cash),
            quote.copy(price = 9.0),
            Side.SELL,
            2000
        )
        assertNull(sold.positions["09911"])
        assertEquals(2, sold.orders.size)
        assertTrue(sold.realizedPnl != 0.0)
        assertTrue(sold.cash > bought.cash)
    }

    @Test
    fun `rejects buy when cash is insufficient`() {
        val data = AccountBook(cash = 1_000.0)
        val result = runCatching { TradingEngine.execute(data, quote, Side.BUY, 2000) }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("资金不足") == true)
    }

    @Test
    fun `rejects sell larger than holding`() {
        val data = AccountBook(
            cash = 10_000.0,
            positions = mapOf("09911" to Position("09911", "赤子城科技", 1000, 8.0))
        )
        val result = runCatching { TradingEngine.execute(data, quote, Side.SELL, 2000) }
        assertTrue(result.isFailure)
    }

    @Test
    fun `quantity respects board lot and budget`() {
        assertEquals(2000, TradingEngine.quantityForBudget(20_000.0, 8.57, 2000))
        assertEquals(0, TradingEngine.quantityForBudget(10_000.0, 8.57, 2000))
        assertEquals(4000, TradingEngine.quantityForBudget(40_000.0, 8.57, 2000))
    }

    @Test
    fun `pending buy fills when quote crosses limit`() {
        val data = AccountBook(cash = 1_000_000.0)
        val pending = TradingEngine.addPending(data, quote, Side.BUY, 2000, 8.30)
        assertEquals(1, pending.pendingOrders.size)
        val (unchanged, _) = TradingEngine.settlePending(pending, mapOf("09911" to quote))
        assertFalse(unchanged.pendingOrders.isEmpty())
        val (filled, notes) = TradingEngine.settlePending(
            pending,
            mapOf("09911" to quote.copy(price = 8.25))
        )
        assertTrue(filled.pendingOrders.isEmpty())
        assertEquals(2000, filled.positions["09911"]?.quantity)
        assertTrue(notes.isEmpty())
    }

    @Test
    fun `today pnl for a carried position uses previous close`() {
        val data = AccountBook(
            cash = 900_000.0,
            positions = mapOf("09911" to Position("09911", "赤子城科技", 2000, 8.0))
        )
        val metrics = TradingEngine.metrics(
            data, mapOf("09911" to quote), 1_000_000.0,
            todayStartMs = Long.MAX_VALUE // no orders are treated as today
        )
        assertEquals(2000 * (8.57 - 8.17), metrics.todayPnl, 0.01)
    }

    @Test
    fun `today pnl resets while the latest quote is from a previous session`() {
        val data = AccountBook(
            cash = 900_000.0,
            positions = mapOf("09911" to Position("09911", "赤子城科技", 2000, 8.0))
        )
        val staleQuote = quote.copy(timestamp = "2000/01/01 16:00:00")
        val metrics = TradingEngine.metrics(
            data, mapOf("09911" to staleQuote), 1_000_000.0,
            todayStartMs = Long.MAX_VALUE
        )
        assertEquals(0.0, metrics.todayPnl, 0.01)
    }

    @Test
    fun `today pnl for a position opened today is not yesterday's gain`() {
        val telecom = StockQuote(
            code = "00728",
            name = "中国电信",
            price = 4.445,
            prevClose = 4.340,
            open = 4.350,
            high = 4.450,
            low = 4.330,
            change = 0.105,
            changePct = 2.42,
            volume = 10_000_000,
            turnover = 44_000_000.0,
            lotSize = 2000
        )
        val afterBuy = TradingEngine.execute(
            AccountBook(cash = 1_000_000.0), telecom, Side.BUY, 44_000
        )
        val metrics = TradingEngine.metrics(
            afterBuy, mapOf("00728" to telecom), 1_000_000.0,
            todayStartMs = 0L // the just-executed order counts as today
        )
        assertEquals(metrics.totalPnl, metrics.todayPnl, 0.01)
        assertTrue(metrics.todayPnl < 0.0) // only fees and the tiny slippage remain
    }

    @Test
    fun `metrics reconcile total assets`() {
        val data = AccountBook(
            cash = 900_000.0,
            positions = mapOf("09911" to Position("09911", "赤子城科技", 2000, 8.0))
        )
        val metrics = TradingEngine.metrics(data, mapOf("09911" to quote), 1_000_000.0)
        assertEquals(900_000.0 + 8.57 * 2000, metrics.totalAssets, 0.01)
        assertEquals(metrics.totalAssets - 1_000_000.0, metrics.totalPnl, 0.01)
    }
}
