package com.wilin.virtualstock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.ai.AiReviewResult
import com.wilin.virtualstock.ai.DecisionTrackingSummary
import com.wilin.virtualstock.ai.DecisionModelTracking
import com.wilin.virtualstock.ai.ReviewedTrade
import com.wilin.virtualstock.ai.ReviewEngine
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatShortDate
import com.wilin.virtualstock.ui.components.EmptyState
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.FallGreenSoft
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.RiseRed
import com.wilin.virtualstock.ui.theme.RiseRedSoft
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun AiReviewScreen(state: AppUiState, viewModel: AppViewModel) {
    val review = state.review ?: ReviewEngine.review(
        aiBook = state.data.aiBook,
        manualBook = state.data.manualBook,
        initialCapital = state.data.initialCapital,
        autoLogs = state.data.autoLogs,
        quotes = state.quotes,
        decisionSnapshots = state.data.decisionSnapshots
    )
    Column(Modifier.fillMaxSize().background(NightBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable { viewModel.back() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
            Column {
                Text("AI 交易复盘", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("AI 自动账户 · 逐笔归因与模型复盘", color = TextTertiary, fontSize = 9.5.sp)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) {
            item {
                VCard(modifier = Modifier.fillMaxWidth()) {
                    Text("复盘范围", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "仅统计 AI 自动账户内的自动成交。每一笔自动订单都会保存下单时的模型信号、信号强度和原因，成交后按已实现盈亏、当前浮盈和后续价格表现进行归因。",
                        color = TextSecondary,
                        fontSize = 9.5.sp,
                        lineHeight = 15.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            if (state.reviewLoading) {
                item {
                    Text(
                        "正在生成在线复盘…",
                        color = TextTertiary,
                        fontSize = 9.5.sp,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
            state.reviewError?.let { error ->
                item {
                    Text(
                        "在线复盘失败：$error，以下为本地复盘。",
                        color = FallGreen,
                        fontSize = 9.5.sp,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
            item { ReviewSummary(review) }
            item { DecisionTrackingCard(review.decisionTracking) }
            item { ReviewNarrative(review) }
            item { QaInviteCard(onOpen = { viewModel.openQa() }) }
            item {
                Row(
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("逐笔自动交易记录", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text("${review.trades.size} 笔", color = TextTertiary, fontSize = 9.5.sp)
                }
            }
            if (review.trades.isEmpty()) {
                item {
                    EmptyState(
                        "暂无 AI 自动成交",
                        "在 AI 投研中启用自动策略，成交后这里会记录原因、信号与结果",
                        glyph = "↺"
                    )
                }
            } else {
                items(review.trades, key = { it.order.id }) { trade ->
                    ReviewTradeRow(
                        trade = trade,
                        quote = state.quotes[trade.order.code],
                        onAsk = { viewModel.openQa(code = trade.order.code, tradeId = trade.order.id) }
                    )
                }
            }
            item {
                Text(
                    "复盘由本地规则模型生成，结论受样本量、数据延迟和模拟成交假设影响，不构成投资建议。",
                    color = TextTertiary,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun DecisionTrackingCard(summary: DecisionTrackingSummary) {
    VCard(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Text("信号前瞻跟踪", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "记录 ${summary.snapshotCount} 个实时决策快照 · 平均可用因子 ${String.format(Locale.US, "%.1f", summary.avgAvailableFactorCount)}/8",
            color = TextTertiary,
            fontSize = 9.sp
        )
        Spacer(Modifier.height(10.dp))
        HLine(color = NightBorder)
        Spacer(Modifier.height(9.dp))
        if (summary.byModel.isEmpty()) {
            Text("等待积累可比较的实时信号。", color = TextTertiary, fontSize = 9.sp)
        } else {
            summary.byModel.forEach { model ->
                ModelTrackingRow(model)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "按策略预算、整手和应用当前费率估算双边费用；未计滑点。卖出信号按反向收益统计，不代表可做空。仅为前瞻观察，不是历史回测或实际收益。",
            color = TextTertiary,
            fontSize = 8.5.sp,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun ModelTrackingRow(model: DecisionModelTracking) {
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(model.model, color = TextSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            Text("${model.snapshotCount} 快照 · 因子 ${String.format(Locale.US, "%.1f", model.avgAvailableFactorCount)}/8", color = TextTertiary, fontSize = 8.5.sp)
        }
        Spacer(Modifier.height(7.dp))
        Row {
            TrackingHorizon(
                label = "约 1 小时",
                count = model.oneHourCount,
                hitRate = model.oneHourHitRatePct,
                avgReturn = model.oneHourAvgNetReturnPct,
                modifier = Modifier.weight(1f)
            )
            TrackingHorizon(
                label = "约 1 天",
                count = model.oneDayCount,
                hitRate = model.oneDayHitRatePct,
                avgReturn = model.oneDayAvgNetReturnPct,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TrackingHorizon(
    label: String,
    count: Int,
    hitRate: Double,
    avgReturn: Double,
    modifier: Modifier
) {
    Column(modifier) {
        Text(label, color = TextSecondary, fontSize = 9.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            if (count == 0) "--" else String.format(Locale.US, "%.1f%%", hitRate),
            color = if (count == 0) TextTertiary else TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            if (count == 0) "暂无匹配样本" else String.format(Locale.US, "方向收益 %+.2f%% · %d 样本", avgReturn, count),
            color = TextTertiary,
            fontSize = 8.5.sp
        )
    }
}

@Composable
private fun ReviewSummary(review: AiReviewResult) {
    VCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AI 账户合计盈亏", color = TextTertiary, fontSize = 9.5.sp)
                Text(
                    String.format(Locale.US, "%+,.2f", review.totalPnl),
                    color = priceColor(review.totalPnl),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    String.format(Locale.US, "收益率 %+.2f%% · 总资产 %,.2f", review.aiReturnPct, review.aiAccountTotal),
                    color = TextSecondary,
                    fontSize = 9.5.sp
                )
            }
            val label = when {
                review.aiReturnPct > review.manualReturnPct + 0.005 -> "领先人工"
                review.aiReturnPct < review.manualReturnPct - 0.005 -> "落后人工"
                else -> "与人工持平"
            }
            Pill(
                label,
                color = when {
                    review.aiReturnPct > review.manualReturnPct + 0.005 -> RiseRed
                    review.aiReturnPct < review.manualReturnPct - 0.005 -> FallGreen
                    else -> AccentOrange
                }
            )
        }
        Spacer(Modifier.height(12.dp))
        HLine()
        Spacer(Modifier.height(11.dp))
        Row {
            ReviewStat("自动成交", "${review.autoTrades} 笔", Modifier.weight(1f))
            ReviewStat("已平仓", "${review.closedTrades} 笔", Modifier.weight(1f))
            ReviewStat("胜率", if (review.closedTrades > 0) String.format(Locale.US, "%.1f%%", review.winRatePct) else "--", Modifier.weight(1f))
            ReviewStat("累计费用", String.format(Locale.US, "%.2f", review.totalFees), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row {
            ReviewStat("已实现", String.format(Locale.US, "%+,.2f", review.realizedPnl), Modifier.weight(1f), priceColor(review.realizedPnl))
            ReviewStat("当前浮动", String.format(Locale.US, "%+,.2f", review.openPnl), Modifier.weight(1f), priceColor(review.openPnl))
            ReviewStat("止损 / 止盈", "${review.stopLossCount} / ${review.takeProfitCount}", Modifier.weight(1f))
            ReviewStat("人工收益率", String.format(Locale.US, "%+.2f%%", review.manualReturnPct), Modifier.weight(1f), priceColor(review.manualReturnPct))
        }
    }
}

@Composable
private fun ReviewStat(label: String, value: String, modifier: Modifier, color: Color = TextPrimary) {
    Column(modifier) {
        Text(label, color = TextTertiary, fontSize = 8.5.sp)
        Spacer(Modifier.height(3.dp))
        Text(value, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun ReviewNarrative(review: AiReviewResult) {
    VCard(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("模型复盘结论", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(7.dp))
            Pill("本地模型", AccentOrange)
            Spacer(Modifier.weight(1f))
            Text(formatShortDate(review.generatedAt), color = TextTertiary, fontSize = 8.5.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            review.narrative,
            color = TextSecondary,
            fontSize = 10.5.sp,
            lineHeight = 17.sp
        )
        if (review.lessons.isNotEmpty()) {
            Spacer(Modifier.height(11.dp))
            HLine(color = NightBorder)
            Spacer(Modifier.height(9.dp))
            Text("模型给出的改进建议", color = AccentOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(5.dp))
            review.lessons.forEach { lesson ->
                Row(verticalAlignment = Alignment.Top) {
                    Text("•", color = AccentOrange, fontSize = 10.sp)
                    Spacer(Modifier.width(5.dp))
                    Text(lesson, color = TextSecondary, fontSize = 9.5.sp, lineHeight = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "复盘模型：${review.model} · 生成于 ${formatShortDate(review.generatedAt)}",
            color = TextTertiary,
            fontSize = 8.5.sp
        )
    }
}

@Composable
private fun QaInviteCard(onOpen: () -> Unit) {
    VCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        onClick = onOpen
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("复盘还有疑问？", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("问交易问答：为什么买入、为什么卖出、仓位和费用", color = TextTertiary, fontSize = 9.5.sp)
            }
            Text("进入问答 →", color = AccentOrange, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ReviewTradeRow(trade: ReviewedTrade, quote: StockQuote?, onAsk: () -> Unit) {
    val order = trade.order
    val buy = order.side == Side.BUY
    val sideColor = if (buy) RiseRed else FallGreen
    val source = sourceLabel(order.source)
    val log = trade.log
    val reason = log?.reason?.takeIf { it.isNotBlank() }
        ?: log?.message?.takeIf { it.isNotBlank() }
        ?: order.note.ifBlank { "未记录下单原因" }
    val currentPrice = quote?.price
    VCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (buy) RiseRedSoft else FallGreenSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(if (buy) "买" else "卖", color = sideColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(order.name, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(5.dp))
                    Text(order.code, color = TextTertiary, fontSize = 8.5.sp)
                    Spacer(Modifier.width(5.dp))
                    Pill(source, if (buy) AccentOrange else Color(0xFF7C9CFF))
                }
                Text(
                    "${formatShortDate(order.timestamp)} · ${String.format(Locale.US, "%,d", order.quantity)} 股 @${formatPrice(order.price)}",
                    color = TextTertiary,
                    fontSize = 8.5.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (!buy) {
                    Text(
                        String.format(Locale.US, "%+,.2f", order.realizedPnl),
                        color = priceColor(order.realizedPnl),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    trade.outcomePct?.let {
                        Text(
                            String.format(Locale.US, "%+.2f%%", it),
                            color = priceColor(order.realizedPnl),
                            fontSize = 8.5.sp
                        )
                    }
                } else {
                    Text(
                        if (currentPrice != null) "现价 ${formatPrice(currentPrice)}" else "持仓中",
                        color = if (currentPrice != null) priceColor(currentPrice - order.price) else TextTertiary,
                        fontSize = 9.sp
                    )
                    if (currentPrice != null) {
                        Text(
                            String.format(Locale.US, "较买入 %+.2f%%", (currentPrice / order.price - 1) * 100),
                            color = priceColor(currentPrice - order.price),
                            fontSize = 8.5.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.Top) {
            Text("原因", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(30.dp))
            Text(reason, color = TextSecondary, fontSize = 9.5.sp, lineHeight = 14.sp, modifier = Modifier.weight(1f))
        }
        if (!log?.model.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text("模型", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(30.dp))
                Text(log?.model.orEmpty(), color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.weight(1f))
            }
        }
        if (log?.signal != null && log.confidence > 0) {
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("当时信号", color = TextTertiary, fontSize = 8.5.sp)
                Spacer(Modifier.width(5.dp))
                Pill(
                    "${signalWord(log.signal)} ${log.confidence}% · 评分 ${String.format(Locale.US, "%+.2f", log.score * 100)}",
                    color = if (log.signal == com.wilin.virtualstock.data.Signal.BUY) RiseRed else if (log.signal == com.wilin.virtualstock.data.Signal.SELL) FallGreen else AccentOrange
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "问这笔交易为什么发生 →",
            color = AccentOrange,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .clickable { onAsk() }
                .padding(vertical = 2.dp)
        )
    }
}

private fun signalWord(signal: com.wilin.virtualstock.data.Signal): String = when (signal) {
    com.wilin.virtualstock.data.Signal.BUY -> "偏多"
    com.wilin.virtualstock.data.Signal.SELL -> "偏空"
    com.wilin.virtualstock.data.Signal.HOLD -> "观望"
}

private fun sourceLabel(source: OrderSource): String = when (source) {
    OrderSource.MANUAL -> "手动"
    OrderSource.AI -> "AI"
    OrderSource.AUTO -> "AI自动"
    OrderSource.STOP_LOSS -> "止损"
    OrderSource.TAKE_PROFIT -> "止盈"
    OrderSource.LIMIT -> "限价"
}
