package com.wilin.virtualstock.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class Side { BUY, SELL }
enum class TradeAccount(val label: String, val shortLabel: String) {
    MANUAL("人工", "人"),
    AI("AI自动", "AI")
}
enum class OrderSource { MANUAL, AI, AUTO, STOP_LOSS, TAKE_PROFIT, LIMIT }

fun OrderSource.tradeAccount(): TradeAccount = when (this) {
    OrderSource.MANUAL, OrderSource.LIMIT -> TradeAccount.MANUAL
    else -> TradeAccount.AI
}
enum class AccountKind(val label: String) {
    MANUAL("人工账户"),
    AI("AI自动账户")
}
enum class TradeStatus { FILLED, PENDING, CANCELLED }

data class Stock(
    val code: String,
    val name: String,
    val sector: String,
    val lotSize: Int,
    val basePrice: Double,
    val englishName: String = "",
    val paletteIndex: Int = 0
)

data class StockQuote(
    val code: String,
    val name: String,
    val price: Double,
    val prevClose: Double,
    val open: Double,
    val high: Double,
    val low: Double,
    val change: Double,
    val changePct: Double,
    val volume: Long,
    val turnover: Double,
    val peTtm: Double? = null,
    val peStatic: Double? = null,
    val marketCap: Double? = null,
    val totalShares: Double? = null,
    val floatShares: Double? = null,
    val lotSize: Int = 100,
    val turnoverRate: Double? = null,
    val amplitude: Double? = null,
    val high52: Double? = null,
    val low52: Double? = null,
    val pb: Double? = null,
    val averagePrice: Double? = null,
    val volumeRatio: Double? = null,
    val timestamp: String = "",
    val currency: String = "HKD",
    val isLive: Boolean = true
) {
    val isRising: Boolean get() = change >= 0
}

data class PricePoint(
    val time: String,
    val price: Double,
    val volume: Long,
    val amount: Double
)

data class Candle(
    val time: String,
    val open: Double,
    val close: Double,
    val high: Double,
    val low: Double,
    val volume: Long
)

data class OrderBookLevel(
    val price: Double,
    val size: Int,
    val orderCount: Int,
    val brokerCode: String,
    val brokerName: String
)

data class OrderBook(
    val bids: List<OrderBookLevel>,
    val asks: List<OrderBookLevel>,
    val simulated: Boolean = true
) {
    val bidVolume: Int get() = bids.sumOf { it.size }
    val askVolume: Int get() = asks.sumOf { it.size }
    val totalVolume: Int get() = bidVolume + askVolume
    val bidRatio: Double
        get() = if (totalVolume == 0) 0.5 else bidVolume.toDouble() / totalVolume
}

data class NewsItem(
    val title: String,
    val source: String,
    val url: String,
    val publishedAt: Long,
    val topic: String
)

data class MacroData(
    val us10y: Double? = null,
    val us10yChangeBp: Double? = null,
    val fedRate: Double? = null,
    val fedChangeBp: Double? = null,
    val dollarIndex: Double? = null,
    val dollarChangePct: Double? = null,
    val hsi: Double? = null,
    val hsiChangePct: Double? = null,
    val asOf: String = "",
    val isLive: Boolean = true,
    val source: String = "",
    val dollarIsProxy: Boolean = false
)

data class ShortPosition(
    val code: String,
    val shares: Long,
    val valueHkd: Double,
    val reportDate: String,
    val pctOfShares: Double? = null
)

data class Factor(
    val key: String,
    val label: String,
    val value: String,
    val score: Double,
    val detail: String,
    val available: Boolean = true
)

enum class Signal { BUY, HOLD, SELL }

data class RecommendationItem(
    val quote: StockQuote,
    val analysis: AiAnalysis
)

data class AiAnalysis(
    val signal: Signal,
    val confidence: Int,
    val score: Double,
    val summary: String,
    val factors: List<Factor>,
    val actionPlan: String,
    val risks: List<String>,
    val support: Double? = null,
    val resistance: Double? = null,
    val generatedAt: Long = System.currentTimeMillis(),
    val model: String = "本地量化引擎",
    val newsCount: Int = 0,
    val dataQuality: String = ""
)

data class Position(
    val code: String,
    val name: String,
    val quantity: Int,
    val avgCost: Double
) {
    fun marketValue(price: Double): Double = price * quantity
    fun pnl(price: Double): Double = (price - avgCost) * quantity
    fun pnlPct(price: Double): Double = if (avgCost <= 0) 0.0 else (price / avgCost - 1.0) * 100.0
}

data class TradeRecord(
    val id: String,
    val code: String,
    val name: String,
    val side: Side,
    val quantity: Int,
    val price: Double,
    val gross: Double,
    val fee: Double,
    val net: Double,
    val timestamp: Long,
    val source: OrderSource = OrderSource.MANUAL,
    val note: String = "",
    /** Realised P&L on a sell, net of fees. Zero for buys. */
    val realizedPnl: Double = 0.0,
    /** Cost basis of the quantity sold, used for trade review. */
    val costBasis: Double = 0.0
)

fun TradeRecord.tradeAccount(): TradeAccount = source.tradeAccount()

/** Aggregated executions for one account at one chart time point. */
data class TradePointSummary(val orders: List<TradeRecord>) {
    val account: TradeAccount = orders.firstOrNull()?.tradeAccount() ?: TradeAccount.MANUAL
    val sortedOrders: List<TradeRecord> get() = orders.sortedBy { it.timestamp }
    val buyOrders: List<TradeRecord> = orders.filter { it.side == Side.BUY }
    val sellOrders: List<TradeRecord> = orders.filter { it.side == Side.SELL }
    val buyQuantity: Int = buyOrders.sumOf { it.quantity }
    val sellQuantity: Int = sellOrders.sumOf { it.quantity }
    val totalQuantity: Int = buyQuantity + sellQuantity
    val hasBuy: Boolean = buyOrders.isNotEmpty()
    val hasSell: Boolean = sellOrders.isNotEmpty()
    val both: Boolean = hasBuy && hasSell
    val markerLabel: String = when {
        both -> "T"
        hasBuy -> "B"
        else -> "S"
    }
    val quantityLabel: String = String.format(Locale.US, "%,d", totalQuantity)
    val buyQuantityLabel: String = String.format(Locale.US, "%,d", buyQuantity)
    val sellQuantityLabel: String = String.format(Locale.US, "%,d", sellQuantity)
    val buyAvgPrice: Double = if (buyQuantity > 0) {
        buyOrders.sumOf { it.price * it.quantity } / buyQuantity
    } else 0.0
    val sellAvgPrice: Double = if (sellQuantity > 0) {
        sellOrders.sumOf { it.price * it.quantity } / sellQuantity
    } else 0.0
    val avgPrice: Double = if (totalQuantity > 0) {
        orders.sumOf { it.price * it.quantity } / totalQuantity
    } else 0.0
    val buyPriceText: String = formatPrice(buyAvgPrice)
    val sellPriceText: String = formatPrice(sellAvgPrice)
    val summaryLabel: String = when {
        both -> "T 共 $quantityLabel 股 · B 买入 $buyQuantityLabel@$buyPriceText / S 卖出 $sellQuantityLabel@$sellPriceText"
        hasBuy -> "B 买入 $buyQuantityLabel@$buyPriceText"
        else -> "S 卖出 $sellQuantityLabel@$sellPriceText"
    }
    val tooltipLines: List<String> = when {
        both -> listOf(
            "T 共 $quantityLabel 股",
            "买 $buyQuantityLabel@$buyPriceText / 卖 $sellQuantityLabel@$sellPriceText"
        )
        hasBuy -> listOf("B 买入 $buyQuantityLabel@$buyPriceText")
        else -> listOf("S 卖出 $sellQuantityLabel@$sellPriceText")
    }
}

/** Split a time point into separate manual and AI summaries; T is per account. */
fun tradePointSummariesByAccount(orders: List<TradeRecord>): List<TradePointSummary> =
    TradeAccount.entries.mapNotNull { account ->
        orders.filter { it.tradeAccount() == account }
            .takeIf { it.isNotEmpty() }
            ?.let(::TradePointSummary)
    }

data class PendingOrder(
    val id: String,
    val code: String,
    val name: String,
    val side: Side,
    val quantity: Int,
    val limitPrice: Double,
    val createdAt: Long
)

data class AutoTradeConfig(
    val code: String,
    val enabled: Boolean = false,
    val budgetHkd: Double = 200_000.0,
    val stopLossPct: Double = 7.0,
    val takeProfitPct: Double = 14.0,
    val minConfidence: Int = 62,
    val minConfirmingFactors: Int = 0,
    val maxTradesPerDay: Int = 6,
    val allowOffHours: Boolean = true
)

data class AutoRiskControl(
    val maxPositions: Int = 8,
    /** Daily loss limit as a percentage of initial capital; 0 disables it. */
    val dailyLossLimitPct: Double = 3.0,
    /** Consecutive stop-losses after which new entries pause; 0 disables it. */
    val pauseAfterStops: Int = 2
)

data class AutoTradeLog(
    val id: String,
    val code: String,
    val message: String,
    val timestamp: Long,
    val action: String,
    val tradeId: String = "",
    val side: Side? = null,
    val quantity: Int = 0,
    val price: Double = 0.0,
    val reason: String = "",
    val signal: Signal? = null,
    val confidence: Int = 0,
    val score: Double = 0.0,
    /** Model that produced the signal for this order, or the local risk rule. */
    val model: String = "",
    /** Factor scores captured at the decision point for later attribution and backtesting. */
    val factorScores: Map<String, Double> = emptyMap(),
    val availableFactors: List<String> = emptyList()
)

data class AiDecisionSnapshot(
    val code: String,
    val timestamp: Long,
    val quoteTimestamp: String,
    val price: Double,
    val isLive: Boolean,
    val signal: Signal,
    val score: Double,
    val confidence: Int,
    val model: String,
    val factorScores: Map<String, Double>,
    val dataQuality: String,
    val availableFactors: List<String> = emptyList(),
    val budgetHkd: Double = 0.0,
    val lotSize: Int = 0
)

enum class QaMode(val label: String) {
    LOCAL("本地"),
    ONLINE("在线")
}

enum class QaRole { USER, ASSISTANT }

data class QaMessage(
    val id: String,
    val role: QaRole,
    val text: String,
    val mode: QaMode? = null,
    val timestamp: Long = System.currentTimeMillis(),
    /** Short note describing online data attached by the app, if any. */
    val dataNote: String = ""
)

enum class AiApiStyle { OPENAI_COMPATIBLE, ANTHROPIC, GEMINI }

data class AiProviderInfo(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val style: AiApiStyle,
    val keyHint: String
)

object AiProviders {
    val all: List<AiProviderInfo> = listOf(
        AiProviderInfo("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", AiApiStyle.OPENAI_COMPATIBLE, "sk-…"),
        AiProviderInfo("codex", "Codex · OpenAI", "https://api.openai.com/v1", "gpt-5.1-codex", AiApiStyle.OPENAI_COMPATIBLE, "sk-…"),
        AiProviderInfo("claude", "Claude · Anthropic", "https://api.anthropic.com/v1", "claude-sonnet-4-5-20250929", AiApiStyle.ANTHROPIC, "sk-ant-…"),
        AiProviderInfo("gemini", "Gemini · Google", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", AiApiStyle.GEMINI, "AIza…")
    )

    fun from(id: String): AiProviderInfo = all.firstOrNull { it.id == id } ?: all.first()
}

data class AiSettings(
    val remoteEnabled: Boolean = false,
    val autoUseOnline: Boolean = false,
    val provider: String = "deepseek",
    val baseUrl: String = "https://api.deepseek.com/v1",
    val model: String = "deepseek-chat",
    val apiKey: String = "",
    /** API credentials saved separately per provider so switching never reuses another provider's key. */
    val apiKeys: Map<String, String> = emptyMap(),
    val providerModels: Map<String, String> = emptyMap(),
    val providerBaseUrls: Map<String, String> = emptyMap()
) {
    val configured: Boolean get() = remoteEnabled && apiKey.isNotBlank() && baseUrl.isNotBlank()
    val providerInfo: AiProviderInfo get() = AiProviders.from(provider)
}

data class AccountBook(
    val cash: Double,
    val positions: Map<String, Position> = emptyMap(),
    val orders: List<TradeRecord> = emptyList(),
    val pendingOrders: List<PendingOrder> = emptyList(),
    val realizedPnl: Double = 0.0,
    val totalFees: Double = 0.0
)

private fun initialAccounts(capital: Double): Map<AccountKind, AccountBook> =
    AccountKind.entries.associateWith { AccountBook(cash = capital) }

data class AppData(
    val onboarded: Boolean = false,
    val initialCapital: Double = 1_000_000.0,
    val accounts: Map<AccountKind, AccountBook> = initialAccounts(initialCapital),
    val activeAccount: AccountKind = AccountKind.MANUAL,
    val watchlist: List<String> = StockCatalog.defaultWatchlist,
    val autoConfigs: Map<String, AutoTradeConfig> = emptyMap(),
    val autoLogs: List<AutoTradeLog> = emptyList(),
    val decisionSnapshots: List<AiDecisionSnapshot> = emptyList(),
    val aiSettings: AiSettings = AiSettings(),
    val autoRisk: AutoRiskControl = AutoRiskControl(),
    val createdAt: Long = System.currentTimeMillis()
) {
    val manualBook: AccountBook
        get() = accounts[AccountKind.MANUAL] ?: AccountBook(cash = initialCapital)
    val aiBook: AccountBook
        get() = accounts[AccountKind.AI] ?: AccountBook(cash = initialCapital)
    val activeBook: AccountBook
        get() = if (activeAccount == AccountKind.AI) aiBook else manualBook
    val cash: Double get() = activeBook.cash
    val positions: Map<String, Position> get() = activeBook.positions
    val orders: List<TradeRecord> get() = activeBook.orders
    val pendingOrders: List<PendingOrder> get() = activeBook.pendingOrders
    val realizedPnl: Double get() = activeBook.realizedPnl
    val totalFees: Double get() = activeBook.totalFees
}

data class AccountMetrics(
    val marketValue: Double,
    val totalAssets: Double,
    val totalPnl: Double,
    val totalPnlPct: Double,
    val todayPnl: Double,
    val positionPnl: Double,
    val cash: Double
)

data class FeeBreakdown(
    val commission: Double,
    val stampDuty: Double,
    val tradingFee: Double,
    val sfcLevy: Double,
    val afrcLevy: Double
) {
    val total: Double get() = commission + stampDuty + tradingFee + sfcLevy + afrcLevy
}

data class OrderTicket(
    val code: String,
    val side: Side
)

enum class MainTab(val label: String) {
    WATCHLIST("自选"),
    MARKET("行情"),
    TRADE("交易"),
    AI("AI"),
    PROFILE("我的")
}

enum class DetailTab(val label: String) {
    CHART("图表"),
    WARRANT("轮证"),
    NEWS("资讯"),
    ANALYSIS("分析"),
    COMPANY("公司")
}

enum class ChartPeriod(val label: String) {
    INTRADAY("分时"),
    FIVE_DAY("5日"),
    DAY_K("日K"),
    WEEK_K("周K"),
    MONTH_K("月K")
}

object StockCatalog {
    val defaultWatchlist = listOf("09911", "00700", "09988", "03690", "01810", "00941")

    val stocks: List<Stock> = listOf(
        Stock("09911", "赤子城科技", "科技", 2000, 8.57, "NEWBORNTOWN", 0),
        Stock("00700", "腾讯控股", "科技", 100, 350.40, "TENCENT", 1),
        Stock("09988", "阿里巴巴-W", "科技", 100, 151.20, "ALIBABA", 2),
        Stock("03690", "美团-W", "科技", 100, 102.40, "MEITUAN", 3),
        Stock("01810", "小米集团-W", "科技", 200, 41.25, "XIAOMI", 4),
        Stock("09618", "京东集团-SW", "科技", 50, 124.60, "JD.COM", 5),
        Stock("01024", "快手-W", "科技", 100, 63.75, "KUAISHOU", 6),
        Stock("09888", "百度集团-SW", "科技", 50, 121.80, "BAIDU", 7),
        Stock("09999", "网易-S", "科技", 100, 208.40, "NETEASE", 8),
        Stock("00981", "中芯国际", "科技", 500, 72.35, "SMIC", 9),
        Stock("02382", "舜宇光学科技", "科技", 100, 68.10, "SUNNY OPTICAL", 10),
        Stock("00941", "中国移动", "电讯", 500, 84.55, "CHINA MOBILE", 11),
        Stock("00728", "中国电信", "电讯", 2000, 5.98, "CHINA TELECOM", 12),
        Stock("00762", "中国联通", "电讯", 2000, 9.12, "CHINA UNICOM", 13),
        Stock("00005", "汇丰控股", "金融", 400, 103.60, "HSBC", 14),
        Stock("01299", "友邦保险", "金融", 200, 82.15, "AIA", 15),
        Stock("02318", "中国平安", "金融", 500, 61.30, "PING AN", 16),
        Stock("00388", "香港交易所", "金融", 100, 412.80, "HKEX", 17),
        Stock("01398", "工商银行", "金融", 1000, 6.12, "ICBC", 18),
        Stock("03988", "中国银行", "金融", 1000, 4.58, "BANK OF CHINA", 19),
        Stock("00011", "恒生银行", "金融", 100, 152.30, "HANG SENG BANK", 20),
        Stock("00883", "中国海洋石油", "能源", 1000, 20.44, "CNOOC", 21),
        Stock("00857", "中国石油股份", "能源", 2000, 8.06, "PETROCHINA", 22),
        Stock("01088", "中国神华", "能源", 500, 38.55, "CHINA SHENHUA", 23),
        Stock("02020", "安踏体育", "消费", 200, 94.70, "ANTA SPORTS", 24),
        Stock("02331", "李宁", "消费", 500, 19.84, "LI NING", 25),
        Stock("00291", "华润啤酒", "消费", 500, 29.65, "CR BEER", 26),
        Stock("06862", "海底捞", "消费", 1000, 17.92, "HAIDILAO", 27),
        Stock("01211", "比亚迪股份", "汽车", 500, 101.30, "BYD", 28),
        Stock("09868", "小鹏汽车-W", "汽车", 100, 78.65, "XPENG", 29),
        Stock("02015", "理想汽车-W", "汽车", 100, 91.40, "LI AUTO", 30),
        Stock("01801", "信达生物", "医药", 500, 82.40, "INNOVENT", 31),
        Stock("06160", "百济神州", "医药", 100, 183.20, "BEIGENE", 32),
        Stock("00027", "银河娱乐", "消费", 1000, 39.30, "GALAXY ENT", 33),
        Stock("01928", "金沙中国", "消费", 400, 20.15, "SANDS CHINA", 34),
        Stock("00016", "新鸿基地产", "地产", 500, 101.60, "SHK PROPERTIES", 35),
        Stock("01109", "华润置地", "地产", 500, 30.25, "CR LAND", 36),
        Stock("00001", "长和", "综合", 500, 51.10, "CKH HOLDINGS", 37),
        Stock("00002", "中电控股", "公用", 500, 69.40, "CLP HOLDINGS", 38),
        Stock("00006", "电能实业", "公用", 500, 55.20, "POWER ASSETS", 39)
    )

    /** Liquid, sector-diverse names scanned for the daily AI ranking. */
    val recommendationUniverse = listOf(
        "00700", "09988", "03690", "01810", "09911", "00941", "00005", "01299",
        "02318", "00388", "00883", "01088", "02020", "01211", "01801", "09888"
    )

    val sectors = listOf("全部", "科技", "金融", "消费", "能源", "医药", "地产", "电讯", "汽车", "公用", "综合")

    private val byCode = stocks.associateBy { it.code }

    fun find(code: String): Stock? = byCode[normalizeCode(code)]

    fun normalizeCode(input: String): String {
        val digits = input.filter { it.isDigit() }.takeLast(5)
        return digits.padStart(5, '0')
    }

    fun searchLocal(query: String): List<Stock> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val upper = q.uppercase()
        return stocks.filter {
            it.code.contains(q) || it.name.contains(q) ||
                it.englishName.uppercase().contains(upper)
        }
    }

    fun stockFromQuote(quote: StockQuote): Stock = find(quote.code) ?: Stock(
        code = quote.code,
        name = quote.name,
        sector = "港股",
        lotSize = quote.lotSize.coerceAtLeast(1),
        basePrice = quote.price,
        englishName = quote.name,
        paletteIndex = (quote.code.hashCode() and 0x7fffffff) % 12
    )
}

fun formatMoney(value: Double, digits: Int = 2): String {
    val sign = if (value < 0) "-" else ""
    val abs = kotlin.math.abs(value)
    return when {
        abs >= 100_000_000 -> String.format(Locale.US, "%s%.2f亿", sign, abs / 100_000_000.0)
        abs >= 10_000 -> String.format(Locale.US, "%s%.2f万", sign, abs / 10_000.0)
        else -> String.format(Locale.US, "%s%,.${digits}f", sign, abs)
    }
}

fun formatPrice(value: Double): String = String.format(Locale.US, "%.3f", value)

fun formatPct(value: Double): String = String.format(Locale.US, "%+.2f%%", value)

fun formatVolume(volume: Long): String = when {
    volume >= 100_000_000 -> String.format(Locale.US, "%.2f亿", volume / 100_000_000.0)
    volume >= 10_000 -> String.format(Locale.US, "%.1f万", volume / 10_000.0)
    else -> volume.toString()
}

fun formatBigMoney(value: Double): String = when {
    value >= 100_000_000 -> String.format(Locale.US, "%.2f亿", value / 100_000_000.0)
    value >= 10_000 -> String.format(Locale.US, "%.2f万", value / 10_000.0)
    else -> String.format(Locale.US, "%.2f", value)
}


fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MM/dd HH:mm", Locale.CHINA).format(Date(timestamp))

fun formatClock(timestamp: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(timestamp))

fun formatShortDate(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(timestamp))

fun Double.clamp(min: Double, max: Double): Double = kotlin.math.max(min, kotlin.math.min(max, this))

/**
 * Ensures the intraday series always ends at the same live quote shown at the
 * top of the detail screen. The last minute bar is replaced (or a new one is
 * appended) with the realtime quote snapshot, so the price header and the last
 * point of the chart cannot drift apart between minute fetches.
 */
private fun quoteMinuteOf(timestamp: String): String {
    val timeMatch = Regex("(\\d{1,2}:\\d{2}):\\d{2}").find(timestamp)
    return timeMatch?.groupValues?.get(1)?.padStart(5, '0')
        ?: SimpleDateFormat("HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Hong_Kong")
        }.format(Date())
}

/**
 * If a minute bar is already newer than the quote snapshot, lift the price
 * header to that bar instead of showing a slightly older header. This closes
 * the few-second gap right around minute boundaries.
 */
fun alignQuoteWithMinute(quote: StockQuote, points: List<PricePoint>): StockQuote {
    val last = points.lastOrNull() ?: return quote
    if (last.price <= 0.0 || last.time <= quoteMinuteOf(quote.timestamp)) return quote
    val change = last.price - quote.prevClose
    val changePct = if (quote.prevClose > 0) change / quote.prevClose * 100.0 else quote.changePct
    val high = if (quote.high > 0) maxOf(quote.high, last.price) else last.price
    val low = if (quote.low > 0) minOf(quote.low, last.price) else last.price
    val datePrefix = quote.timestamp.substringBefore(' ')
    val timestamp = if (datePrefix.contains("/") || datePrefix.contains("-")) {
        "$datePrefix ${last.time}:00"
    } else {
        quote.timestamp
    }
    return quote.copy(
        price = last.price,
        high = high,
        low = low,
        change = change,
        changePct = changePct,
        volume = last.volume,
        turnover = last.amount,
        amplitude = if (quote.prevClose > 0) (high - low) / quote.prevClose * 100.0 else quote.amplitude,
        timestamp = timestamp
    )
}

fun mergeQuoteIntoMinute(quote: StockQuote, points: List<PricePoint>): List<PricePoint> {
    if (quote.price <= 0.0) return points
    val live = PricePoint(
        time = quoteMinuteOf(quote.timestamp),
        price = quote.price,
        volume = quote.volume,
        amount = quote.turnover
    )
    if (points.isEmpty()) return listOf(live)
    val last = points.last()
    if (last.time > live.time) return points
    return if (last.time == live.time) {
        points.dropLast(1) + live
    } else {
        points + live
    }
}

object MarketClock {
    private val hk: TimeZone = TimeZone.getTimeZone("Asia/Hong_Kong")

    fun now(): Calendar = Calendar.getInstance(hk)

    fun isWeekday(calendar: Calendar = now()): Boolean {
        val day = calendar.get(Calendar.DAY_OF_WEEK)
        return day != Calendar.SATURDAY && day != Calendar.SUNDAY
    }

    fun isOpen(calendar: Calendar = now()): Boolean {
        if (!isWeekday(calendar)) return false
        val minutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        return (minutes in 570..719) || (minutes in 780..959)
    }

    fun statusLabel(calendar: Calendar = now()): String {
        if (!isWeekday(calendar)) return "休市"
        val minutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        return when {
            minutes < 570 -> "未开盘"
            minutes < 720 -> "交易中"
            minutes < 780 -> "午间休市"
            minutes < 960 -> "交易中"
            else -> "已收盘"
        }
    }

    fun clockText(calendar: Calendar = now()): String =
        String.format(
            Locale.US, "%02d/%02d %02d:%02d",
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE)
        )

    fun startOfDayHk(): Long {
        val calendar = now().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    fun todayKey(): String {
        val calendar = now()
        return String.format(
            Locale.US, "%04d%02d%02d",
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH)
        )
    }

    /** Calendar date in Hong Kong time, formatted yyyy-MM-dd. */
    fun todayDateKey(calendar: Calendar = now()): String = String.format(
        Locale.US, "%04d-%02d-%02d",
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1,
        calendar.get(Calendar.DAY_OF_MONTH)
    )

    /**
     * Trading date of a quote snapshot. Tencent timestamps look like
     * "2026/12/16 16:08:55"; fall back to the local date when absent.
     */
    fun quoteDateKey(raw: String, fallbackMillis: Long = System.currentTimeMillis()): String {
        val match = Regex("""(\d{4})[/-](\d{1,2})[/-](\d{1,2})""").find(raw)
        if (match != null) {
            return String.format(
                Locale.US, "%04d-%02d-%02d",
                match.groupValues[1].toInt(),
                match.groupValues[2].toInt(),
                match.groupValues[3].toInt()
            )
        }
        val calendar = Calendar.getInstance(hk).apply { timeInMillis = fallbackMillis }
        return todayDateKey(calendar)
    }
}
