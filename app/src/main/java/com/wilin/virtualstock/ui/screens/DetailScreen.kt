package com.wilin.virtualstock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.ChartPeriod
import com.wilin.virtualstock.data.DetailTab
import com.wilin.virtualstock.data.MainTab
import com.wilin.virtualstock.data.MarketClock
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.OrderBook
import com.wilin.virtualstock.data.OrderBookLevel
import com.wilin.virtualstock.data.PricePoint
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.Stock
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradeAccount
import com.wilin.virtualstock.data.TradePointSummary
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.tradePointSummariesByAccount
import com.wilin.virtualstock.data.formatTime
import com.wilin.virtualstock.data.formatBigMoney
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatShortDate
import com.wilin.virtualstock.data.formatVolume
import com.wilin.virtualstock.data.alignQuoteWithMinute
import com.wilin.virtualstock.data.mergeQuoteIntoMinute
import com.wilin.virtualstock.ui.components.CandleChart
import com.wilin.virtualstock.ui.components.ChangeText
import com.wilin.virtualstock.ui.components.CloseLineChart
import com.wilin.virtualstock.ui.components.EmptyState
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.IntradayChart
import com.wilin.virtualstock.ui.components.LoadingBlock
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.QuoteCell
import com.wilin.virtualstock.ui.components.RiseFallPill
import com.wilin.virtualstock.ui.components.Sparkline
import com.wilin.virtualstock.ui.components.hkDateKey
import com.wilin.virtualstock.ui.components.quoteSessionDate
import com.wilin.virtualstock.ui.components.StockLogo
import com.wilin.virtualstock.ui.components.Tag
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.FallGreenSoft
import com.wilin.virtualstock.ui.theme.InfoBlue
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
fun DetailScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    code: String
) {
    val detail = state.detail?.takeIf { it.quote.code == code }
    val rawQuote = state.quotes[code] ?: detail?.quote
    val quote = if (rawQuote != null && detail != null) {
        alignQuoteWithMinute(rawQuote, detail.minute)
    } else {
        rawQuote
    }
    val stock = StockCatalog.find(code)
        ?: quote?.let { StockCatalog.stockFromQuote(it) }
        ?: Stock(code, code, "港股", 100, 0.0)
    val watched = code in state.data.watchlist
    val manualOrders = state.data.manualBook.orders.filter { it.code == code }
    val aiOrders = state.data.aiBook.orders.filter { it.code == code }
    val listState = rememberLazyListState()
    LaunchedEffect(state.detailTab, code) {
        listState.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize().background(NightBg)) {
        DetailTopBar(
            stock = stock,
            quote = quote,
            watched = watched,
            onBack = { viewModel.back() },
            onToggleWatch = { viewModel.toggleWatchlist(code) },
            onSearch = { viewModel.selectTab(MainTab.MARKET) },
            onAi = { viewModel.openAiFor(code) }
        )
        DetailTabs(
            selected = state.detailTab,
            onSelect = viewModel::setDetailTab
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            when (state.detailTab) {
                DetailTab.CHART -> {
                    if (detail == null && state.detailLoading) {
                        item { LoadingBlock("正在加载分时、K线与盘口…") }
                    } else if (detail == null && state.detailError != null) {
                        item {
                            EmptyState("行情加载失败", state.detailError, glyph = "!")
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(NightSurface2)
                                    .clickable { viewModel.openStock(code) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("重试", color = AccentOrange, fontSize = 12.sp)
                            }
                        }
                    } else {
                        item { QuoteGrid(quote, detail?.orderBook) }
                        item {
                            ChartPanel(
                                state = state,
                                viewModel = viewModel,
                                quote = quote,
                                code = code
                            )
                        }
                        item {
                            AiTeaser(
                                state = state,
                                code = code,
                                onGenerate = { viewModel.generateAnalysis(code) },
                                onOpen = { viewModel.setDetailTab(DetailTab.ANALYSIS) }
                            )
                        }
                        item {
                            OrderBookPanel(detail?.orderBook)
                        }
                        item {
                            BrokerPanel(detail?.orderBook)
                        }
                        item {
                            StockTradeHistoryCard(manualOrders, aiOrders)
                        }
                        item {
                            RecentTradesCard(detail?.minute.orEmpty())
                        }
                        if (state.news.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("相关资讯", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        "更多",
                                        color = AccentOrange,
                                        fontSize = 10.5.sp,
                                        modifier = Modifier.clickable { viewModel.setDetailTab(DetailTab.NEWS) }
                                    )
                                }
                            }
                            items(state.news.take(2), key = { "d-news-${it.title}" }) { news ->
                                DetailNewsRow(news)
                            }
                        }
                        item { DataNote() }
                    }
                }
                DetailTab.WARRANT -> item {
                    EmptyState("轮证行情暂未接入", "模拟盘聚焦正股交易，不提供窝轮/牛熊证报价", glyph = "◇")
                }
                DetailTab.NEWS -> {
                    if (state.newsLoading) {
                        item { LoadingBlock("正在检索近3日资讯…") }
                    } else if (state.news.isEmpty()) {
                        item { EmptyState("暂无相关资讯", "Google News 不可用或近3日无报道", glyph = "◌") }
                    } else {
                        items(state.news, key = { "news-tab-${it.title}" }) { news ->
                            DetailNewsRow(news)
                        }
                    }
                }
                DetailTab.ANALYSIS -> {
                    if (state.aiLoading) {
                        item { LoadingBlock(state.aiStep.ifBlank { "AI 正在检索隔夜信息…" }) }
                    } else if (state.analysisCode == code && state.analysis != null) {
                        item { DetailSignalCard(state, code) }
                        items(state.analysis.factors, key = { "df-${it.key}" }) { factor ->
                            DetailFactorRow(factor.label, factor.value, factor.score, factor.detail)
                        }
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AccentOrange)
                                    .clickable { viewModel.openAiFor(code) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("打开完整 AI 投研", color = Color(0xFF1B1207), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        item { AnalysisIntro(state.aiError, onGenerate = { viewModel.generateAnalysis(code) }) }
                    }
                }
                DetailTab.COMPANY -> item { CompanyPanel(stock, quote) }
            }
        }
        BottomActionBar(
            enabled = quote != null,
            onBuy = { viewModel.openTicket(code, Side.BUY) },
            onSell = { viewModel.openTicket(code, Side.SELL) },
            onAi = {
                viewModel.setDetailTab(DetailTab.ANALYSIS)
                if (state.analysisCode != code) viewModel.generateAnalysis(code)
            },
            onAuto = { viewModel.openAutoTrade(code) }
        )
    }
}

@Composable
private fun DetailTopBar(
    stock: Stock,
    quote: StockQuote?,
    watched: Boolean,
    onBack: () -> Unit,
    onToggleWatch: () -> Unit,
    onSearch: () -> Unit,
    onAi: () -> Unit
) {
    Column(Modifier.statusBarsPadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "返回", tint = TextPrimary, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stock.code, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(7.dp))
                    Text(
                        stock.name,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "${MarketClock.statusLabel()} ${quote?.timestamp?.takeLast(8) ?: "等待行情"}",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
            }
            TopIcon(Icons.Outlined.AutoAwesome, onAi)
            Spacer(Modifier.width(4.dp))
            TopIcon(Icons.Outlined.Search, onSearch)
            Spacer(Modifier.width(4.dp))
            TopIcon(
                if (watched) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                onToggleWatch,
                tint = if (watched) RiseRed else TextSecondary
            )
        }
        if (quote != null) {
            Row(
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    formatPrice(quote.price),
                    color = priceColor(quote.change),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.padding(bottom = 5.dp)) {
                    Text(
                        if (quote.change >= 0) "▲ ${String.format(Locale.US, "%.3f", quote.change)}" else "▼ ${String.format(Locale.US, "%.3f", quote.change)}",
                        color = priceColor(quote.change),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        String.format(Locale.US, "%+.2f%%", quote.changePct),
                        color = priceColor(quote.change),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 5.dp)) {
                    Text(
                        "HKD · ${if (quote.isLive) "公开行情" else "离线演示"}",
                        color = TextTertiary,
                        fontSize = 9.5.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "成交额 ${formatBigMoney(quote.turnover)}",
                        color = TextSecondary,
                        fontSize = 9.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TopIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    tint: Color = TextSecondary
) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DetailTabs(selected: DetailTab, onSelect: (DetailTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp)
            .padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        DetailTab.entries.forEach { tab ->
            Column(
                modifier = Modifier
                    .clickable { onSelect(tab) }
                    .padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        tab.label,
                        color = if (selected == tab) TextPrimary else TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected == tab) FontWeight.SemiBold else FontWeight.Normal
                    )
                    if (tab == DetailTab.NEWS) {
                        Box(
                            Modifier
                                .padding(start = 2.dp, top = 1.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(RiseRed)
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier
                        .width(18.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (selected == tab) AccentOrange else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun QuoteGrid(quote: StockQuote?, orderBook: OrderBook?) {
    if (quote == null) return
    val bidRatio = orderBook?.let {
        if (it.totalVolume == 0) 0.0 else (it.bidVolume - it.askVolume).toDouble() / it.totalVolume * 100
    } ?: 0.0
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
    ) {
        QuoteRow(
            Triple("最高", formatMaybePrice(quote.high), RiseRed),
            Triple("最低", formatMaybePrice(quote.low), FallGreen),
            Triple("成交额", formatBigMoney(quote.turnover), TextPrimary)
        )
        QuoteRow(
            Triple("今开", formatMaybePrice(quote.open), if (quote.open > 0) priceColor(quote.open - quote.prevClose) else TextPrimary),
            Triple("昨收", formatPrice(quote.prevClose), TextPrimary),
            Triple("成交量", formatVolume(quote.volume) + "股", TextPrimary)
        )
        QuoteRow(
            Triple("市盈率TTM", quote.peTtm?.let { String.format(Locale.US, "%.2f", it) } ?: "--", TextPrimary),
            Triple("市值", quote.marketCap?.let { formatBigMoney(it) } ?: "--", TextPrimary),
            Triple("换手率", quote.turnoverRate?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--", TextPrimary)
        )
        QuoteRow(
            Triple("市盈率静", quote.peStatic?.let { String.format(Locale.US, "%.2f", it) } ?: "--", TextPrimary),
            Triple("总股本", quote.totalShares?.let { formatBigMoney(it) } ?: "--", TextPrimary),
            Triple("市净率", quote.pb?.let { String.format(Locale.US, "%.2f", it) } ?: "--", TextPrimary)
        )
        QuoteRow(
            Triple("52周最高", quote.high52?.let { formatPrice(it) } ?: "--", RiseRed),
            Triple("52周最低", quote.low52?.let { formatPrice(it) } ?: "--", FallGreen),
            Triple("振幅", quote.amplitude?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--", TextPrimary)
        )
        QuoteRow(
            Triple("平均价", quote.averagePrice?.let { formatPrice(it) } ?: "--", TextPrimary),
            Triple("量比", quote.volumeRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "--", TextPrimary),
            Triple("每手", "${quote.lotSize}股", TextPrimary)
        )
        QuoteRow(
            Triple("委比", String.format(Locale.US, "%+.2f%%", bidRatio), priceColor(bidRatio)),
            Triple("流通股", quote.floatShares?.let { formatBigMoney(it) } ?: "--", TextPrimary),
            Triple("货币", quote.currency, TextPrimary),
            last = true
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "数据来自腾讯公开行情快照，可能延迟；市值与股本单位按原始接口换算。",
            color = TextTertiary,
            fontSize = 8.5.sp
        )
    }
}

@Composable
private fun QuoteRow(
    a: Triple<String, String, Color>,
    b: Triple<String, String, Color>,
    c: Triple<String, String, Color>,
    last: Boolean = false
) {
    Row(Modifier.fillMaxWidth().padding(bottom = if (last) 0.dp else 8.dp)) {
        QuoteCell(a.first, a.second, Modifier.weight(1f), a.third)
        QuoteCell(b.first, b.second, Modifier.weight(1f), b.third)
        QuoteCell(c.first, c.second, Modifier.weight(1f), c.third)
    }
}

@Composable
private fun ChartPanel(state: AppUiState, viewModel: AppViewModel, quote: StockQuote?, code: String) {
    val detail = state.detail
    val chartOrders = (state.data.manualBook.orders + state.data.aiBook.orders)
        .filter { it.code == code }
        .sortedBy { it.timestamp }
    val quoteDate = quoteSessionDate(quote?.timestamp ?: detail?.quote?.timestamp ?: "")
    val intradayOrders = chartOrders.filter { hkDateKey(it.timestamp) == quoteDate }
    var selectedTrades by remember { mutableStateOf<List<TradeRecord>>(emptyList()) }
    var showTradeDetails by remember { mutableStateOf(false) }
    val onSelectedTrades: (List<TradeRecord>) -> Unit = { trades ->
        selectedTrades = trades
        if (trades.isEmpty()) showTradeDetails = false
    }
    LaunchedEffect(state.chartPeriod) {
        selectedTrades = emptyList()
        showTradeDetails = false
    }
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        padding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            ChartPeriod.entries.forEach { period ->
                Column(
                    modifier = Modifier.clickable { viewModel.setChartPeriod(period) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        period.label,
                        color = if (state.chartPeriod == period) AccentOrange else TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (state.chartPeriod == period) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (state.chartPeriod == period) AccentOrange else Color.Transparent)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        when (state.chartPeriod) {
            ChartPeriod.INTRADAY -> {
                if (detail != null) {
                    val livePoints = if (quote != null) {
                        mergeQuoteIntoMinute(quote, detail.minute)
                    } else {
                        detail.minute
                    }
                    IntradayChart(
                        points = livePoints,
                        prevClose = quote?.prevClose ?: detail.quote.prevClose,
                        orders = intradayOrders,
                        onSelectedTrades = onSelectedTrades
                    )
                } else {
                    LoadingBlock()
                }
            }
            ChartPeriod.FIVE_DAY -> {
                CloseLineChart(
                    candles = detail?.candles?.takeLast(5) ?: emptyList(),
                    orders = chartOrders,
                    onSelectedTrades = onSelectedTrades
                )
            }
            ChartPeriod.DAY_K -> CandleChart(viewModel.chartCandles(ChartPeriod.DAY_K), orders = chartOrders, onSelectedTrades = onSelectedTrades)
            ChartPeriod.WEEK_K -> CandleChart(viewModel.chartCandles(ChartPeriod.WEEK_K), orders = chartOrders, onSelectedTrades = onSelectedTrades)
            ChartPeriod.MONTH_K -> CandleChart(viewModel.chartCandles(ChartPeriod.MONTH_K), orders = chartOrders, onSelectedTrades = onSelectedTrades)
        }
        Text(
            "滑动查看价量 · B买/S卖/T同时买卖 · 圆=人工 方=AI自动 · 数字为数量 · 点击摘要看全部",
            color = TextTertiary,
            fontSize = 8.5.sp,
            modifier = Modifier.padding(start = 6.dp, top = 2.dp)
        )
        if (selectedTrades.isNotEmpty()) {
            val summaries = tradePointSummariesByAccount(selectedTrades)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(NightSurface2)
                    .clickable { showTradeDetails = true }
                    .padding(horizontal = 9.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    summaries.forEach { summary ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                summary.account.label,
                                color = if (summary.account == TradeAccount.MANUAL) AccentOrange else InfoBlue,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(38.dp)
                            )
                            Text(
                                summary.summaryLabel,
                                color = TextPrimary,
                                fontSize = 9.5.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        "点击查看该时点所有买卖与数量",
                        color = TextTertiary,
                        fontSize = 8.5.sp
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text("明细 →", color = AccentOrange, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (quote != null) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Sparkline(
                    values = listOf(quote.prevClose, quote.open, quote.low, quote.high, quote.price),
                    change = quote.changePct,
                    modifier = Modifier.width(56.dp).height(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "最新 ${formatPrice(quote.price)} · 均价 ${quote.averagePrice?.let { formatPrice(it) } ?: "--"} · 量比 ${quote.volumeRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "--"}",
                    color = TextTertiary,
                    fontSize = 8.5.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                if (quote.isLive) {
                    Tag("公开行情", FallGreen)
                } else {
                    Tag("离线演示", AccentOrange)
                }
            }
        }
    }
    if (showTradeDetails && selectedTrades.isNotEmpty()) {
        TradeDetailDialog(
            summaries = tradePointSummariesByAccount(selectedTrades),
            onDismiss = { showTradeDetails = false }
        )
    }
}

@Composable
private fun TradeDetailDialog(summaries: List<TradePointSummary>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NightSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text("成交明细", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                summaries.forEachIndexed { index, summary ->
                    val accountColor = if (summary.account == TradeAccount.MANUAL) AccentOrange else InfoBlue
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${summary.account.label}账户",
                            color = accountColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "逐笔成交（${summary.orders.size} 笔）",
                            color = TextTertiary,
                            fontSize = 9.sp
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        summary.summaryLabel,
                        color = TextPrimary,
                        fontSize = 10.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(Modifier.height(5.dp))
                    summary.sortedOrders.forEach { order ->
                        val buy = order.side == Side.BUY
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                if (buy) "B" else "S",
                                color = if (buy) RiseRed else FallGreen,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(18.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${if (buy) "买入" else "卖出"} ${String.format(Locale.US, "%,d", order.quantity)} 股 @ ${formatPrice(order.price)}",
                                    color = TextPrimary,
                                    fontSize = 10.sp
                                )
                                Text(
                                    "${formatTime(order.timestamp)} · ${tradeSourceLabel(order.source)}",
                                    color = TextTertiary,
                                    fontSize = 8.5.sp
                                )
                            }
                        }
                    }
                    if (index != summaries.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                        HLine()
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = AccentOrange) }
        }
    )
}

@Composable
private fun AiTeaser(
    state: AppUiState,
    code: String,
    onGenerate: () -> Unit,
    onOpen: () -> Unit
) {
    val analysis = state.analysis.takeIf { state.analysisCode == code }
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("AI 研判", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Pill(if (state.data.aiSettings.configured) "在线模型" else "本地引擎", AccentOrange)
            Spacer(Modifier.weight(1f))
            if (analysis != null) {
                Pill(
                    when (analysis.signal) {
                        Signal.BUY -> "偏多 · 强度 ${analysis.confidence}"
                        Signal.SELL -> "偏空 · 强度 ${analysis.confidence}"
                        Signal.HOLD -> "观望 · 强度 ${analysis.confidence}"
                    },
                    color = when (analysis.signal) {
                        Signal.BUY -> RiseRed
                        Signal.SELL -> FallGreen
                        Signal.HOLD -> AccentOrange
                    }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        when {
            state.aiLoading -> Text(state.aiStep.ifBlank { "分析中…" }, color = AccentOrange, fontSize = 11.sp)
            analysis != null -> Text(
                analysis.summary,
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            else -> Text(
                "聚合前一日美债、美元、中国政策、SFC淡仓与今天的主动买卖，生成可解释结论。",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "美债 · 美元 · 政策 · 淡仓 · 买卖",
                color = TextTertiary,
                fontSize = 8.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                when {
                    state.aiLoading -> "分析中…"
                    analysis != null -> "查看因子 →"
                    else -> "立即研判 →"
                },
                color = AccentOrange,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(enabled = !state.aiLoading) {
                    if (analysis != null) onOpen() else onGenerate()
                }
            )
        }
    }
}

@Composable
private fun OrderBookPanel(orderBook: OrderBook?) {
    val book = orderBook ?: return
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("买盘", color = RiseRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("卖盘", color = FallGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                String.format(Locale.US, "%.2f%%", book.bidRatio * 100),
                color = RiseRed,
                fontSize = 9.5.sp
            )
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(NightSurface2)
            ) {
                Box(
                    Modifier
                        .weight(book.bidRatio.coerceIn(0.02, 0.98).toFloat())
                        .fillMaxSize()
                        .background(RiseRed.copy(alpha = 0.75f))
                )
                Box(
                    Modifier
                        .weight((1 - book.bidRatio).coerceIn(0.02, 0.98).toFloat())
                        .fillMaxSize()
                        .background(FallGreen.copy(alpha = 0.75f))
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                String.format(Locale.US, "%.2f%%", (1 - book.bidRatio) * 100),
                color = FallGreen,
                fontSize = 9.5.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Text("档位", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(28.dp))
            Text("价格", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.weight(1f))
            Text("数量", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(54.dp))
            Text("单数", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(32.dp))
            Spacer(Modifier.width(8.dp))
            Text("档位", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(28.dp))
            Text("价格", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.weight(1f))
            Text("数量", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(54.dp))
            Text("单数", color = TextTertiary, fontSize = 8.5.sp, modifier = Modifier.width(32.dp))
        }
        Spacer(Modifier.height(4.dp))
        for (i in 0 until 10) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                OrderLevelCell(i + 1, book.bids.getOrNull(i), RiseRed, RiseRedSoft, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                OrderLevelCell(i + 1, book.asks.getOrNull(i), FallGreen, FallGreenSoft, Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(7.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tag("模拟盘口", AccentOrange)
            Spacer(Modifier.width(6.dp))
            Text(
                "由实时快照生成用于模拟撮合，非交易所十档行情",
                color = TextTertiary,
                fontSize = 8.5.sp
            )
        }
    }
}

@Composable
private fun OrderLevelCell(
    rank: Int,
    level: OrderBookLevel?,
    color: Color,
    bg: Color,
    modifier: Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(17.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(rank.toString(), color = color, fontSize = 8.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(5.dp))
        Text(
            level?.let { formatPrice(it.price) } ?: "--",
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Text(
            level?.let { compactLots(it.size) } ?: "0",
            color = TextSecondary,
            fontSize = 9.5.sp,
            modifier = Modifier.width(42.dp)
        )
        Text(
            level?.let { "(${it.orderCount})" } ?: "(0)",
            color = TextTertiary,
            fontSize = 8.5.sp,
            modifier = Modifier.width(28.dp)
        )
    }
}

@Composable
private fun BrokerPanel(orderBook: OrderBook?) {
    val book = orderBook ?: return
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row {
            Text("买盘经纪", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("卖盘经纪", color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row {
            BrokerColumn(book.bids, RiseRed, Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            BrokerColumn(book.asks, FallGreen, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        Text("经纪队列为模拟数据，仅用于还原交易软件的信息结构。", color = TextTertiary, fontSize = 8.5.sp)
    }
}

@Composable
private fun BrokerColumn(levels: List<OrderBookLevel>, color: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        levels.distinctBy { it.brokerCode }.take(2).forEach { level ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(15.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(color.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("B", color = color, fontSize = 7.5.sp)
                }
                Spacer(Modifier.width(5.dp))
                Text(level.brokerCode, color = TextTertiary, fontSize = 8.5.sp)
                Spacer(Modifier.width(5.dp))
                Text(level.brokerName, color = TextSecondary, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun StockTradeHistoryCard(manualOrders: List<TradeRecord>, aiOrders: List<TradeRecord>) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("我的交易记录", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("人工 ${manualOrders.size} 笔 · AI自动 ${aiOrders.size} 笔", color = TextTertiary, fontSize = 8.5.sp)
        }
        Spacer(Modifier.height(6.dp))
        if (manualOrders.isEmpty() && aiOrders.isEmpty()) {
            Text(
                "该股票暂无模拟成交记录。人工账户的手动单与 AI 自动账户的策略单会分别展示。",
                color = TextTertiary,
                fontSize = 9.5.sp,
                lineHeight = 14.sp
            )
        } else {
            manualOrders.take(3).forEach { order ->
                DetailTradeLine(order, "人工", AccentOrange)
            }
            aiOrders.take(3).forEach { order ->
                DetailTradeLine(order, "AI自动", Color(0xFF7C9CFF))
            }
            if (manualOrders.size + aiOrders.size > 6) {
                Spacer(Modifier.height(3.dp))
                Text(
                    "仅显示最近 6 笔；完整记录见「交易」页。",
                    color = TextTertiary,
                    fontSize = 8.5.sp
                )
            }
        }
    }
}

@Composable
private fun DetailTradeLine(order: TradeRecord, account: String, color: Color) {
    val sideColor = if (order.side == Side.BUY) RiseRed else FallGreen
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(color.copy(alpha = 0.12f))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(account, color = color, fontSize = 8.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(6.dp))
        Text(
            if (order.side == Side.BUY) "买" else "卖",
            color = sideColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.width(4.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${String.format(Locale.US, "%,d", order.quantity)} 股 @${formatPrice(order.price)}",
                color = TextSecondary,
                fontSize = 9.5.sp
            )
            Text(
                "${formatTime(order.timestamp)} · ${tradeSourceLabel(order.source)}",
                color = TextTertiary,
                fontSize = 8.sp
            )
        }
        if (order.side == Side.SELL) {
            Text(
                String.format(Locale.US, "%+,.2f", order.realizedPnl),
                color = priceColor(order.realizedPnl),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun tradeSourceLabel(source: com.wilin.virtualstock.data.OrderSource): String = when (source) {
    com.wilin.virtualstock.data.OrderSource.MANUAL -> "手动"
    com.wilin.virtualstock.data.OrderSource.AI -> "AI"
    com.wilin.virtualstock.data.OrderSource.AUTO -> "自动"
    com.wilin.virtualstock.data.OrderSource.STOP_LOSS -> "止损"
    com.wilin.virtualstock.data.OrderSource.TAKE_PROFIT -> "止盈"
    com.wilin.virtualstock.data.OrderSource.LIMIT -> "限价"
}

@Composable
private fun RecentTradesCard(points: List<PricePoint>) {
    if (points.size < 2) return
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("最近成交", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Tag("分时逐笔", TextTertiary)
            Spacer(Modifier.weight(1f))
            Text("按分钟汇总", color = TextTertiary, fontSize = 8.5.sp)
        }
        Spacer(Modifier.height(6.dp))
        val start = maxOf(1, points.size - 6)
        for (index in points.lastIndex downTo start) {
            val point = points[index]
            val previous = points[index - 1]
            val delta = (point.volume - previous.volume).coerceAtLeast(0)
            val color = if (point.price >= previous.price) RiseRed else FallGreen
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(point.time, color = TextTertiary, fontSize = 9.sp, modifier = Modifier.width(42.dp))
                Text(
                    formatPrice(point.price),
                    color = color,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "量 ${formatVolume(delta)}",
                    color = TextSecondary,
                    fontSize = 9.sp
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            "分时成交为公开接口的分钟汇总，量列为相邻分钟增量。",
            color = TextTertiary,
            fontSize = 8.sp
        )
    }
}

@Composable
private fun DetailSignalCard(state: AppUiState, code: String) {
    val analysis = state.analysis ?: return
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("AI 研判", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(7.dp))
            Pill(
                when (analysis.signal) {
                    Signal.BUY -> "偏多"
                    Signal.SELL -> "偏空"
                    Signal.HOLD -> "观望"
                },
                color = when (analysis.signal) {
                    Signal.BUY -> RiseRed
                    Signal.SELL -> FallGreen
                    Signal.HOLD -> AccentOrange
                },
                filled = true
            )
            Spacer(Modifier.weight(1f))
            Text("信号强度 ${analysis.confidence}/100", color = TextTertiary, fontSize = 9.5.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(analysis.summary, color = TextSecondary, fontSize = 11.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(8.dp))
        Text("操作计划", color = AccentOrange, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(3.dp))
        Text(analysis.actionPlan, color = TextSecondary, fontSize = 10.5.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(8.dp))
        Row {
            Text(
                "支撑 ${analysis.support?.let { formatPrice(it) } ?: "--"}",
                color = FallGreen,
                fontSize = 9.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                "压力 ${analysis.resistance?.let { formatPrice(it) } ?: "--"}",
                color = RiseRed,
                fontSize = 9.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                analysis.model,
                color = TextTertiary,
                fontSize = 8.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(analysis.dataQuality, color = TextTertiary, fontSize = 8.5.sp)
    }
}

@Composable
private fun DetailFactorRow(label: String, value: String, score: Double, detail: String) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp),
        padding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(7.dp))
            Text(value, color = TextTertiary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(
                String.format(Locale.US, "%+.2f", score),
                color = if (score >= 0) RiseRed else FallGreen,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(5.dp))
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            drawRoundRect(color = NightBorder, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f))
            val fraction = ((score + 1) / 2).coerceIn(0.0, 1.0).toFloat()
            drawRoundRect(
                color = if (score >= 0) RiseRed else FallGreen,
                size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f)
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(detail, color = TextTertiary, fontSize = 9.sp, lineHeight = 13.sp)
    }
}

@Composable
private fun AnalysisIntro(error: String?, onGenerate: () -> Unit) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text("生成可解释的 AI 研判", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "系统会检索前一交易日的美债、美元、中国政策与个股资讯，SFC 淡仓申报，" +
                "以及今天的分时成交与主动买卖估算，再给出偏多/观望/偏空结论。",
            color = TextSecondary,
            fontSize = 10.5.sp,
            lineHeight = 16.sp
        )
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(error, color = RiseRed, fontSize = 10.sp)
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AccentOrange)
                .clickable { onGenerate() },
            contentAlignment = Alignment.Center
        ) {
            Text("开始 AI 研判", color = Color(0xFF1B1207), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CompanyPanel(stock: Stock, quote: StockQuote?) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StockLogo(stock, 46.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stock.name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("${stock.code} · ${stock.sector}", color = TextTertiary, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        HLine()
        Spacer(Modifier.height(12.dp))
        CompanyRow("上市市场", "香港交易所")
        CompanyRow("行业分类", stock.sector)
        CompanyRow("每手股数", "${quote?.lotSize ?: stock.lotSize} 股")
        CompanyRow("总市值", quote?.marketCap?.let { formatBigMoney(it) } ?: "--")
        CompanyRow("总股本", quote?.totalShares?.let { formatBigMoney(it) } ?: "--")
        CompanyRow("52周区间", if (quote?.high52 != null && quote.low52 != null) {
            "${formatPrice(quote.high52)} - ${formatPrice(quote.low52)}"
        } else "--")
        CompanyRow("货币", quote?.currency ?: "HKD")
        Spacer(Modifier.height(12.dp))
        Text(
            "公司业务与财报数据尚未接入。本页展示的是公开行情接口返回的交易参数，避免编造公司资料。",
            color = TextTertiary,
            fontSize = 9.sp,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun CompanyRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = TextTertiary, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
        Text(value, color = TextSecondary, fontSize = 10.5.sp)
    }
}

@Composable
private fun DetailNewsRow(news: NewsItem) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (news.url.isNotBlank()) runCatching { uriHandler.openUri(news.url) } }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag(news.topic, Color(0xFF7C9CFF))
                Spacer(Modifier.width(6.dp))
                Text(news.source, color = TextTertiary, fontSize = 8.5.sp)
                Spacer(Modifier.weight(1f))
                Text(formatShortDate(news.publishedAt), color = TextTertiary, fontSize = 8.5.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(news.title, color = TextSecondary, fontSize = 11.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DataNote() {
    Text(
        "AI 研判基于公开数据与规则模型，可能滞后或出错；模拟成交不构成投资建议。",
        color = TextTertiary,
        fontSize = 9.sp,
        lineHeight = 14.sp,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
    )
}

@Composable
private fun BottomActionBar(
    enabled: Boolean,
    onBuy: () -> Unit,
    onSell: () -> Unit,
    onAi: () -> Unit,
    onAuto: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(NightSurface)
            .border(width = 0.5.dp, color = NightBorder)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionButton("买入", RiseRed, enabled, Modifier.weight(1f), onBuy)
            ActionButton("卖出", FallGreen, enabled, Modifier.weight(1f), onSell)
            ActionButton("AI 研判", NightSurface2, enabled, Modifier.weight(1.1f), onAi, textColor = AccentOrange)
            ActionButton("自动", NightSurface2, enabled, Modifier.width(62.dp), onAuto, textColor = TextSecondary)
        }
        Text(
            "人工账户手动单 · AI 账户由自动策略下单",
            color = TextTertiary,
            fontSize = 8.sp,
            modifier = Modifier.padding(start = 16.dp, bottom = 5.dp)
        )
    }
}

@Composable
private fun ActionButton(
    label: String,
    background: Color,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    textColor: Color = if (background == NightSurface2) TextPrimary else Color(0xFF1B1207)
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) background else NightSurface2)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) textColor else TextTertiary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private fun formatMaybePrice(value: Double): String = if (value > 0) formatPrice(value) else "--"

private fun compactLots(size: Int): String = when {
    size <= 0 -> "0"
    size >= 1_000_000 -> String.format(Locale.US, "%.1fM", size / 1_000_000.0)
    size >= 1_000 -> "${size / 1_000}K"
    else -> size.toString()
}
