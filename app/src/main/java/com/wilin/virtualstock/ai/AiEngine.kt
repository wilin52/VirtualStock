package com.wilin.virtualstock.ai

import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.Candle
import com.wilin.virtualstock.data.Factor
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.PricePoint
import com.wilin.virtualstock.data.ShortPosition
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.clamp
import kotlin.math.abs
import kotlin.math.round

/**
 * Transparent local quant engine. It is deliberately explainable: every number
 * on the AI screen maps to one of the factors below and to a public data source.
 * It is not a trained price predictor and must not be treated as advice.
 */
object AiEngine {

    private val factorWeights = linkedMapOf(
        "momentum" to 0.17,
        "flow" to 0.18,
        "technical" to 0.16,
        "rates" to 0.16,
        "dollar" to 0.07,
        "china" to 0.10,
        "news" to 0.10,
        "short" to 0.06
    )

    private val positiveWords = listOf(
        "降准", "降息", "宽松", "刺激", "支持", "提振", "利好", "增长", "回购", "增持",
        "盈利", "扭亏", "中标", "合作", "突破", "创新高", "超预期", "复苏", "扩张",
        "减税", "补贴", "优化", "稳定", "回暖", "净流入", "上调", "买入", "看多",
        "rally", "surge", "beat", "buyback", "upgrade", "growth"
    )
    private val negativeWords = listOf(
        "加息", "收紧", "监管", "处罚", "调查", "诉讼", "亏损", "下滑", "减持", "配售",
        "做空", "沽空", "卖空", "风险", "制裁", "关税", "冲突", "下调", "卖出", "违约",
        "裁员", "停牌", "退市", "暴跌", "净流出", "看空", "衰退", "通胀",
        "selloff", "miss", "downgrade", "probe", "lawsuit", "tariff", "recession"
    )

    fun analyze(
        quote: StockQuote,
        minute: List<PricePoint>,
        candles: List<Candle>,
        macro: MacroData,
        short: ShortPosition?,
        news: List<NewsItem>,
        candlesAreSynthetic: Boolean = false
    ): AiAnalysis {
        val flow = orderFlow(minute)
        val usableCandles = if (candlesAreSynthetic) emptyList() else candles
        val ma5 = movingAverage(usableCandles, 5)
        val ma20 = movingAverage(usableCandles, 20)
        val fiveDay = fiveDayReturn(usableCandles)
        val technicalLabel = when {
            ma5 == null || ma20 == null -> "样本不足"
            quote.price > ma5 && ma5 > ma20 -> "价 > MA5 > MA20"
            quote.price > ma5 -> "价 > MA5"
            quote.price < ma5 && ma5 < ma20 -> "价 < MA5 < MA20"
            else -> "价 < MA5"
        }
        val technicalScore = (when {
            ma5 == null || ma20 == null -> 0.0
            quote.price > ma5 && ma5 > ma20 -> 0.9
            quote.price > ma5 -> 0.35
            quote.price < ma5 && ma5 < ma20 -> -0.9
            else -> -0.35
        } + (fiveDay / 8.0).clamp(-0.35, 0.35)).coerceIn(-1.0, 1.0)

        val momentum = (quote.changePct / 4.0).clamp(-1.0, 1.0) * 0.6 +
            (fiveDay / 6.0).clamp(-1.0, 1.0) * 0.4
        val flowScore = (flow.buyRatio - 0.5) * 2.0

        val rateScore = buildRateScore(macro)
        val dollarScore = macro.dollarChangePct?.let { (-it / 1.0).clamp(-1.0, 1.0) } ?: 0.0
        val chinaNews = news.filter { it.topic == "中国政策" }
        val stockNews = news.filter { it.topic == "个股" || it.topic == "淡仓" }
        val chinaScore = sentiment(chinaNews)
        val stockNewsScore = sentiment(stockNews)
        val shortPct = short?.pctOfShares
        val shortScore = when {
            shortPct == null -> 0.0
            shortPct >= 8 -> -0.8
            shortPct >= 5 -> -0.5
            shortPct >= 3 -> -0.25
            shortPct >= 1 -> -0.1
            else -> 0.0
        }
        val factorAvailability = mapOf(
            "momentum" to (quote.price > 0.0 && quote.prevClose > 0.0),
            "flow" to (minute.size >= 10 && flow.buyVolume + flow.sellVolume > 0L),
            "technical" to (!candlesAreSynthetic && ma5 != null && ma20 != null),
            "rates" to (macro.isLive && (macro.us10yChangeBp != null || macro.fedChangeBp != null || macro.us10y != null || macro.fedRate != null)),
            "dollar" to (macro.isLive && macro.dollarChangePct != null),
            "china" to chinaNews.isNotEmpty(),
            "news" to stockNews.isNotEmpty(),
            "short" to (shortPct != null)
        )

        val weighted = mapOf(
            "momentum" to momentum,
            "flow" to flowScore,
            "technical" to technicalScore,
            "rates" to rateScore,
            "dollar" to dollarScore,
            "china" to chinaScore,
            "news" to stockNewsScore,
            "short" to shortScore
        )
        val score = aggregateFactorScore(weighted, factorAvailability.filterValues { it }.keys)

        val signal = signalForScore(score)
        val confidence = confidenceForScore(score)

        val factors = listOf(
            Factor(
                key = "momentum",
                label = "价格动量",
                value = "日内 ${formatSigned(quote.changePct)}% · 5日 ${formatSigned(fiveDay)}%",
                score = if (factorAvailability["momentum"] == true) momentum else 0.0,
                detail = if (quote.changePct >= 0) {
                    "日内走势偏强，短线资金愿意在现价附近承接。"
                } else {
                    "日内承压，反弹需要新的成交量配合。"
                },
                available = factorAvailability["momentum"] == true
            ),
            Factor(
                key = "flow",
                label = "主动买卖",
                value = "买盘 ${(flow.buyRatio * 100).roundToInt()}% · 卖盘 ${(100 - flow.buyRatio * 100).roundToInt()}%",
                score = if (factorAvailability["flow"] == true) flowScore else 0.0,
                detail = if (minute.size < 10) {
                    "分时样本不足，主动买卖估算参考价值有限。"
                } else {
                    "按逐分钟价格方向拆分成交量，当前主动买盘占比 ${(flow.buyRatio * 100).roundToInt()}%。"
                },
                available = factorAvailability["flow"] == true
            ),
            Factor(
                key = "technical",
                label = "技术结构",
                value = technicalLabel,
                score = if (factorAvailability["technical"] == true) technicalScore else 0.0,
                detail = if (candlesAreSynthetic) {
                    "行情接口未返回真实历史K线；合成K线仅用于展示，技术因子不参与评分。"
                } else if (ma5 != null && ma20 != null) {
                    "MA5 ${fmt(ma5)} / MA20 ${fmt(ma20)}，现价 ${fmt(quote.price)}。"
                } else {
                    "历史K线不足，暂不判断均线结构。"
                },
                available = factorAvailability["technical"] == true
            ),
            Factor(
                key = "rates",
                label = "美债与利率",
                value = macro.us10y?.let { "10Y ${String.format("%.2f", it)}%" } ?: "暂无数据",
                score = if (factorAvailability["rates"] == true) rateScore else 0.0,
                detail = buildString {
                    macro.us10yChangeBp?.let { append("5日变动 ${formatSigned(it)}bp；") }
                    macro.fedRate?.let { append("美联储有效利率 ${String.format("%.2f", it)}%；") }
                    append(
                        when {
                            rateScore < -0.15 -> "利率端对高估值资产形成压制。"
                            rateScore > 0.15 -> "利率端对估值形成一定支撑。"
                            else -> "利率环境对估值影响中性。"
                        }
                    )
                },
                available = factorAvailability["rates"] == true
            ),
            Factor(
                key = "dollar",
                label = "美元流动性",
                value = macro.dollarIndex?.let {
                    (if (macro.dollarIsProxy) "美元指数代理 " else "DXY ") + String.format("%.2f", it)
                } ?: "暂无数据",
                score = if (factorAvailability["dollar"] == true) dollarScore else 0.0,
                detail = macro.dollarChangePct?.let {
                    val direction = if (it > 0.05) "美元走强，通常不利于港股风险偏好" else if (it < -0.05) "美元走弱，对港股风险偏好偏正面" else "美元区间震荡"
                    "美元指数5日 ${formatSigned(it)}%。$direction。"
                } ?: "美元指数暂无数据。",
                available = factorAvailability["dollar"] == true
            ),
            Factor(
                key = "china",
                label = "中国政策",
                value = if (chinaNews.isEmpty()) "暂无症状" else "情绪 ${sentimentLabel(chinaScore)} · ${chinaNews.size}条",
                score = if (factorAvailability["china"] == true) chinaScore else 0.0,
                detail = if (chinaNews.isEmpty()) {
                    "未检索到近3日相关政策资讯，按中性处理。"
                } else {
                    "近期政策标题：" + chinaNews.take(2).joinToString("；") { it.title.take(32) }
                },
                available = factorAvailability["china"] == true
            ),
            Factor(
                key = "news",
                label = "个股资讯",
                value = if (stockNews.isEmpty()) "暂无症状" else "情绪 ${sentimentLabel(stockNewsScore)} · ${stockNews.size}条",
                score = if (factorAvailability["news"] == true) stockNewsScore else 0.0,
                detail = if (stockNews.isEmpty()) {
                    "未检索到近3日个股新闻，按中性处理。"
                } else {
                    "近期标题：" + stockNews.take(2).joinToString("；") { it.title.take(32) }
                },
                available = factorAvailability["news"] == true
            ),
            Factor(
                key = "short",
                label = "淡仓压力",
                value = shortPct?.let { "${String.format("%.2f", it)}% 已发行股本" } ?: "暂无申报",
                score = if (factorAvailability["short"] == true) shortScore else 0.0,
                detail = short?.let {
                    "SFC 最近一期合计淡仓 ${formatShares(it.shares)} 股，市值约 HK$ ${formatMoneyShort(it.valueHkd)}；申报日期 ${it.reportDate}。"
                } ?: "未取得 SFC 淡仓申报数据。",
                available = factorAvailability["short"] == true
            )
        )

        val sorted = factors.sortedByDescending { it.score }
        val best = sorted.first()
        val worst = sorted.last()
        val signalWord = when (signal) {
            Signal.BUY -> "偏多"
            Signal.SELL -> "偏空"
            Signal.HOLD -> "中性"
        }
        val summary = buildString {
            append("综合评分 ${formatSigned(score * 100.0)}，判断为「$signalWord」，信号强度 $confidence/100。")
            if (best.score > 0.12) append("主要支撑来自${best.label}（${best.value}）。")
            if (worst.score < -0.12) append("主要拖累来自${worst.label}（${worst.value}）。")
            if (shortPct != null && shortPct >= 3) {
                append("SFC 淡仓占股本 ${String.format("%.2f", shortPct)}%，空头回补可能放大波动。")
            }
        }
        val action = when (signal) {
            Signal.BUY -> "分批建仓，首笔不超过计划仓位的 1/3；跌破支撑位或信号转弱时减仓。"
            Signal.SELL -> "以减仓/观望为主，不逆势加仓；若持仓较重，优先降低仓位。"
            Signal.HOLD -> "等待价格与成交量给出方向，暂不追涨杀跌；已有仓位按止盈止损执行。"
        }
        val support = usableCandles.takeLast(20).minOfOrNull { it.low } ?: quote.price * 0.95
        val resistance = usableCandles.takeLast(20).maxOfOrNull { it.high } ?: quote.price * 1.05
        val risks = buildList {
            if (shortPct != null && shortPct >= 3) add("淡仓占比 ${String.format("%.2f", shortPct)}%，可能出现剧烈双向波动。")
            if ((macro.us10yChangeBp ?: 0.0) > 5) add("美债收益率快速上行，可能压制港股估值。")
            if (news.isEmpty()) add("未获取到足够新闻，信息面判断不完整。")
            if (!quote.isLive) add("当前为离线演示行情，不能用于真实决策。")
            add("公开行情可能延迟，模拟成交不构成真实市场流动性。")
        }
        val macroDate = macro.asOf.ifBlank { "近期" }
        val quality = buildString {
            append(if (quote.isLive) "行情：公开实时快照" else "行情：离线演示")
            append(" · 宏观：")
            append(if (macro.isLive) "${macro.source.ifBlank { "FRED" }}（$macroDate）" else "暂不可用")
            append(" · 淡仓：")
            append(if (short != null) "SFC ${short.reportDate}" else "无数据")
            append(" · 资讯：${news.size}条")
            append(" · 因子数据覆盖：${factorAvailability.values.count { it }}/8")
            if (candlesAreSynthetic) append(" · 技术K线：合成展示数据，未用于评分")
        }
        return AiAnalysis(
            signal = signal,
            confidence = confidence,
            score = round(score * 1000) / 1000,
            summary = summary,
            factors = factors,
            actionPlan = action,
            risks = risks,
            support = support,
            resistance = resistance,
            model = "本地量化引擎",
            newsCount = news.size,
            dataQuality = quality
        )
    }

    /**
     * Number of factors that point in the same direction as the final signal.
     * Used by the optional "minimum confirming factors" strategy setting.
     */
    /** BUY / HOLD / SELL from a -1..1 score, shared with the online parser. */
    fun signalForScore(score: Double): Signal = when {
        score >= 0.18 -> Signal.BUY
        score <= -0.18 -> Signal.SELL
        else -> Signal.HOLD
    }

    /** A deterministic signal-strength display derived from score, not a probability. */
    fun confidenceForScore(score: Double): Int {
        val magnitude = abs(score)
        return if (magnitude < 0.08) {
            (46 + magnitude * 80).roundToInt().coerceIn(45, 58)
        } else {
            (54 + magnitude * 40).roundToInt().coerceIn(52, 92)
        }
    }

    fun confirmingFactorCount(analysis: AiAnalysis): Int {
        val direction = when (analysis.signal) {
            Signal.BUY -> 1.0
            Signal.SELL -> -1.0
            Signal.HOLD -> return 0
        }
        return analysis.factors.count { it.available && it.score * direction >= 0.15 }
    }

    /** Aggregate factor scores using the same fixed weights for local and online analysis. */
    fun aggregateFactorScore(scores: Map<String, Double>, availableKeys: Set<String> = factorWeights.keys): Double = factorWeights.entries
        .sumOf { (key, weight) ->
            val score = scores[key]?.takeIf { it.isFinite() }?.coerceIn(-1.0, 1.0) ?: 0.0
            (if (key in availableKeys) score else 0.0) * weight
        }
        .coerceIn(-1.0, 1.0)

    private fun buildRateScore(macro: MacroData): Double {
        var score = 0.0
        macro.us10yChangeBp?.let { score += (-it / 15.0).clamp(-1.0, 1.0) * 0.7 }
        macro.us10y?.let { if (it >= 4.5) score -= 0.2 }
        macro.fedChangeBp?.let {
            score += when {
                it >= 10 -> -0.8
                it > 0 -> -0.45
                it <= -10 -> 0.5
                it < 0 -> 0.25
                else -> 0.0
            }
        }
        macro.fedRate?.let { if (it >= 5.0) score -= 0.15 }
        return score.clamp(-1.0, 1.0)
    }

    private fun sentiment(items: List<NewsItem>): Double {
        if (items.isEmpty()) return 0.0
        var positive = 0
        var negative = 0
        for (item in items) {
            val text = item.title.lowercase()
            if (positiveWords.any { text.contains(it) }) positive++
            if (negativeWords.any { text.contains(it) }) negative++
        }
        return ((positive - negative).toDouble() / (positive + negative + 1)).clamp(-1.0, 1.0)
    }

    private fun sentimentLabel(score: Double): String = when {
        score > 0.25 -> "偏暖"
        score < -0.25 -> "偏冷"
        else -> "中性"
    }

    private fun movingAverage(candles: List<Candle>, period: Int): Double? {
        if (candles.size < period) return null
        return candles.takeLast(period).sumOf { it.close } / period
    }

    private fun fiveDayReturn(candles: List<Candle>): Double {
        if (candles.size < 6) return 0.0
        val old = candles[candles.size - 6].close
        if (old <= 0) return 0.0
        return (candles.last().close / old - 1.0) * 100.0
    }

    private data class Flow(val buyRatio: Double, val buyVolume: Long, val sellVolume: Long)

    private fun orderFlow(points: List<PricePoint>): Flow {
        if (points.size < 2) return Flow(0.5, 0, 0)
        var buy = 0L
        var sell = 0L
        var previous = points.first()
        for (i in 1 until points.size) {
            val current = points[i]
            val delta = (current.volume - previous.volume).coerceAtLeast(0)
            if (delta > 0) {
                when {
                    current.price > previous.price -> buy += delta
                    current.price < previous.price -> sell += delta
                    else -> {
                        buy += delta / 2
                        sell += delta / 2
                    }
                }
            }
            previous = current
        }
        val total = buy + sell
        return Flow(if (total == 0L) 0.5 else buy.toDouble() / total, buy, sell)
    }

    private fun fmt(value: Double): String = String.format("%.3f", value)

    private fun formatSigned(value: Double): String = String.format("%+.2f", value)

    private fun formatShares(value: Long): String = when {
        value >= 100_000_000 -> String.format("%.2f亿", value / 100_000_000.0)
        value >= 10_000 -> String.format("%.1f万", value / 10_000.0)
        else -> value.toString()
    }

    private fun formatMoneyShort(value: Double): String = when {
        value >= 100_000_000 -> String.format("%.2f亿", value / 100_000_000.0)
        value >= 10_000 -> String.format("%.1f万", value / 10_000.0)
        else -> String.format("%.0f", value)
    }

    private fun Double.roundToInt(): Int = kotlin.math.round(this).toInt()
}
