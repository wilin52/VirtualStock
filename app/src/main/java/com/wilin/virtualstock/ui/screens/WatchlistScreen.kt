package com.wilin.virtualstock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.AccountKind
import com.wilin.virtualstock.data.MainTab
import com.wilin.virtualstock.data.MarketClock
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.Stock
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradingEngine
import com.wilin.virtualstock.data.formatClock
import com.wilin.virtualstock.data.formatClock
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.ui.components.AccountSwitch
import com.wilin.virtualstock.ui.components.ChangeText
import com.wilin.virtualstock.ui.components.EmptyState
import com.wilin.virtualstock.ui.components.GradientCard
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.RiseFallPill
import com.wilin.virtualstock.ui.components.SectionHeader
import com.wilin.virtualstock.ui.components.Sparkline
import com.wilin.virtualstock.ui.components.StockLogo
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.RiseRed
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun WatchlistScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenStock: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            ScreenHeader(
                title = "港股模拟盘",
                subtitle = "模拟账户 · ${if (state.lastQuoteAt > 0) formatClock(state.lastQuoteAt) else MarketClock.clockText()}",
                badge = if (state.liveQuoteCount > 0) "LIVE" else "DEMO",
                badgeColor = if (state.liveQuoteCount > 0) FallGreen else AccentOrange,
                onRefresh = { viewModel.refreshNow() }
            )
        }
        item {
            AccountSwitch(
                selected = state.data.activeAccount,
                onSelect = viewModel::selectAccount,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 9.dp)
            )
        }
        item {
            AccountHero(
                state = state,
                onTrade = { viewModel.selectTab(MainTab.TRADE) },
                onAi = {
                    state.aiCode?.let { viewModel.openAiFor(it) }
                }
            )
        }
        item {
            ComparisonStrip(
                state = state,
                onCompare = { viewModel.openCompare() }
            )
        }
        item { IndexStrip(state) }
        item { AiBriefingCard(state, viewModel) }
        item {
            SectionHeader(
                title = "自选港股",
                action = "管理",
                onAction = { viewModel.selectTab(MainTab.MARKET) },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
            )
        }
        if (state.data.watchlist.isEmpty()) {
            item {
                EmptyState(
                    title = "还没有自选股",
                    subtitle = "去行情页搜索并添加你关注的港股",
                    glyph = "☆"
                )
            }
        } else {
            items(state.data.watchlist, key = { it }) { code ->
                val quote = state.quotes[code]
                val stock = StockCatalog.find(code) ?: quote?.let { StockCatalog.stockFromQuote(it) }
                if (stock != null) {
                    WatchRow(
                        stock = stock,
                        quote = quote,
                        onClick = { onOpenStock(code) },
                        onToggle = { viewModel.toggleWatchlist(code) }
                    )
                }
            }
        }
        item {
            AddWatchRow { viewModel.selectTab(MainTab.MARKET) }
        }
        item {
            SectionHeader(
                title = "热门港股",
                action = "全部行情",
                onAction = { viewModel.selectTab(MainTab.MARKET) },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
            )
        }
        item {
            HotStocksRow(
                quotes = state.quotes,
                onOpenStock = onOpenStock
            )
        }
        item {
            FooterNote(state)
        }
    }
}

@Composable
private fun AccountHero(state: AppUiState, onTrade: () -> Unit, onAi: () -> Unit) {
    val metrics = state.metrics
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF221B12), Color(0xFF171513), NightSurface)
                )
            )
            .border(1.dp, Color(0xFF3A2C1C), shape)
            .padding(17.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("总资产", color = TextSecondary, fontSize = 11.5.sp)
                Spacer(Modifier.width(7.dp))
                Pill(
                    if (state.liveQuoteCount > 0) "公开行情已连接" else "离线演示",
                    color = if (state.liveQuoteCount > 0) FallGreen else AccentOrange
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "HKD",
                    color = TextTertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                String.format(Locale.US, "%,.2f", metrics.totalAssets),
                color = TextPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "今日盈亏 ",
                    color = TextTertiary,
                    fontSize = 10.5.sp
                )
                Text(
                    String.format(Locale.US, "%+,.2f", metrics.todayPnl),
                    color = priceColor(metrics.todayPnl),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "累计 ",
                    color = TextTertiary,
                    fontSize = 10.5.sp
                )
                Text(
                    String.format(Locale.US, "%+,.2f", metrics.totalPnl),
                    color = priceColor(metrics.totalPnl),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(14.dp))
            HLine(Color(0xFF2D261D))
            Spacer(Modifier.height(12.dp))
            Row {
                MiniStat("可用资金", String.format(Locale.US, "%,.2f", metrics.cash), Modifier.weight(1f))
                MiniStat("持仓市值", String.format(Locale.US, "%,.2f", metrics.marketValue), Modifier.weight(1f))
                MiniStat(
                    "累计收益率",
                    String.format(Locale.US, "%+.2f%%", metrics.totalPnlPct),
                    Modifier.weight(1f),
                    valueColor = priceColor(metrics.totalPnlPct)
                )
            }
            Spacer(Modifier.height(15.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                HeroButton("模拟交易", AccentOrange, true, Modifier.weight(1f), onTrade)
                HeroButton("AI 研判", TextPrimary, false, Modifier.weight(1f), onAi)
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier, valueColor: Color = TextPrimary) {
    Column(modifier) {
        Text(label, color = TextTertiary, fontSize = 9.5.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            color = valueColor,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HeroButton(
    label: String,
    color: Color,
    filled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (filled) AccentOrange else NightSurface2)
            .border(
                1.dp,
                if (filled) AccentOrange else NightBorder,
                RoundedCornerShape(10.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (filled) Color(0xFF1A1207) else TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ComparisonStrip(state: AppUiState, onCompare: () -> Unit) {
    val manual = TradingEngine.metrics(
        state.data.manualBook, state.quotes, state.data.initialCapital
    )
    val ai = TradingEngine.metrics(
        state.data.aiBook, state.quotes, state.data.initialCapital
    )
    val leader = when {
        ai.totalPnl > manual.totalPnl + 0.01 -> AccountKind.AI
        manual.totalPnl > ai.totalPnl + 0.01 -> AccountKind.MANUAL
        else -> null
    }
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
        onClick = onCompare
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("人工 vs AI 自动", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(7.dp))
            Pill("同初始资金", TextTertiary)
            Spacer(Modifier.weight(1f))
            Text(
                when (leader) {
                    AccountKind.MANUAL -> "人工领先 →"
                    AccountKind.AI -> "AI 领先 →"
                    else -> "查看对比 →"
                },
                color = AccentOrange,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompareMini(
                label = "人工账户",
                metrics = manual,
                color = AccentOrange,
                modifier = Modifier.weight(1f)
            )
            CompareMini(
                label = "AI自动账户",
                metrics = ai,
                color = Color(0xFF7C9CFF),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CompareMini(
    label: String,
    metrics: com.wilin.virtualstock.data.AccountMetrics,
    color: Color,
    modifier: Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(NightSurface2)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, color = TextTertiary, fontSize = 9.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            String.format(Locale.US, "%+,.2f", metrics.totalPnl),
            color = priceColor(metrics.totalPnl),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            String.format(Locale.US, "%+.2f%% · 总资产 %,.0f", metrics.totalPnlPct, metrics.totalAssets),
            color = TextTertiary,
            fontSize = 8.5.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun IndexStrip(state: AppUiState) {
    val macro = state.macro
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        padding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("恒生指数", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Text("HK · HSI", color = TextTertiary, fontSize = 9.5.sp)
            }
            if (macro?.hsi != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        String.format(Locale.US, "%,.2f", macro.hsi),
                        color = priceColor(macro.hsiChangePct ?: 0.0),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    ChangeText(macro.hsiChangePct ?: 0.0, fontSize = 10)
                }
            } else {
                Text("等待宏观数据", color = TextTertiary, fontSize = 10.5.sp)
            }
            Spacer(Modifier.width(16.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("美债10Y", color = TextTertiary, fontSize = 9.5.sp)
                Text(
                    macro?.us10y?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun AiBriefingCard(state: AppUiState, viewModel: AppViewModel) {
    val analysis = state.analysis
    val code = state.analysisCode ?: state.aiCode ?: state.data.watchlist.firstOrNull()
    GradientCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentOrange.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = AccentOrange,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("AI 早盘研判", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "美债 · 美元 · 中国政策 · SFC淡仓 · 分时买卖",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
            }
            if (analysis != null) {
                val color = when (analysis.signal) {
                    Signal.BUY -> RiseRed
                    Signal.SELL -> FallGreen
                    Signal.HOLD -> AccentOrange
                }
                Pill(
                    text = when (analysis.signal) {
                        Signal.BUY -> "偏多 · 强度 ${analysis.confidence}"
                        Signal.SELL -> "偏空 · 强度 ${analysis.confidence}"
                        Signal.HOLD -> "观望 · 强度 ${analysis.confidence}"
                    },
                    color = color
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = analysis?.summary ?: "生成一份基于隔夜宏观、政策、淡仓与分时买卖的可解释研判。",
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 17.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (analysis != null) state.quotes[state.analysisCode]?.name ?: "查看完整分析"
                else "数据来源：FRED/财政部 · SFC · Google News · 腾讯行情",
                color = TextTertiary,
                fontSize = 9.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (analysis != null) "查看完整研判 →" else "生成研判 →",
                color = AccentOrange,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    if (code != null) viewModel.openAiFor(code)
                }
            )
        }
    }
}

@Composable
private fun WatchRow(
    stock: Stock,
    quote: StockQuote?,
    onClick: () -> Unit,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StockLogo(stock, 38.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stock.name,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Text(stock.code, color = TextTertiary, fontSize = 9.5.sp)
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    quote?.let { "成交额 ${String.format("%.2f", it.turnover / 10_000)}万" } ?: "等待行情",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
                if (quote?.isLive == false) {
                    Spacer(Modifier.width(6.dp))
                    Text("演示", color = AccentOrange, fontSize = 8.5.sp)
                }
            }
        }
        if (quote != null) {
            Sparkline(
                values = listOf(
                    quote.prevClose,
                    quote.open,
                    (quote.open + quote.price) / 2.0,
                    quote.price
                ),
                change = quote.changePct,
                modifier = Modifier.width(52.dp).height(26.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatPrice(quote.price),
                    color = priceColor(quote.change),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(2.dp))
                RiseFallPill(quote.changePct)
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.Default.Star,
            contentDescription = "移除自选",
            tint = AccentOrange,
            modifier = Modifier
                .size(22.dp)
                .clickable { onToggle() }
        )
    }
}

@Composable
private fun AddWatchRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(NightSurface)
                .border(1.dp, NightBorder, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(11.dp))
        Text("添加自选股", color = TextSecondary, fontSize = 12.5.sp)
    }
}

@Composable
private fun HotStocksRow(quotes: Map<String, StockQuote>, onOpenStock: (String) -> Unit) {
    val stockList = StockCatalog.stocks.filter { it.sector == "科技" }.take(8)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(stockList, key = { it.code }) { stock ->
            val quote = quotes[stock.code]
            Column(
                modifier = Modifier
                    .width(124.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(NightSurface)
                    .border(1.dp, NightBorder, RoundedCornerShape(14.dp))
                    .clickable { onOpenStock(stock.code) }
                    .padding(11.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StockLogo(stock, 24.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stock.name,
                        color = TextPrimary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    quote?.let { formatPrice(it.price) } ?: "--",
                    color = quote?.let { priceColor(it.change) } ?: TextSecondary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    quote?.let { String.format("%+.2f%%", it.changePct) } ?: "等待行情",
                    color = quote?.let { priceColor(it.changePct) } ?: TextTertiary,
                    fontSize = 9.5.sp
                )
            }
        }
    }
}

@Composable
private fun FooterNote(state: AppUiState) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 22.dp)
    ) {
        HLine()
        Spacer(Modifier.height(12.dp))
        Text(
            "行情来自公开接口，可能延迟。模拟成交不接入交易所，不构成投资建议。",
            color = TextTertiary,
            fontSize = 9.5.sp,
            lineHeight = 15.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "最后更新：${if (state.lastQuoteAt == 0L) "尚未连接" else formatClock(state.lastQuoteAt)}" +
                " · 自选 ${state.data.watchlist.size} 只",
            color = TextTertiary,
            fontSize = 9.sp
        )
    }
}
