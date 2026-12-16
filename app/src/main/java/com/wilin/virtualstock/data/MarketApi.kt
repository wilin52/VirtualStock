package com.wilin.virtualstock.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

/**
 * Public, delayed market data used by the simulator.
 *
 * Quotes/minute/K-line and stock search come from Tencent's public endpoints.
 * U.S. rates and the dollar index come from FRED. Aggregate reportable short
 * positions come from the SFC's weekly CSV. Headlines come from Google News RSS.
 * No broker connection or real order routing is involved.
 */
class MarketApi {

    suspend fun fetchQuotes(codes: List<String>): Map<String, StockQuote> = withContext(Dispatchers.IO) {
        val unique = codes.map {
            if (it.equals("HSI", ignoreCase = true)) "HSI" else StockCatalog.normalizeCode(it)
        }.distinct().take(60)
        if (unique.isEmpty()) return@withContext emptyMap()
        // "r_hk" is Tencent's real-time HK feed; the plain "hk" feed can lag.
        val query = unique.joinToString(",") { if (it == "HSI") "r_hkHSI" else "r_hk$it" }
        val raw = httpGet("https://qt.gtimg.cn/q=$query", Charset.forName("GBK"))
        val parsed = parseTencentQuotes(raw)
        parsed.associateBy { it.code }
    }

    suspend fun fetchQuote(code: String): StockQuote? = withContext(Dispatchers.IO) {
        fetchQuotes(listOf(code))[StockCatalog.normalizeCode(code)]
    }

    suspend fun searchStocks(query: String): List<Stock> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val local = StockCatalog.searchLocal(q)
        val remote = runCatching {
            val encoded = URLEncoder.encode(q, "UTF-8")
            val raw = httpGet("https://smartbox.gtimg.cn/s3/?q=$encoded&t=hk")
            parseSearch(raw)
        }.getOrDefault(emptyList())
        (local + remote)
            .associateBy { it.code }
            .values
            .sortedWith(compareByDescending<Stock> { StockCatalog.find(it.code) != null }
                .thenBy { it.code })
            .take(20)
    }

    suspend fun fetchMinute(code: String, quote: StockQuote? = null): List<PricePoint> =
        withContext(Dispatchers.IO) {
            val normalized = StockCatalog.normalizeCode(code)
            runCatching {
                val raw = httpGet("https://web.ifzq.gtimg.cn/appstock/app/minute/query?code=hk$normalized")
                val root = JSONObject(raw)
                val node = root.optJSONObject("data")?.optJSONObject("hk$normalized")
                    ?.optJSONObject("data")?.optJSONArray("data")
                    ?: return@runCatching emptyList()
                val points = mutableListOf<PricePoint>()
                for (i in 0 until node.length()) {
                    val row = node.optString(i).trim()
                    val parts = row.split("\\s+".toRegex())
                    if (parts.size < 2) continue
                    val time = parts[0].padStart(4, '0').let { "${it.take(2)}:${it.drop(2)}" }
                    val price = parts[1].toDoubleOrNull() ?: continue
                    val volume = parts.getOrNull(2)?.toDoubleOrNull()?.toLong() ?: 0L
                    val amount = parts.getOrNull(3)?.toDoubleOrNull() ?: 0.0
                    points += PricePoint(time, price, volume, amount)
                }
                collapseDuplicateMinutes(points)
            }.getOrElse {
                if (quote != null) syntheticMinute(quote) else emptyList()
            }
        }

    suspend fun fetchCandles(code: String, limit: Int = 90): List<Candle> =
        withContext(Dispatchers.IO) {
            val normalized = StockCatalog.normalizeCode(code)
            runCatching {
                val raw = httpGet(
                    "https://web.ifzq.gtimg.cn/appstock/app/hkfqkline/get" +
                        "?param=hk$normalized,day,,,$limit,qfq"
                )
                val root = JSONObject(raw)
                val holder = root.optJSONObject("data")?.optJSONObject("hk$normalized")
                val arr = holder?.optJSONArray("qfqday") ?: holder?.optJSONArray("day")
                    ?: return@runCatching emptyList()
                val candles = mutableListOf<Candle>()
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONArray(i) ?: continue
                    val date = row.optString(0)
                    val open = row.optDouble(1, Double.NaN)
                    val close = row.optDouble(2, Double.NaN)
                    val high = row.optDouble(3, Double.NaN)
                    val low = row.optDouble(4, Double.NaN)
                    if (open.isNaN() || close.isNaN() || high.isNaN() || low.isNaN()) continue
                    val volume = row.optDouble(5, 0.0).toLong()
                    candles += Candle(date, open, close, high, low, volume)
                }
                candles
            }.getOrDefault(emptyList())
        }

    suspend fun fetchNews(query: String, topic: String, limit: Int = 6): List<NewsItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode("$query when:3d", "UTF-8")
                val url = "https://news.google.com/rss/search?q=$encoded&hl=zh-CN&gl=CN&ceid=CN:zh-Hans"
                parseRss(httpGet(url), topic, limit)
            }.getOrDefault(emptyList())
        }

    suspend fun fetchMacro(): MacroData = withContext(Dispatchers.IO) {
        // FRED is the primary source. Treasury, the NY Fed and Frankfurter are
        // public fallbacks for networks where FRED is unreachable (for example
        // some mobile/emulator networks).
        coroutineScope {
            val fred10 = async { runCatching { fredSeries("DGS10") }.getOrDefault(emptyList()) }
            val treasury10 = async {
                runCatching { treasuryTenYearSeries() }.getOrDefault(emptyList())
            }
            val fredFed = async { runCatching { fredSeries("DFF") }.getOrDefault(emptyList()) }
            val nyFed = async { runCatching { nyFedEffrSeries() }.getOrDefault(emptyList()) }
            val fredDxy = async { runCatching { fredSeries("DTWEXBGS") }.getOrDefault(emptyList()) }
            val proxyDxy = async {
                runCatching { frankfurterDollarProxy() }.getOrDefault(emptyList())
            }
            val hsiQuote = async { runCatching { fetchQuotes(listOf("HSI"))["HSI"] }.getOrNull() }

            val usSeries = fred10.await().ifEmpty { treasury10.await() }
            val fedSeries = fredFed.await().ifEmpty { nyFed.await() }
            val dxySeries = fredDxy.await().ifEmpty { proxyDxy.await() }
            val usedTreasury = fred10.await().isEmpty() && usSeries.isNotEmpty()
            val usedNyFed = fredFed.await().isEmpty() && fedSeries.isNotEmpty()
            val usedProxy = fredDxy.await().isEmpty() && dxySeries.isNotEmpty()
            val hsi = hsiQuote.await()

            val us10y = usSeries.lastOrNull()?.second
            val us10yPrev = usSeries.dropLast(1).takeLast(5).firstOrNull()?.second
                ?: usSeries.dropLast(1).lastOrNull()?.second
            val fed = fedSeries.lastOrNull()?.second
            val fedPrev = fedSeries.dropLast(1).takeLast(20).firstOrNull()?.second
                ?: fedSeries.dropLast(1).lastOrNull()?.second
            val dollar = dxySeries.lastOrNull()?.second
            val dollarPrev = dxySeries.dropLast(1).takeLast(5).firstOrNull()?.second
                ?: dxySeries.dropLast(1).lastOrNull()?.second

            val sources = mutableListOf<String>()
            if (usSeries.isNotEmpty()) sources += if (usedTreasury) "美国财政部" else "FRED"
            if (fedSeries.isNotEmpty()) sources += if (usedNyFed) "纽约联储" else "FRED"
            if (dxySeries.isNotEmpty()) sources += if (usedProxy) "美元指数代理" else "FRED"

            MacroData(
                us10y = us10y,
                us10yChangeBp = if (us10y != null && us10yPrev != null) round((us10y - us10yPrev) * 1000) / 10 else null,
                fedRate = fed,
                fedChangeBp = if (fed != null && fedPrev != null) round((fed - fedPrev) * 1000) / 10 else null,
                dollarIndex = dollar,
                dollarChangePct = if (dollar != null && dollarPrev != null && dollarPrev != 0.0)
                    round((dollar / dollarPrev - 1.0) * 10000) / 100 else null,
                hsi = hsi?.price,
                hsiChangePct = hsi?.changePct,
                asOf = usSeries.lastOrNull()?.first ?: "",
                isLive = us10y != null || fed != null || dollar != null,
                source = sources.joinToString(" / "),
                dollarIsProxy = usedProxy
            )
        }
    }

    /** Daily Treasury par yield curve, current and previous calendar year. */
    private fun treasuryTenYearSeries(): List<Pair<String, Double>> {
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val rows = mutableListOf<Pair<String, Double>>()
        for (y in listOf(year - 1, year)) {
            val raw = runCatching {
                httpGet(
                    "https://home.treasury.gov/resource-center/data-chart-center/interest-rates/" +
                        "daily-treasury-rates.csv/$y/all?type=daily_treasury_yield_curve" +
                        "&field_tdr_date_value=$y&page&_format=csv"
                )
            }.getOrNull() ?: continue
            val lines = raw.lineSequence().filter { it.isNotBlank() }.toList()
            if (lines.size < 2) continue
            val header = lines.first().removePrefix("\uFEFF").split(",").map { it.trim().trim('"') }
            val tenYearIndex = header.indexOfFirst { it == "10 Yr" }
            if (tenYearIndex < 0) continue
            for (line in lines.drop(1)) {
                val parts = line.split(",")
                if (parts.size <= tenYearIndex) continue
                val value = parts[tenYearIndex].trim().toDoubleOrNull() ?: continue
                val date = parseUsDate(parts[0].trim()) ?: continue
                rows += date to value
            }
        }
        return rows.distinctBy { it.first }.sortedBy { it.first }
    }

    private fun parseUsDate(value: String): String? {
        val parsed = runCatching {
            SimpleDateFormat("MM/dd/yyyy", Locale.US).parse(value)
        }.getOrNull() ?: return null
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
    }

    /** NY Fed overnight effective federal funds rate. */
    private fun nyFedEffrSeries(): List<Pair<String, Double>> {
        val raw = httpGet("https://markets.newyorkfed.org/api/rates/unsecured/effr/last/40.json")
        val root = JSONObject(raw)
        val array = root.optJSONArray("refRates") ?: return emptyList()
        val rows = mutableListOf<Pair<String, Double>>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val date = item.optString("effectiveDate")
            val rate = item.optDouble("percentRate", Double.NaN)
            if (date.isNotBlank() && !rate.isNaN()) rows += date to rate
        }
        return rows.sortedBy { it.first }
    }

    /**
     * A DXY-style dollar proxy built from Frankfurter's ECB reference rates.
     * It uses the official DXY currency weights, but is not the licensed ICE index.
     */
    private fun frankfurterDollarProxy(): List<Pair<String, Double>> {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val end = Calendar.getInstance().time
        val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -20) }.time
        val url = "https://api.frankfurter.app/${format.format(start)}..${format.format(end)}" +
            "?from=USD&to=EUR,JPY,GBP,CAD,SEK,CHF"
        val root = JSONObject(httpGet(url))
        val rates = root.optJSONObject("rates") ?: return emptyList()
        val result = mutableListOf<Pair<String, Double>>()
        val keys = rates.keys()
        while (keys.hasNext()) {
            val date = keys.next()
            val values = rates.optJSONObject(date) ?: continue
            val eur = values.optDouble("EUR", Double.NaN)
            val jpy = values.optDouble("JPY", Double.NaN)
            val gbp = values.optDouble("GBP", Double.NaN)
            val cad = values.optDouble("CAD", Double.NaN)
            val sek = values.optDouble("SEK", Double.NaN)
            val chf = values.optDouble("CHF", Double.NaN)
            if (listOf(eur, jpy, gbp, cad, sek, chf).any { it.isNaN() || it <= 0.0 }) continue
            val dxy = 50.14348112 *
                (1.0 / eur).pow(0.576) *
                jpy.pow(0.136) *
                (1.0 / gbp).pow(0.119) *
                cad.pow(0.091) *
                sek.pow(0.042) *
                chf.pow(0.036)
            result += date to round(dxy * 1000) / 1000
        }
        return result.sortedBy { it.first }
    }

    suspend fun fetchShortPosition(code: String, totalShares: Double?): ShortPosition? =
        withContext(Dispatchers.IO) {
            val normalized = StockCatalog.normalizeCode(code)
            val table = runCatching { sfcShortTable() }.getOrNull() ?: return@withContext null
            val row = table[normalized] ?: table[normalized.trimStart('0')] ?: return@withContext null
            val shares = row.shares
            ShortPosition(
                code = normalized,
                shares = shares,
                valueHkd = row.value,
                reportDate = row.date,
                pctOfShares = if (totalShares != null && totalShares > 0) shares / totalShares * 100.0 else null
            )
        }

    fun demoQuote(stock: Stock): StockQuote {
        val seed = stock.code.toLongOrNull() ?: stock.code.hashCode().toLong()
        val random = Random(seed * 9973 + Calendar.getInstance().get(Calendar.DAY_OF_YEAR))
        val pct = (random.nextDouble() * 4.8 - 2.4)
        val price = if (stock.basePrice > 0) stock.basePrice else 10.0
        val prev = price / (1 + pct / 100.0)
        val open = prev * (1 + (random.nextDouble() - 0.5) * 0.01)
        val high = max(price, open) * (1 + random.nextDouble() * 0.008)
        val low = min(price, open) * (1 - random.nextDouble() * 0.008)
        val volume = (2_000_000 + random.nextInt(30_000_000)).toLong()
        val turnover = volume * price
        return StockQuote(
            code = stock.code,
            name = stock.name,
            price = round2(price),
            prevClose = round2(prev),
            open = round2(open),
            high = round2(high),
            low = round2(low),
            change = round2(price - prev),
            changePct = round2((price / prev - 1) * 100),
            volume = volume,
            turnover = turnover,
            peTtm = 9.0 + random.nextDouble() * 20,
            peStatic = 10.0 + random.nextDouble() * 25,
            marketCap = volume * price * 20,
            totalShares = volume * 20.0,
            lotSize = if (stock.lotSize > 0) stock.lotSize else 100,
            turnoverRate = 0.2 + random.nextDouble() * 1.2,
            amplitude = (high - low) / prev * 100,
            high52 = price * 1.5,
            low52 = price * 0.7,
            pb = 1.2 + random.nextDouble() * 4,
            averagePrice = (high + low + price) / 3,
            volumeRatio = 0.7 + random.nextDouble() * 2,
            timestamp = "离线演示行情",
            isLive = false
        )
    }

    fun buildOrderBook(quote: StockQuote): OrderBook {
        val tick = tickSize(quote.price)
        val minute = System.currentTimeMillis() / 60_000L
        val random = Random(quote.code.hashCode().toLong() * 131 + minute)
        // A slight, stable intraday skew makes the demo book feel alive without
        // pretending to be an exchange feed.
        val bidBias = 0.42 + random.nextDouble() * 0.25
        val bidStart = quote.price - tick
        val askStart = quote.price + tick * 2
        val brokers = listOf(
            "摩根士丹利" to "5460",
            "高盛" to "3448",
            "汇丰证券(亚洲)" to "8738",
            "J.P.摩根" to "5346",
            "中金香港" to "2288",
            "瑞银" to "7332",
            "花旗环球" to "9533",
            "美林远东" to "8118",
            "摩根大通" to "9201",
            "招商证券(香港)" to "6099"
        )
        val bids = List(10) { i ->
            val broker = brokers[(random.nextInt(brokers.size))]
            val base = if (random.nextDouble() < bidBias) 4_000 + random.nextInt(32_000)
            else random.nextInt(10_000)
            val size = if (random.nextDouble() < 0.08) 0 else (base / 1000) * 1000
            OrderBookLevel(
                price = roundTick(bidStart - i * tick),
                size = size,
                orderCount = if (size == 0) 0 else 1 + random.nextInt(4),
                brokerCode = broker.second,
                brokerName = broker.first
            )
        }
        val asks = List(10) { i ->
            val broker = brokers[(random.nextInt(brokers.size))]
            val base = if (random.nextDouble() > bidBias) 4_000 + random.nextInt(42_000)
            else random.nextInt(10_000)
            val size = if (random.nextDouble() < 0.08) 0 else (base / 1000) * 1000
            OrderBookLevel(
                price = roundTick(askStart + i * tick),
                size = size,
                orderCount = if (size == 0) 0 else 1 + random.nextInt(4),
                brokerCode = broker.second,
                brokerName = broker.first
            )
        }
        return OrderBook(bids, asks)
    }

    fun aggregateCandles(candles: List<Candle>, period: ChartPeriod): List<Candle> {
        if (candles.isEmpty()) return emptyList()
        if (period == ChartPeriod.DAY_K || period == ChartPeriod.INTRADAY || period == ChartPeriod.FIVE_DAY) {
            return if (period == ChartPeriod.FIVE_DAY) candles.takeLast(5) else candles
        }
        val calendar = Calendar.getInstance()
        val grouped = linkedMapOf<String, MutableList<Candle>>()
        for (candle in candles) {
            val key = runCatching {
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(candle.time)
                    ?: return@runCatching candle.time
                calendar.time = date
                when (period) {
                    ChartPeriod.WEEK_K -> {
                        val week = calendar.get(Calendar.WEEK_OF_YEAR)
                        "${calendar.get(Calendar.YEAR)}-W$week"
                    }
                    ChartPeriod.MONTH_K -> String.format(
                        Locale.US, "%04d-%02d",
                        calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1
                    )
                    else -> candle.time
                }
            }.getOrDefault(candle.time)
            grouped.getOrPut(key) { mutableListOf() } += candle
        }
        return grouped.values.map { group ->
            Candle(
                time = group.first().time,
                open = group.first().open,
                close = group.last().close,
                high = group.maxOf { it.high },
                low = group.minOf { it.low },
                volume = group.sumOf { it.volume }
            )
        }
    }

    fun syntheticMinute(quote: StockQuote): List<PricePoint> {
        val random = Random(quote.code.hashCode().toLong())
        val points = mutableListOf<PricePoint>()
        var price = quote.open
        val sessions = listOf(9 to 30, 10 to 0, 10 to 30, 11 to 0, 11 to 30, 12 to 0, 13 to 0, 13 to 30, 14 to 0, 14 to 30, 15 to 0, 15 to 30, 16 to 0)
        var cumulative = 0L
        for ((index, hm) in sessions.withIndex()) {
            val target = quote.open + (quote.price - quote.open) * (index + 1) / sessions.size
            price = price * 0.6 + target * 0.4 + (random.nextDouble() - 0.5) * quote.price * 0.002
            cumulative += (quote.volume / sessions.size) * (0.7 + random.nextDouble() * 0.6).toLong()
            points += PricePoint(
                time = String.format(Locale.US, "%02d:%02d", hm.first, hm.second),
                price = round2(price),
                volume = cumulative,
                amount = cumulative * price
            )
        }
        return points
    }

    fun syntheticCandles(quote: StockQuote, count: Int = 60): List<Candle> {
        val random = Random(quote.code.hashCode().toLong() * 17)
        var close = quote.price * 0.88
        val result = mutableListOf<Candle>()
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, -count)
        repeat(count) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
            if (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY ||
                calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
            ) return@repeat
            val open = close * (1 + (random.nextDouble() - 0.5) * 0.02)
            close = open * (1 + (random.nextDouble() - 0.48) * 0.035)
            val high = max(open, close) * (1 + random.nextDouble() * 0.012)
            val low = min(open, close) * (1 - random.nextDouble() * 0.012)
            result += Candle(
                time = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time),
                open = round2(open),
                close = round2(close),
                high = round2(high),
                low = round2(low),
                volume = (1_000_000 + random.nextInt(8_000_000)).toLong()
            )
        }
        return result
    }

    private fun collapseDuplicateMinutes(points: List<PricePoint>): List<PricePoint> {
        val output = mutableListOf<PricePoint>()
        for (p in points) {
            if (output.isNotEmpty() && output.last().time == p.time) {
                output[output.lastIndex] = p
            } else {
                output += p
            }
        }
        return output
    }

    private fun parseTencentQuotes(raw: String): List<StockQuote> {
        val result = mutableListOf<StockQuote>()
        val regex = Regex("v_[^=]+=\"([^\"]*)\"")
        for (match in regex.findAll(raw)) {
            val payload = match.groupValues[1]
            val f = payload.split("~")
            fun text(i: Int): String = f.getOrNull(i)?.trim().orEmpty()
            fun num(i: Int): Double? = text(i).toDoubleOrNull()
            val rawCode = text(2)
            val code = if (rawCode.all { char -> char.isDigit() }) {
                rawCode.padStart(5, '0')
            } else {
                rawCode
            }
            if (code.isBlank() || code.length > 8) continue
            val price = num(3) ?: continue
            if (price <= 0) continue
            val prev = num(4) ?: price
            val open = num(5) ?: prev
            val marketCapYi = num(45)
            val totalShares = num(69)?.takeIf { it > 0 }
            val lot = num(60)?.toInt()?.takeIf { it > 0 }
                ?: StockCatalog.find(code)?.lotSize ?: 100
            result += StockQuote(
                code = code,
                name = text(1),
                price = price,
                prevClose = prev,
                open = open,
                high = num(33) ?: price,
                low = num(34) ?: price,
                change = num(31) ?: (price - prev),
                changePct = num(32) ?: if (prev != 0.0) (price / prev - 1) * 100 else 0.0,
                volume = num(6)?.toLong() ?: 0L,
                turnover = num(37) ?: 0.0,
                peTtm = num(57)?.takeIf { it != 0.0 },
                peStatic = num(39)?.takeIf { it != 0.0 },
                marketCap = marketCapYi?.times(100_000_000),
                totalShares = totalShares,
                floatShares = num(70)?.takeIf { it > 0 },
                lotSize = lot,
                turnoverRate = num(59),
                amplitude = num(43),
                high52 = num(48)?.takeIf { it > 0 },
                low52 = num(49)?.takeIf { it > 0 },
                pb = num(58)?.takeIf { it != 0.0 },
                averagePrice = num(73)?.takeIf { it > 0 },
                volumeRatio = num(50),
                timestamp = text(30),
                currency = if (f.contains("HKD")) "HKD" else "HKD",
                isLive = true
            )
        }
        return result
    }

    private fun parseSearch(raw: String): List<Stock> {
        val payload = Regex("v_hint=\"([^\"]*)\"").find(raw)?.groupValues?.getOrNull(1)
            ?: return emptyList()
        if (payload == "N" || payload.isBlank()) return emptyList()
        return payload.split("^").mapNotNull { entry ->
            val parts = entry.split("~")
            if (parts.size < 3 || parts[0] != "hk") return@mapNotNull null
            val code = parts[1].padStart(5, '0')
            if (code.length != 5) return@mapNotNull null
            val name = decodeUnicodeEscapes(parts[2])
            StockCatalog.find(code) ?: Stock(
                code = code,
                name = name,
                sector = "港股",
                lotSize = 100,
                basePrice = 0.0,
                englishName = parts.getOrNull(3).orEmpty(),
                paletteIndex = abs(code.hashCode()) % 12
            )
        }
    }

    private fun decodeUnicodeEscapes(input: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            if (input[i] == '\\' && i + 5 < input.length && input[i + 1] == 'u') {
                val hex = input.substring(i + 2, i + 6)
                val value = hex.toIntOrNull(16)
                if (value != null) {
                    sb.append(value.toChar())
                    i += 6
                    continue
                }
            }
            sb.append(input[i])
            i++
        }
        return sb.toString()
    }

    private fun parseRss(xml: String, topic: String, limit: Int): List<NewsItem> {
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(StringReader(xml))
        val items = mutableListOf<NewsItem>()
        var inItem = false
        var title = ""
        var link = ""
        var pubDate = ""
        var source = ""
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "item" -> {
                        inItem = true
                        title = ""
                        link = ""
                        pubDate = ""
                        source = ""
                    }
                    "title" -> if (inItem) title = parser.nextText()
                    "link" -> if (inItem) link = parser.nextText()
                    "pubDate" -> if (inItem) pubDate = parser.nextText()
                    "source" -> if (inItem) source = parser.nextText()
                }
            } else if (event == XmlPullParser.END_TAG && parser.name == "item") {
                inItem = false
                if (title.isNotBlank()) {
                    var cleanTitle = title.trim()
                    if (source.isNotBlank() && cleanTitle.endsWith(" - $source")) {
                        cleanTitle = cleanTitle.removeSuffix(" - $source").trim()
                    }
                    items += NewsItem(
                        title = cleanTitle,
                        source = source.ifBlank { "Google News" },
                        url = link,
                        publishedAt = parseRssDate(pubDate),
                        topic = topic
                    )
                }
            }
            event = parser.next()
        }
        return items.distinctBy { it.title }.take(limit)
    }

    private fun parseRssDate(value: String): Long {
        if (value.isBlank()) return System.currentTimeMillis()
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss z",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            runCatching {
                return SimpleDateFormat(pattern, Locale.ENGLISH).parse(value)?.time
                    ?: System.currentTimeMillis()
            }
        }
        return System.currentTimeMillis()
    }

    private fun fredSeries(id: String): List<Pair<String, Double>> {
        val start = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -120) }
            .time.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(it) }
        val raw = httpGet(
            "https://fred.stlouisfed.org/graph/fredgraph.csv?id=$id&cosd=$start",
            Charsets.UTF_8
        )
        val rows = mutableListOf<Pair<String, Double>>()
        raw.lineSequence().drop(1).forEach { line ->
            val parts = line.split(",")
            if (parts.size >= 2) {
                val value = parts[1].trim().toDoubleOrNull() ?: return@forEach
                rows += parts[0].trim() to value
            }
        }
        return rows
    }

    private data class ShortCsvRow(val date: String, val shares: Long, val value: Double)

    private fun sfcShortTable(): Map<String, ShortCsvRow> {
        val cached = shortCache
        if (cached != null && System.currentTimeMillis() - cached.first < 12 * 60 * 60 * 1000L) {
            return cached.second
        }
        val raw = httpGet(
            "https://www.sfc.hk/en/Regulatory-functions/Market/Short-position-reporting/" +
                "Aggregated-reportable-short-positions-of-specified-shares/Latest-CSV",
            Charsets.UTF_8
        )
        val table = mutableMapOf<String, ShortCsvRow>()
        raw.removePrefix("\uFEFF").lineSequence().drop(1).forEach { line ->
            val parts = line.split(",")
            if (parts.size >= 5) {
                val code = parts[1].trim().trimStart('0')
                val shares = parts[3].trim().toLongOrNull() ?: return@forEach
                val value = parts[4].trim().toDoubleOrNull() ?: 0.0
                val normalized = code.padStart(5, '0')
                table[normalized] = ShortCsvRow(parts[0].trim(), shares, value)
            }
        }
        shortCache = System.currentTimeMillis() to table
        return table
    }

    private fun httpGet(url: String, charset: Charset = Charsets.UTF_8): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept", "*/*")
        }
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            if (status !in 200..299) {
                throw IllegalStateException("HTTP $status for ${URL(url).host}")
            }
            String(bytes, charset)
        } finally {
            connection.disconnect()
        }
    }

    private fun tickSize(price: Double): Double = when {
        price < 0.25 -> 0.001
        price < 0.5 -> 0.005
        price < 10.0 -> 0.005
        price < 20.0 -> 0.01
        price < 100.0 -> 0.02
        price < 200.0 -> 0.05
        price < 500.0 -> 0.1
        price < 1_000.0 -> 0.2
        else -> 0.5
    }

    private fun roundTick(value: Double): Double = round(value * 1000.0) / 1000.0

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0

    companion object {
        @Volatile
        private var shortCache: Pair<Long, Map<String, ShortCsvRow>>? = null

        private val quoteMemory = ConcurrentHashMap<String, StockQuote>()
    }
}
