package com.wilin.virtualstock.ai

import com.wilin.virtualstock.data.AccountBook
import com.wilin.virtualstock.data.AiDecisionSnapshot
import com.wilin.virtualstock.data.AutoTradeLog
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.TradingEngine
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatShortDate
import org.json.JSONObject
import java.util.Locale

data class ReviewedTrade(
    val order: TradeRecord,
    val log: AutoTradeLog?,
    val outcomePnl: Double?,
    val outcomePct: Double?,
    val outcomeLabel: String
)

data class AiReviewResult(
    val autoTrades: Int,
    val closedTrades: Int,
    val winningTrades: Int,
    val winRatePct: Double,
    val realizedPnl: Double,
    val openPnl: Double,
    val totalPnl: Double,
    val aiReturnPct: Double,
    val manualReturnPct: Double,
    val aiAccountTotal: Double,
    val manualAccountTotal: Double,
    val totalFees: Double,
    val stopLossCount: Int,
    val takeProfitCount: Int,
    val signalSellCount: Int,
    val narrative: String,
    val lessons: List<String>,
    val trades: List<ReviewedTrade>,
    val decisionTracking: DecisionTrackingSummary = DecisionTrackingSummary(),
    val generatedAt: Long = System.currentTimeMillis(),
    val model: String = "本地复盘模型"
)

data class DecisionTrackingSummary(
    val snapshotCount: Int = 0,
    val avgAvailableFactorCount: Double = 0.0,
    val oneHourCount: Int = 0,
    val oneHourHitRatePct: Double = 0.0,
    val oneHourAvgNetReturnPct: Double = 0.0,
    val oneDayCount: Int = 0,
    val oneDayHitRatePct: Double = 0.0,
    val oneDayAvgNetReturnPct: Double = 0.0,
    val byModel: List<DecisionModelTracking> = emptyList()
)

data class DecisionModelTracking(
    val model: String,
    val snapshotCount: Int,
    val avgAvailableFactorCount: Double,
    val oneHourCount: Int,
    val oneHourHitRatePct: Double,
    val oneHourAvgNetReturnPct: Double,
    val oneDayCount: Int,
    val oneDayHitRatePct: Double,
    val oneDayAvgNetReturnPct: Double
)

/**
 * Reviews the isolated AI account: closed-trade win rate, open P&L, execution
 * reasons, stop/take behaviour and a head-to-head comparison with the manual
 * account. It is a rule-based retrospective, not a promise of future returns.
 */
object ReviewEngine {

    private val autoSources = setOf(
        OrderSource.AUTO, OrderSource.STOP_LOSS, OrderSource.TAKE_PROFIT
    )

    fun review(
        aiBook: AccountBook,
        manualBook: AccountBook,
        initialCapital: Double,
        autoLogs: List<AutoTradeLog>,
        quotes: Map<String, StockQuote>,
        decisionSnapshots: List<AiDecisionSnapshot> = emptyList()
    ): AiReviewResult {
        val aiOrders = aiBook.orders.filter { it.source in autoSources }
        val aiMetrics = TradingEngine.metrics(aiBook, quotes, initialCapital)
        val manualMetrics = TradingEngine.metrics(manualBook, quotes, initialCapital)
        val logsById = autoLogs.filter { it.tradeId.isNotBlank() }.associateBy { it.tradeId }
        val sells = aiOrders.filter { it.side == Side.SELL }
        val winning = sells.count { it.realizedPnl > 0.0 }
        val winRate = if (sells.isEmpty()) 0.0 else winning * 100.0 / sells.size
        val openPnl = aiBook.positions.values.sumOf { position ->
            val price = quotes[position.code]?.price ?: position.avgCost
            (price - position.avgCost) * position.quantity
        }
        val stops = aiOrders.count { it.source == OrderSource.STOP_LOSS }
        val takes = aiOrders.count { it.source == OrderSource.TAKE_PROFIT }
        val signalSells = aiOrders.count {
            it.side == Side.SELL && it.source == OrderSource.AUTO
        }
        val trades = aiOrders.map { order ->
            val log = logsById[order.id]
            when (order.side) {
                Side.SELL -> ReviewedTrade(
                    order = order,
                    log = log,
                    outcomePnl = order.realizedPnl,
                    outcomePct = if (order.costBasis > 0) order.realizedPnl / order.costBasis * 100.0 else null,
                    outcomeLabel = if (order.realizedPnl >= 0) "已实现盈利" else "已实现亏损"
                )
                Side.BUY -> ReviewedTrade(
                    order = order,
                    log = log,
                    outcomePnl = null,
                    outcomePct = null,
                    outcomeLabel = "建仓"
                )
            }
        }
        val aiReturn = aiMetrics.totalPnlPct
        val manualReturn = manualMetrics.totalPnlPct
        val aiLead = aiReturn - manualReturn
        val narrative = buildNarrative(
            aiReturn, manualReturn, aiLead, aiMetrics.totalPnl, sells.size, winRate,
            aiMetrics.totalAssets, manualMetrics.totalAssets, stops, takes, signalSells,
            aiOrders.size, aiBook.totalFees, openPnl
        )
        val lessons = buildLessons(
            aiOrders.size, sells.size, winRate, stops, takes, aiLead, aiBook.totalFees
        )
        return AiReviewResult(
            autoTrades = aiOrders.size,
            closedTrades = sells.size,
            winningTrades = winning,
            winRatePct = winRate,
            realizedPnl = aiBook.realizedPnl,
            openPnl = openPnl,
            totalPnl = aiMetrics.totalPnl,
            aiReturnPct = aiReturn,
            manualReturnPct = manualReturn,
            aiAccountTotal = aiMetrics.totalAssets,
            manualAccountTotal = manualMetrics.totalAssets,
            totalFees = aiBook.totalFees,
            stopLossCount = stops,
            takeProfitCount = takes,
            signalSellCount = signalSells,
            narrative = narrative,
            lessons = lessons,
            trades = trades,
            decisionTracking = trackDecisions(decisionSnapshots)
        )
    }

    private data class DirectionalOutcome(val hit: Boolean, val netReturnPct: Double)

    private fun trackDecisions(snapshots: List<AiDecisionSnapshot>): DecisionTrackingSummary {
        val ordered = snapshots.filter { it.isLive && it.price > 0.0 }.sortedBy { it.timestamp }
        val directional = ordered.filter { it.signal != com.wilin.virtualstock.data.Signal.HOLD }
        fun outcomes(
            currentSnapshots: List<AiDecisionSnapshot>,
            horizonMs: Long,
            maxDelayMs: Long
        ): List<DirectionalOutcome> = currentSnapshots.mapNotNull { current ->
            val target = current.timestamp + horizonMs
            val future = ordered.firstOrNull {
                it.code == current.code && it.timestamp >= target && it.timestamp <= target + maxDelayMs
            } ?: return@mapNotNull null
            if (current.budgetHkd <= 0.0 || current.lotSize <= 0) return@mapNotNull null
            val quantity = TradingEngine.quantityForBudget(
                current.budgetHkd * 0.995,
                current.price,
                current.lotSize
            )
            if (quantity <= 0) return@mapNotNull null
            val notional = quantity * current.price
            val marketReturn = (future.price / current.price - 1.0) * 100.0
            val directionalReturn = if (current.signal == com.wilin.virtualstock.data.Signal.BUY) marketReturn else -marketReturn
            val fees = TradingEngine.fees(notional, Side.BUY).total + TradingEngine.fees(notional, Side.SELL).total
            val netReturn = directionalReturn - fees / notional * 100.0
            DirectionalOutcome(netReturn > 0.0, netReturn)
        }
        fun hitRate(items: List<DirectionalOutcome>) =
            if (items.isEmpty()) 0.0 else items.count { it.hit } * 100.0 / items.size
        fun average(items: List<DirectionalOutcome>) =
            if (items.isEmpty()) 0.0 else items.sumOf { it.netReturnPct } / items.size
        val oneHour = outcomes(directional, 60 * 60_000L, 2 * 60 * 60_000L)
        val oneDay = outcomes(directional, 24 * 60 * 60_000L, 48 * 60 * 60_000L)
        fun summaryFor(model: String, modelSnapshots: List<AiDecisionSnapshot>): DecisionModelTracking {
            val modelDirectional = modelSnapshots.filter { it.signal != com.wilin.virtualstock.data.Signal.HOLD }
            val hour = outcomes(modelDirectional, 60 * 60_000L, 2 * 60 * 60_000L)
            val day = outcomes(modelDirectional, 24 * 60 * 60_000L, 48 * 60 * 60_000L)
            return DecisionModelTracking(
                model = model,
                snapshotCount = modelSnapshots.size,
                avgAvailableFactorCount = modelSnapshots.map { it.availableFactors.size }.average().takeIf { it.isFinite() } ?: 0.0,
                oneHourCount = hour.size,
                oneHourHitRatePct = hitRate(hour),
                oneHourAvgNetReturnPct = average(hour),
                oneDayCount = day.size,
                oneDayHitRatePct = hitRate(day),
                oneDayAvgNetReturnPct = average(day)
            )
        }
        return DecisionTrackingSummary(
            snapshotCount = ordered.size,
            avgAvailableFactorCount = ordered.map { it.availableFactors.size }.average().takeIf { it.isFinite() } ?: 0.0,
            oneHourCount = oneHour.size,
            oneHourHitRatePct = hitRate(oneHour),
            oneHourAvgNetReturnPct = average(oneHour),
            oneDayCount = oneDay.size,
            oneDayHitRatePct = hitRate(oneDay),
            oneDayAvgNetReturnPct = average(oneDay),
            byModel = ordered.groupBy { it.model.ifBlank { "未知模型" } }
                .map { (model, modelSnapshots) -> summaryFor(model, modelSnapshots) }
                .sortedByDescending { it.snapshotCount }
        )
    }

    private fun buildNarrative(
        aiReturn: Double,
        manualReturn: Double,
        aiLead: Double,
        aiTotalPnl: Double,
        closed: Int,
        winRate: Double,
        aiTotal: Double,
        manualTotal: Double,
        stops: Int,
        takes: Int,
        signalSells: Int,
        autoTrades: Int,
        fees: Double,
        openPnl: Double
    ): String {
        if (autoTrades == 0) {
            return "AI 自动账户还没有成交记录。启用至少一只股票的自动策略后，这里会按实际成交生成复盘。"
        }
        val sb = StringBuilder()
        sb.append(
            "AI 自动账户共执行 $autoTrades 笔模拟交易，其中已平仓 $closed 笔，"
        )
        if (closed > 0) {
            sb.append("胜率 ${String.format(Locale.US, "%.1f", winRate)}%；")
        } else {
            sb.append("尚未形成完整平仓样本；")
        }
        sb.append(
            "已实现 ${money(aiTotalPnl - openPnl)}，浮动 ${money(openPnl)}，合计 ${money(aiTotalPnl)}，累计费用 ${String.format(Locale.US, "%,.2f", fees)}。"
        )
        sb.append(
            "同期人工账户收益率 ${String.format(Locale.US, "%+.2f%%", manualReturn)}，AI 账户 ${String.format(Locale.US, "%+.2f%%", aiReturn)}，"
        )
        sb.append(
            when {
                aiLead > 0.05 -> "AI 暂时领先 ${String.format(Locale.US, "%.2f", aiLead)} 个百分点（资产 ${String.format(Locale.US, "%,.0f", aiTotal)} vs ${String.format(Locale.US, "%,.0f", manualTotal)}）。"
                aiLead < -0.05 -> "人工暂时领先 ${String.format(Locale.US, "%.2f", -aiLead)} 个百分点（资产 ${String.format(Locale.US, "%,.0f", manualTotal)} vs ${String.format(Locale.US, "%,.0f", aiTotal)}）。"
                else -> "两者基本打平。"
            }
        )
        sb.append("止损触发 $stops 次，止盈触发 $takes 次，AI 信号转空卖出 $signalSells 次。")
        return sb.toString()
    }

    private fun buildLessons(
        autoTrades: Int,
        closed: Int,
        winRate: Double,
        stops: Int,
        takes: Int,
        aiLead: Double,
        fees: Double
    ): List<String> = buildList {
        if (autoTrades == 0) {
            add("先启用一只股票的自动策略；没有成交样本时，模型无法判断信号质量。")
            add("启用后先保持较小预算，至少经历一次完整的买入—卖出闭环。")
        } else if (closed == 0) {
            add("已有建仓但尚未平仓，当前无法评估已实现胜率；请确认止损/止盈线是否合理。")
        } else {
            if (winRate < 50.0) add("已平仓胜率低于 50%，建议提高最低信号强度或收紧入场条件，避免在弱势中频繁试多。")
            if (stops > takes) add("止损次数多于止盈，说明入场时机或止损宽度可能需要调整；可降低单次预算，等待更明确的趋势确认。")
            if (aiLead < -0.05) add("AI 账户目前跑输人工账户，建议逐笔检查买入理由，排除只靠单一技术因子触发的交易。")
            if (aiLead > 0.05 && closed >= 2) add("当前规则暂时领先人工账户，但样本仍小，建议保持仓位约束并继续记录更多闭环交易。")
            if (fees > 0.0) add("累计费用 ${String.format(Locale.US, "%,.2f", fees)} 已计入复盘；高频小单会明显侵蚀模拟收益。")
        }
        add("以上是规则模型的交易复盘，不是对未来收益的预测。")
    }

    private fun money(value: Double): String =
        "HK$ " + String.format(Locale.US, "%,.2f", if (kotlin.math.abs(value) < 0.005) 0.0 else value)

    /** Compact metrics + trades for the online review model. */
    fun remoteSystemPrompt(result: AiReviewResult): String = buildString {
        append("你是港股模拟盘的自动交易复盘助手。请基于下面的统计数据与逐笔成交，输出一个 JSON 对象：")
        append("""{"narrative":"不超过160字的中文复盘结论","lessons":["不超过30字的改进建议"]}""")
        append("。结论必须引用数据，不能编造成交或收益，不能给出实盘投资指令。\n\n")
        append("统计数据：AI自动账户总资产 ${money(result.aiAccountTotal)}，收益率 ${String.format(Locale.US, "%+.2f%%", result.aiReturnPct)}；")
        append("人工账户收益率 ${String.format(Locale.US, "%+.2f%%", result.manualReturnPct)}；")
        append("自动成交 ${result.autoTrades} 笔，已平仓 ${result.closedTrades} 笔，胜率 ${String.format(Locale.US, "%.1f", result.winRatePct)}%；")
        append("止损 ${result.stopLossCount} 次，止盈 ${result.takeProfitCount} 次，信号卖出 ${result.signalSellCount} 次；")
        append("已实现 ${money(result.realizedPnl)}，浮动 ${money(result.openPnl)}，合计 ${money(result.totalPnl)}，费用 ${money(result.totalFees)}。\n")
        append("逐笔成交：\n")
        result.trades.forEach { t ->
            val log = t.log
            append(
                "- ${formatShortDate(t.order.timestamp)} ${t.order.code} ${t.order.name} " +
                    "${if (t.order.side == Side.BUY) "买入" else "卖出"} ${t.order.quantity} 股 @${formatPrice(t.order.price)}" +
                    (t.outcomePnl?.let { "，已实现 ${String.format(Locale.US, "%+,.2f", it)}" } ?: "") +
                    (log?.let { "；${it.action} 模型 ${it.model.ifBlank { "未记录" }} 评分 ${String.format(Locale.US, "%+.2f", it.score)}" } ?: "") + "\n"
            )
        }
    }

    /** Parse the online narrative/lessons, falling back to the local result. */
    fun parseOnline(result: AiReviewResult, content: String, modelName: String): AiReviewResult {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) return result
        return runCatching {
            val json = JSONObject(content.substring(start, end + 1))
            val narrative = json.optString("narrative", result.narrative).ifBlank { result.narrative }
            val lessons = json.optJSONArray("lessons")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { it.isNotBlank() } }
            } ?: result.lessons
            result.copy(
                narrative = narrative,
                lessons = lessons,
                model = "在线复盘模型 · $modelName",
                generatedAt = System.currentTimeMillis()
            )
        }.getOrDefault(result)
    }
}
