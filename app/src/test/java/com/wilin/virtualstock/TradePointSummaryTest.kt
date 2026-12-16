package com.wilin.virtualstock

import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.TradePointSummary
import com.wilin.virtualstock.data.TradeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TradePointSummaryTest {

    private fun trade(side: Side, qty: Int, price: Double, at: Long) = TradeRecord(
        id = "t$at$qty",
        code = "09911",
        name = "赤子城科技",
        side = side,
        quantity = qty,
        price = price,
        gross = qty * price,
        fee = 0.0,
        net = 0.0,
        timestamp = at,
        source = OrderSource.AUTO
    )

    @Test
    fun `same point buy and sell becomes a T with averaged side prices`() {
        val group = TradePointSummary(
            listOf(
                trade(Side.BUY, 100, 10.0, 100L),
                trade(Side.BUY, 300, 12.0, 200L),
                trade(Side.SELL, 200, 11.0, 300L)
            )
        )
        assertTrue(group.both)
        assertEquals("T", group.markerLabel)
        assertEquals(400, group.buyQuantity)
        assertEquals(200, group.sellQuantity)
        assertEquals(600, group.totalQuantity)
        assertEquals(11.5, group.buyAvgPrice, 0.0001)
        assertEquals(11.0, group.sellAvgPrice, 0.0001)
        assertEquals("600", group.quantityLabel)
        assertEquals(
            "T 共 600 股 · B 买入 400@11.500 / S 卖出 200@11.000",
            group.summaryLabel
        )
        assertEquals(2, group.tooltipLines.size)
    }

    @Test
    fun `single side keeps B or S and reports its quantity`() {
        val group = TradePointSummary(
            listOf(trade(Side.SELL, 2_000, 8.315, 100L))
        )
        assertEquals("S", group.markerLabel)
        assertEquals("2,000", group.quantityLabel)
        assertEquals("S 卖出 2,000@8.315", group.summaryLabel)
        assertEquals("S 卖出 2,000@8.315", group.tooltipLines.single())
    }
}
