package com.wilin.virtualstock.data

import com.wilin.virtualstock.ai.AiEngine
import com.wilin.virtualstock.ai.LlmClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

data class QuoteBundle(
    val quotes: Map<String, StockQuote>,
    val liveCount: Int,
    val updatedAt: Long = System.currentTimeMillis()
)

data class StockDetailData(
    val quote: StockQuote,
    val minute: List<PricePoint>,
    val candles: List<Candle>,
    val orderBook: OrderBook,
    val candlesAreSynthetic: Boolean = false
)

private data class CandleCacheEntry(val at: Long, val candles: List<Candle>, val synthetic: Boolean)

private data class RecommendationCandidate(
    val item: RecommendationItem,
    val short: ShortPosition?
)

class MarketRepository(private val api: MarketApi = MarketApi()) {

    private val quoteCache = ConcurrentHashMap<String, StockQuote>()
    private val minuteCache = ConcurrentHashMap<String, Pair<Long, List<PricePoint>>>()
    private val candleCache = ConcurrentHashMap<String, CandleCacheEntry>()
    private var macroCache: Pair<Long, MacroData>? = null
    private var macroNewsCache: Pair<Long, List<NewsItem>>? = null
    private var shortCache: Pair<String, ShortPosition?>? = null

    suspend fun loadQuotes(codes: List<String>): QuoteBundle {
        val unique = codes.map { StockCatalog.normalizeCode(it) }.distinct()
        val fetched = runCatching { api.fetchQuotes(unique) }.getOrDefault(emptyMap())
        val result = LinkedHashMap<String, StockQuote>()
        var liveCount = 0
        for (code in unique) {
            val live = fetched[code]
            if (live != null) {
                quoteCache[code] = live
                result[code] = live
                liveCount++
            } else {
                val cached = quoteCache[code]
                if (cached != null) {
                    result[code] = cached
                    if (cached.isLive) liveCount++
                } else {
                    val stock = StockCatalog.find(code)
                    if (stock != null) {
                        val demo = api.demoQuote(stock)
                        result[code] = demo
                    }
                }
            }
        }
        return QuoteBundle(result, liveCount)
    }

    suspend fun loadQuote(code: String): StockQuote? {
        val normalized = StockCatalog.normalizeCode(code)
        val bundle = loadQuotes(listOf(normalized))
        return bundle.quotes[normalized]
    }

    suspend fun search(query: String): List<Stock> = api.searchStocks(query)

    suspend fun loadDetail(code: String): StockDetailData? {
        val normalized = StockCatalog.normalizeCode(code)
        val quote = loadQuote(normalized) ?: return null
        val minuteNow = System.currentTimeMillis()
        val minute = minuteCache[normalized]
            ?.takeIf { minuteNow - it.first < 30_000 }
            ?.second
            ?: api.fetchMinute(normalized, quote).also {
                minuteCache[normalized] = minuteNow to it
            }
        val candleNow = System.currentTimeMillis()
        val cachedCandles = candleCache[normalized]
            ?.takeIf { candleNow - it.at < 10 * 60_000 }
        val candleEntry = cachedCandles ?: run {
            val liveCandles = api.fetchCandles(normalized, 500)
            CandleCacheEntry(
                at = candleNow,
                candles = liveCandles.ifEmpty { api.syntheticCandles(quote) },
                synthetic = liveCandles.isEmpty()
            ).also { candleCache[normalized] = it }
        }
        return StockDetailData(
            quote = quote,
            minute = mergeQuoteIntoMinute(quote, minute),
            candles = candleEntry.candles,
            orderBook = api.buildOrderBook(quote),
            candlesAreSynthetic = candleEntry.synthetic
        )
    }

    suspend fun loadFreshMinute(code: String): List<PricePoint> =
        api.fetchMinute(StockCatalog.normalizeCode(code), null)

    suspend fun loadMacro(force: Boolean = false): MacroData {
        val cached = macroCache
        if (!force && cached != null && System.currentTimeMillis() - cached.first < 10 * 60_000) {
            return cached.second
        }
        val macro = runCatching { api.fetchMacro() }.getOrElse {
            MacroData(isLive = false, asOf = "暂不可用")
        }
        macroCache = System.currentTimeMillis() to macro
        return macro
    }

    suspend fun loadShortPosition(quote: StockQuote, force: Boolean = false): ShortPosition? {
        val key = quote.code
        val cached = shortCache
        if (!force && cached != null && cached.first == key) return cached.second
        val short = api.fetchShortPosition(key, quote.totalShares)
        shortCache = key to short
        return short
    }

    suspend fun loadNewsBundle(quote: StockQuote): List<NewsItem> = coroutineScope {
        val jobs = listOf(
            async { api.fetchNews("${quote.name} ${quote.code}", "个股") },
            async { api.fetchNews("美联储 利率", "美联储") },
            async { api.fetchNews("美国国债 收益率", "美债") },
            async { api.fetchNews("中国 经济 政策 港股", "中国政策") },
            async { api.fetchNews("${quote.name} 沽空 卖空", "淡仓") },
            async { api.fetchNews("恒生指数 港股", "港股") }
        )
        jobs.awaitAll().flatten()
            .distinctBy { it.title }
            .sortedByDescending { it.publishedAt }
            .take(16)
    }

    suspend fun loadQuestionNews(query: String, limit: Int = 5): List<NewsItem> =
        api.fetchNews(query, "问答检索", limit)

    /** Real daily candles only; never falls back to synthetic data for Q&A retrieval. */
    suspend fun loadLiveCandles(code: String, limit: Int = 120): List<Candle> =
        api.fetchCandles(StockCatalog.normalizeCode(code), limit)

    suspend fun loadMacroNews(): List<NewsItem> {
        val cached = macroNewsCache
        if (cached != null && System.currentTimeMillis() - cached.first < 5 * 60_000) {
            return cached.second
        }
        val news = coroutineScope {
            val jobs = listOf(
                async { api.fetchNews("美联储 利率", "美联储", 5) },
                async { api.fetchNews("美国国债 收益率", "美债", 5) },
                async { api.fetchNews("中国 经济 政策 港股", "中国政策", 5) },
                async { api.fetchNews("恒生指数 港股", "港股", 5) }
            )
            jobs.awaitAll().flatten()
                .distinctBy { it.title }
                .sortedByDescending { it.publishedAt }
                .take(14)
        }
        macroNewsCache = System.currentTimeMillis() to news
        return news
    }

    /**
     * Daily ranking. Uses the local AiEngine for the full universe, then
     * optionally re-scores the top and bottom candidates with the configured
     * online model to avoid a full-universe token bill.
     */
    suspend fun scanRecommendations(
        codes: List<String>,
        aiSettings: AiSettings? = null,
        onlineTopN: Int = 10
    ): List<RecommendationItem> {
        val unique = codes.map { StockCatalog.normalizeCode(it) }.distinct().take(24)
        if (unique.isEmpty()) return emptyList()
        val quotes = runCatching { api.fetchQuotes(unique) }.getOrDefault(emptyMap())
        if (quotes.isEmpty()) return emptyList()
        val macro = loadMacro()
        val macroNews = runCatching { loadMacroNews() }.getOrDefault(emptyList())
        // Warm the SFC table once so concurrent per-stock lookups hit the cache.
        runCatching {
            quotes.values.firstOrNull()?.let { api.fetchShortPosition(it.code, it.totalShares) }
        }
        val gate = Semaphore(6)
        val candidates = coroutineScope {
            unique.map { code ->
                async {
                    gate.withPermit {
                        val quote = quotes[code] ?: return@withPermit null
                        val minute = runCatching { api.fetchMinute(code, null) }.getOrDefault(emptyList())
                        val candles = runCatching { api.fetchCandles(code, 120) }.getOrDefault(emptyList())
                        val short = runCatching { api.fetchShortPosition(code, quote.totalShares) }.getOrNull()
                        val analysis = AiEngine.analyze(quote, minute, candles, macro, short, macroNews)
                        RecommendationCandidate(RecommendationItem(quote, analysis), short)
                    }
                }
            }.awaitAll().filterNotNull()
        }
        var items = candidates.sortedByDescending { it.item.analysis.score }.map { it.item }
        if (aiSettings != null && aiSettings.configured && candidates.size > 1) {
            val sorted = candidates.sortedByDescending { it.item.analysis.score }
            val half = (onlineTopN / 2).coerceAtLeast(3)
            val longs = sorted.take(half)
            val shorts = sorted.takeLast(half)
            val picked = (longs + shorts).distinctBy { it.item.quote.code }
            val refined = items.associateBy { it.quote.code }.toMutableMap()
            for (candidate in picked) {
                val online = runCatching {
                    LlmClient(aiSettings).enhance(
                        quote = candidate.item.quote,
                        local = candidate.item.analysis,
                        macro = macro,
                        short = candidate.short,
                        news = macroNews
                    )
                }.getOrNull()
                if (online != null) {
                    refined[candidate.item.quote.code] = candidate.item.copy(analysis = online)
                }
            }
            items = refined.values.sortedByDescending { it.analysis.score }
        }
        return items
    }

    suspend fun analyze(
        quote: StockQuote,
        minute: List<PricePoint>,
        candles: List<Candle>,
        macro: MacroData,
        short: ShortPosition?,
        news: List<NewsItem>,
        aiSettings: AiSettings,
        candlesAreSynthetic: Boolean = false
    ): AiAnalysis {
        val local = AiEngine.analyze(quote, minute, candles, macro, short, news, candlesAreSynthetic)
        if (!aiSettings.configured) return local
        val remote = runCatching {
            LlmClient(aiSettings).enhance(quote, local, macro, short, news)
        }.getOrNull()
        return remote ?: local.copy(
            model = "本地量化引擎（在线模型调用失败）"
        )
    }

    fun aggregateCandles(candles: List<Candle>, period: ChartPeriod): List<Candle> =
        api.aggregateCandles(candles, period)

    fun buildOrderBook(quote: StockQuote): OrderBook = api.buildOrderBook(quote)

    fun demoQuote(stock: Stock): StockQuote = api.demoQuote(stock)
}
