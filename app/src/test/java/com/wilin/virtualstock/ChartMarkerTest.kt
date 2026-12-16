package com.wilin.virtualstock

import com.wilin.virtualstock.data.Candle
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.ui.components.hkDateKey
import com.wilin.virtualstock.ui.components.mapOrdersToCandles
import com.wilin.virtualstock.ui.components.quoteSessionDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ChartMarkerTest {

    private fun hkt(year: Int, month: Int, day: Int, hour: Int = 10, minute: Int = 30): Long =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Hong_Kong")).apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis

    private fun order(day: Int, id: String = "o$day") = TradeRecord(
        id = id,
        code = "09911",
        name = "赤子城科技",
        side = Side.BUY,
        quantity = 2000,
        price = 8.4,
        gross = 16_800.0,
        fee = 24.0,
        net = -16_824.0,
        timestamp = hkt(2026, 12, day),
        source = OrderSource.AUTO
    )

    private fun candle(day: Int) = Candle(
        time = "2026-12-${day.toString().padStart(2, '0')}",
        open = 8.2, close = 8.4, high = 8.5, low = 8.1, volume = 1000
    )

    @Test
    fun `quote timestamp and order timestamps use the Hong Kong trading date`() {
        assertEquals("2026-12-16", quoteSessionDate("2026/12/16 16:08:30"))
        assertEquals("2026-12-16", hkDateKey(hkt(2026, 12, 16, 23, 59)))
    }

    @Test
    fun `trades map onto the owning daily candle and old trades are ignored`() {
        val candles = listOf(candle(14), candle(15), candle(16))
        val mapped = mapOrdersToCandles(listOf(order(15), order(10, "old")), candles)
        assertEquals(1, mapped.size)
        assertEquals(1, mapped.first().first)
        assertEquals("o15", mapped.first().second.id)
    }

    @Test
    fun `a trade maps to its weekly or monthly bucket start`() {
        val visible = listOf(candle(8), candle(15))
        val mapped = mapOrdersToCandles(listOf(order(16)), visible)
        assertEquals(1, mapped.size)
        assertEquals(1, mapped.first().first)
    }
}
