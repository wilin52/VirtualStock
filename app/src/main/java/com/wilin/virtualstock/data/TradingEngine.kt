package com.wilin.virtualstock.data

import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.round

object TradingEngine {

    fun fees(gross: Double, side: Side): FeeBreakdown {
        if (gross <= 0.0) return FeeBreakdown(0.0, 0.0, 0.0, 0.0, 0.0)
        val commission = max(3.0, gross * 0.0003)
        // HK stamp duty is charged on both buy and sell, rounded up to the nearest dollar.
        val stampDuty = ceil(gross * 0.001)
        val tradingFee = gross * 0.0000565
        val sfcLevy = gross * 0.000027
        val afrcLevy = gross * 0.0000015
        return FeeBreakdown(
            commission = round2(commission),
            stampDuty = round2(stampDuty),
            tradingFee = round2(tradingFee),
            sfcLevy = round2(sfcLevy),
            afrcLevy = round2(afrcLevy)
        )
    }

    fun execute(
        book: AccountBook,
        quote: StockQuote,
        side: Side,
        quantity: Int,
        source: OrderSource = OrderSource.MANUAL,
        note: String = "",
        priceOverride: Double? = null
    ): AccountBook {
        require(quantity > 0) { "数量必须大于 0" }
        val price = priceOverride ?: quote.price
        require(price > 0) { "价格无效" }
        val stock = StockCatalog.stockFromQuote(quote)
        val gross = round2(price * quantity)
        val fee = fees(gross, side)
        return when (side) {
            Side.BUY -> buy(book, stock, quantity, price, gross, fee, source, note)
            Side.SELL -> sell(book, stock, quantity, price, gross, fee, source, note)
        }
    }

    private fun buy(
        book: AccountBook,
        stock: Stock,
        quantity: Int,
        price: Double,
        gross: Double,
        fee: FeeBreakdown,
        source: OrderSource,
        note: String
    ): AccountBook {
        val totalCost = round2(gross + fee.total)
        require(book.cash + 0.0001 >= totalCost) {
            "可用资金不足，还需 HK$ ${String.format("%.2f", totalCost - book.cash)}"
        }
        val old = book.positions[stock.code]
        val newQty = (old?.quantity ?: 0) + quantity
        val oldCost = (old?.avgCost ?: 0.0) * (old?.quantity ?: 0)
        val newAvg = (oldCost + totalCost) / newQty
        val position = Position(stock.code, stock.name, newQty, newAvg)
        val order = TradeRecord(
            id = UUID.randomUUID().toString(),
            code = stock.code,
            name = stock.name,
            side = Side.BUY,
            quantity = quantity,
            price = price,
            gross = gross,
            fee = fee.total,
            net = -totalCost,
            timestamp = System.currentTimeMillis(),
            source = source,
            note = note,
            realizedPnl = 0.0,
            costBasis = totalCost
        )
        return book.copy(
            cash = round2(book.cash - totalCost),
            positions = book.positions + (stock.code to position),
            orders = (listOf(order) + book.orders).take(500),
            totalFees = round2(book.totalFees + fee.total)
        )
    }

    private fun sell(
        book: AccountBook,
        stock: Stock,
        quantity: Int,
        price: Double,
        gross: Double,
        fee: FeeBreakdown,
        source: OrderSource,
        note: String
    ): AccountBook {
        val old = book.positions[stock.code] ?: throw IllegalArgumentException("当前没有 ${stock.name} 持仓")
        require(old.quantity >= quantity) {
            "可卖数量不足，当前持仓 ${old.quantity} 股"
        }
        val netProceeds = round2(gross - fee.total)
        val realized = round2((price - old.avgCost) * quantity - fee.total)
        val remaining = old.quantity - quantity
        val newPositions = if (remaining == 0) {
            book.positions - stock.code
        } else {
            book.positions + (stock.code to old.copy(quantity = remaining))
        }
        val order = TradeRecord(
            id = UUID.randomUUID().toString(),
            code = stock.code,
            name = stock.name,
            side = Side.SELL,
            quantity = quantity,
            price = price,
            gross = gross,
            fee = fee.total,
            net = netProceeds,
            timestamp = System.currentTimeMillis(),
            source = source,
            note = note,
            realizedPnl = realized,
            costBasis = round2(old.avgCost * quantity)
        )
        return book.copy(
            cash = round2(book.cash + netProceeds),
            positions = newPositions,
            orders = (listOf(order) + book.orders).take(500),
            realizedPnl = round2(book.realizedPnl + realized),
            totalFees = round2(book.totalFees + fee.total)
        )
    }

    fun addPending(
        book: AccountBook,
        quote: StockQuote,
        side: Side,
        quantity: Int,
        limitPrice: Double
    ): AccountBook {
        require(quantity > 0) { "数量必须大于 0" }
        require(limitPrice > 0) { "限价无效" }
        if (side == Side.BUY) {
            val gross = limitPrice * quantity
            val fee = fees(gross, side).total
            require(book.cash + 0.0001 >= gross + fee) { "可用资金不足以挂单" }
        } else {
            val held = book.positions[quote.code]?.quantity ?: 0
            require(held >= quantity) { "可卖数量不足" }
        }
        val pending = PendingOrder(
            id = UUID.randomUUID().toString(),
            code = quote.code,
            name = quote.name,
            side = side,
            quantity = quantity,
            limitPrice = limitPrice,
            createdAt = System.currentTimeMillis()
        )
        return book.copy(pendingOrders = book.pendingOrders + pending)
    }

    fun cancelPending(book: AccountBook, id: String): AccountBook =
        book.copy(pendingOrders = book.pendingOrders.filterNot { it.id == id })

    /**
     * Fills resting limit orders when the latest quote crosses the limit.
     * Filled at the better of limit and last price, which is conservative for a simulator.
     */
    fun settlePending(book: AccountBook, quotes: Map<String, StockQuote>): Pair<AccountBook, List<String>> {
        var current = book
        val notes = mutableListOf<String>()
        val remaining = mutableListOf<PendingOrder>()
        for (order in book.pendingOrders) {
            val quote = quotes[order.code]
            if (quote == null || quote.price <= 0) {
                remaining += order
                continue
            }
            val crosses = when (order.side) {
                Side.BUY -> quote.price <= order.limitPrice + 1e-9
                Side.SELL -> quote.price >= order.limitPrice - 1e-9
            }
            if (!crosses) {
                remaining += order
                continue
            }
            val fillPrice = when (order.side) {
                Side.BUY -> minOf(order.limitPrice, quote.price)
                Side.SELL -> maxOf(order.limitPrice, quote.price)
            }
            current = try {
                execute(
                    current,
                    quote,
                    order.side,
                    order.quantity,
                    OrderSource.LIMIT,
                    "限价单成交 @${formatPrice(order.limitPrice)}",
                    priceOverride = fillPrice
                )
            } catch (e: Exception) {
                notes += "${order.name} 限价单未成交：${e.message}"
                current
            }
        }
        current = current.copy(pendingOrders = remaining)
        return current to notes
    }

    fun metrics(
        book: AccountBook,
        quotes: Map<String, StockQuote>,
        initialCapital: Double,
        todayStartMs: Long = MarketClock.startOfDayHk()
    ): AccountMetrics {
        var marketValue = 0.0
        var positionPnl = 0.0
        for (position in book.positions.values) {
            val quote = quotes[position.code]
            val price = quote?.price ?: position.avgCost
            marketValue += price * position.quantity
            positionPnl += (price - position.avgCost) * position.quantity
        }
        // Daily P&L is the change in total equity from the previous close,
        // including today's cash flows (fees, buys and sells). A simple
        // quantity × (price - prevClose) would wrongly attribute yesterday's
        // gain to a position that was only opened today.
        val todayOrders = book.orders.filter { it.timestamp >= todayStartMs }
        val todayDate = MarketClock.todayDateKey()
        val symbols = LinkedHashSet<String>()
        symbols.addAll(book.positions.keys)
        todayOrders.forEach { symbols.add(it.code) }
        val todayCashFlow = todayOrders.sumOf { it.net }
        var startEquity = book.cash - todayCashFlow
        for (code in symbols) {
            val currentQty = book.positions[code]?.quantity ?: 0
            val boughtToday = todayOrders.filter { it.code == code && it.side == Side.BUY }
                .sumOf { it.quantity }
            val soldToday = todayOrders.filter { it.code == code && it.side == Side.SELL }
                .sumOf { it.quantity }
            val startQty = currentQty - boughtToday + soldToday
            val quote = quotes[code]
            // Between midnight and the next market open the latest quote can
            // still belong to the previous trading session. Its prevClose is
            // then from two sessions ago; using it would report the previous
            // session's move as today's P&L. Mark stale quotes at their own
            // last price so today's P&L starts from zero.
            val staleSession = quote != null && quote.isLive &&
                MarketClock.quoteDateKey(quote.timestamp) != todayDate
            val previousClose = when {
                staleSession -> quote?.price
                    ?: book.positions[code]?.avgCost
                    ?: 0.0
                else -> quote?.prevClose
                    ?: book.positions[code]?.avgCost
                    ?: 0.0
            }
            startEquity += startQty * previousClose
        }
        val currentEquity = book.cash + marketValue
        val todayPnl = currentEquity - startEquity
        val totalAssets = currentEquity
        val totalPnl = totalAssets - initialCapital
        return AccountMetrics(
            marketValue = round2(marketValue),
            totalAssets = round2(totalAssets),
            totalPnl = round2(totalPnl),
            totalPnlPct = if (initialCapital <= 0) 0.0 else totalPnl / initialCapital * 100.0,
            todayPnl = round2(todayPnl),
            positionPnl = round2(positionPnl),
            cash = round2(book.cash)
        )
    }

    fun quantityForBudget(budget: Double, price: Double, lot: Int): Int {
        if (price <= 0) return 0
        val raw = (budget / price).toInt()
        val lots = raw / lot.coerceAtLeast(1)
        return lots * lot.coerceAtLeast(1)
    }

    fun round2(value: Double): Double = round(value * 100.0) / 100.0
}
