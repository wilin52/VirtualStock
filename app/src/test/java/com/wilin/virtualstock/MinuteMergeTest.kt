package com.wilin.virtualstock

import com.wilin.virtualstock.data.PricePoint
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.alignQuoteWithMinute
import com.wilin.virtualstock.data.mergeQuoteIntoMinute
import org.junit.Assert.assertEquals
import org.junit.Test

class MinuteMergeTest {

    private fun quote(price: Double, timestamp: String) = StockQuote(
        code = "09911",
        name = "赤子城科技",
        price = price,
        prevClose = 8.63,
        open = 8.355,
        high = 8.60,
        low = 8.355,
        change = price - 8.63,
        changePct = (price / 8.63 - 1) * 100,
        volume = 600_000,
        turnover = 5_100_000.0,
        timestamp = timestamp
    )

    private fun point(time: String, price: Double, volume: Long) =
        PricePoint(time, price, volume, volume * price)

    @Test
    fun `chart last point is anchored to live quote`() {
        val merged = mergeQuoteIntoMinute(
            quote(8.47, "2026/12/15 09:49:25"),
            listOf(point("09:48", 8.45, 500_000), point("09:49", 8.46, 550_000))
        )
        assertEquals("09:49", merged.last().time)
        assertEquals(8.47, merged.last().price, 0.0)
        assertEquals(600_000L, merged.last().volume)
        assertEquals(2, merged.size)
    }

    @Test
    fun `new minute bar is appended for a later quote`() {
        val merged = mergeQuoteIntoMinute(
            quote(8.47, "2026/12/15 09:50:02"),
            listOf(point("09:48", 8.45, 500_000), point("09:49", 8.46, 550_000))
        )
        assertEquals(3, merged.size)
        assertEquals("09:50", merged.last().time)
        assertEquals(8.47, merged.last().price, 0.0)
    }

    @Test
    fun `newer minute bar lifts the price header`() {
        val raw = quote(8.46, "2026/12/15 09:49:58")
        val aligned = alignQuoteWithMinute(raw, listOf(point("09:50", 8.48, 620_000)))
        assertEquals(8.48, aligned.price, 0.0)
        assertEquals("2026/12/15 09:50:00", aligned.timestamp)
        assertEquals(620_000L, aligned.volume)
        assertEquals(8.48 - 8.63, aligned.change, 0.0001)
    }

    @Test
    fun `empty chart gets a live seed point`() {
        val merged = mergeQuoteIntoMinute(quote(8.47, "2026/12/15 09:45:00"), emptyList())
        assertEquals(1, merged.size)
        assertEquals(8.47, merged.first().price, 0.0)
    }
}
