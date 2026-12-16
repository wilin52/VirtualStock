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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.ai.ReviewEngine
import com.wilin.virtualstock.data.AccountKind
import com.wilin.virtualstock.data.AccountMetrics
import com.wilin.virtualstock.data.TradingEngine
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun CompareScreen(state: AppUiState, viewModel: AppViewModel) {
    val capital = state.data.initialCapital
    val manual = TradingEngine.metrics(state.data.manualBook, state.quotes, capital)
    val ai = TradingEngine.metrics(state.data.aiBook, state.quotes, capital)
    val manualLabel = state.data.manualBook
    val aiLabel = state.data.aiBook
    val review = ReviewEngine.review(
        aiBook = state.data.aiBook,
        manualBook = state.data.manualBook,
        initialCapital = capital,
        autoLogs = state.data.autoLogs,
        quotes = state.quotes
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
                Text("账户对比", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("人工手动交易 vs AI 自动交易", color = TextTertiary, fontSize = 9.5.sp)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) {
            item {
                Text(
                    "两个账户使用相同的初始资金（HK$ ${String.format(Locale.US, "%,.0f", capital)}），持仓、现金和订单完全隔离。人工账户只接受手动订单；AI 账户只执行自动策略。",
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    lineHeight = 15.sp
                )
                Spacer(Modifier.height(10.dp))
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    CompareAccountCard(
                        label = AccountKind.MANUAL.label,
                        metrics = manual,
                        color = AccentOrange,
                        positions = manualLabel.positions.size,
                        trades = manualLabel.orders.size,
                        pending = manualLabel.pendingOrders.size,
                        modifier = Modifier.weight(1f)
                    )
                    CompareAccountCard(
                        label = AccountKind.AI.label,
                        metrics = ai,
                        color = Color(0xFF7C9CFF),
                        positions = aiLabel.positions.size,
                        trades = aiLabel.orders.size,
                        pending = 0,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                ) {
                    val leader = when {
                        ai.totalPnl > manual.totalPnl + 0.01 -> "AI 自动账户领先"
                        manual.totalPnl > ai.totalPnl + 0.01 -> "人工账户领先"
                        else -> "暂时打平"
                    }
                    Text(leader, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        when {
                            ai.totalPnl > manual.totalPnl + 0.01 ->
                                "AI 领先 HK$ ${String.format(Locale.US, "%,.2f", ai.totalPnl - manual.totalPnl)}，" +
                                    "收益率差 ${String.format(Locale.US, "%.2f", ai.totalPnlPct - manual.totalPnlPct)} 个百分点。"
                            manual.totalPnl > ai.totalPnl + 0.01 ->
                                "人工领先 HK$ ${String.format(Locale.US, "%,.2f", manual.totalPnl - ai.totalPnl)}，" +
                                    "收益率差 ${String.format(Locale.US, "%.2f", manual.totalPnlPct - ai.totalPnlPct)} 个百分点。"
                            else -> "两个账户的累计盈亏几乎相同。"
                        },
                        color = TextSecondary,
                        fontSize = 10.5.sp,
                        lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(9.dp))
                    HLine()
                    Spacer(Modifier.height(9.dp))
                    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
                        Text("项目", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.weight(1.3f))
                        Text("人工账户", color = AccentOrange, fontSize = 8.5.sp, modifier = Modifier.weight(1f))
                        Text("AI 自动账户", color = Color(0xFF7C9CFF), fontSize = 8.5.sp, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(3.dp))
                    CompareLine("初始资金", String.format(Locale.US, "%,.0f", capital), String.format(Locale.US, "%,.0f", capital))
                    CompareLine("今日盈亏", signed(manual.todayPnl), signed(ai.todayPnl))
                    CompareLine("已实现盈亏", signed(manualLabel.realizedPnl), signed(aiLabel.realizedPnl))
                    CompareLine("累计费用", String.format(Locale.US, "%,.2f", manualLabel.totalFees), String.format(Locale.US, "%,.2f", aiLabel.totalFees))
                    CompareLine("持仓数量", "${manualLabel.positions.size} 只", "${aiLabel.positions.size} 只")
                    CompareLine("成交笔数", "${manualLabel.orders.size} 笔", "${aiLabel.orders.size} 笔")
                    CompareLine("AI 自动胜率", "—", if (review.closedTrades > 0) String.format(Locale.US, "%.1f%%", review.winRatePct) else "暂无平仓")
                }
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                ) {
                    Text("对比说明", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "人工账户的资金曲线来自你手动执行的市价/限价单；AI 账户的资金曲线来自自动策略。" +
                            "若 AI 账户尚未产生交易，两者差异为 0。AI 自动交易的逐笔原因和模型复盘可在 AI 投研中查看。",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(NightSurface2)
                            .clickable { viewModel.openReview() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("查看 AI 自动交易复盘", color = AccentOrange, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item {
                Text(
                    "账户对比仅用于检验策略与手工作业的差异，不构成投资建议。两个账户均为模拟资金。",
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
private fun CompareAccountCard(
    label: String,
    metrics: AccountMetrics,
    color: Color,
    positions: Int,
    trades: Int,
    pending: Int,
    modifier: Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(NightSurface)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Text("总资产", color = TextTertiary, fontSize = 8.5.sp)
        Text(
            String.format(Locale.US, "%,.2f", metrics.totalAssets),
            color = TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(3.dp))
        Text(
            String.format(Locale.US, "%+.2f%%", metrics.totalPnlPct),
            color = priceColor(metrics.totalPnl),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(9.dp))
        HLine(color = NightBorder)
        Spacer(Modifier.height(8.dp))
        MiniCompareRow("可用资金", String.format(Locale.US, "%,.0f", metrics.cash))
        MiniCompareRow("持仓市值", String.format(Locale.US, "%,.0f", metrics.marketValue))
        MiniCompareRow("持仓", "$positions 只")
        MiniCompareRow("成交", "$trades 笔")
        if (pending > 0) MiniCompareRow("委托", "$pending 笔")
    }
}

@Composable
private fun MiniCompareRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.weight(1f))
        Text(value, color = TextSecondary, fontSize = 8.5.sp)
    }
}

@Composable
private fun CompareLine(label: String, manual: String, ai: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextTertiary, fontSize = 9.5.sp, modifier = Modifier.weight(1.3f))
        Text(manual, color = TextSecondary, fontSize = 9.5.sp, modifier = Modifier.weight(1f))
        Text(ai, color = TextSecondary, fontSize = 9.5.sp, modifier = Modifier.weight(1f))
    }
}

private fun signed(value: Double): String = String.format(Locale.US, "%+,.2f", value)
