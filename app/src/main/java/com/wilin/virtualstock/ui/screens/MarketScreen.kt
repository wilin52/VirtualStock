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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.RecommendationItem
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.Stock
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.formatClock
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatVolume
import com.wilin.virtualstock.ui.components.ChangeText
import com.wilin.virtualstock.ui.components.EmptyState
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.LoadingBlock
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.RiseFallPill
import com.wilin.virtualstock.ui.components.StockLogo
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.RiseRed
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary

@Composable
fun MarketScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenStock: (String) -> Unit
) {
    var sector by remember { mutableStateOf("全部") }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            ScreenHeader(
                title = "行情",
                subtitle = "港股 · 搜索代码或名称",
                onRefresh = { viewModel.refreshNow() }
            )
        }
        item {
            SearchField(
                query = state.searchQuery,
                loading = state.searchLoading,
                onQueryChange = viewModel::onSearchQueryChange,
                onClear = viewModel::clearSearch
            )
        }
        if (state.searchQuery.isNotBlank()) {
            item {
                Text(
                    "搜索结果",
                    color = TextTertiary,
                    fontSize = 10.5.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
            if (state.searchLoading && state.searchResults.isEmpty()) {
                item { LoadingBlock("正在搜索港股…") }
            } else if (state.searchResults.isEmpty()) {
                item { EmptyState("没有找到相关港股", "试试输入 5 位代码，例如 00700", glyph = "⌕") }
            } else {
                items(state.searchResults, key = { "search-${it.code}" }) { stock ->
                    MarketRow(
                        stock = stock,
                        quote = state.quotes[stock.code],
                        watched = stock.code in state.data.watchlist,
                        onClick = { onOpenStock(stock.code) },
                        onToggleWatch = { viewModel.toggleWatchlist(stock.code) }
                    )
                }
            }
        } else {
            item {
                RecommendationSection(
                    state = state,
                    onOpenStock = onOpenStock,
                    onBuy = { viewModel.openTicket(it, Side.BUY) },
                    onSell = { viewModel.openTicket(it, Side.SELL) },
                    onRefresh = viewModel::refreshRecommendations
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(StockCatalog.sectors) { item ->
                        SectorChip(item, item == sector) { sector = item }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (sector == "全部") "全部港股" else "$sector 板块",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${state.liveQuoteCount} 只实时报价",
                        color = TextTertiary,
                        fontSize = 9.5.sp
                    )
                }
            }
            val list = StockCatalog.stocks.filter { sector == "全部" || it.sector == sector }
            items(list, key = { it.code }) { stock ->
                MarketRow(
                    stock = stock,
                    quote = state.quotes[stock.code],
                    watched = stock.code in state.data.watchlist,
                    onClick = { onOpenStock(stock.code) },
                    onToggleWatch = { viewModel.toggleWatchlist(stock.code) }
                )
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
                Text(
                    "搜索数据来自腾讯公开接口；行情为公开快照，可能延迟或限流。",
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    loading: Boolean,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(NightSurface)
            .border(1.dp, NightBorder, RoundedCornerShape(13.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text("搜索港股代码 / 名称，如 09911", color = TextTertiary, fontSize = 12.5.sp)
                    }
                    inner()
                }
            }
        )
        if (loading) {
            Text("…", color = AccentOrange, fontSize = 13.sp)
        } else if (query.isNotEmpty()) {
            Icon(
                Icons.Default.Close,
                contentDescription = "清空",
                tint = TextTertiary,
                modifier = Modifier.size(18.dp).clickable { onClear() }
            )
        }
    }
}

@Composable
private fun SectorChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AccentOrange.copy(alpha = 0.14f) else NightSurface)
            .border(
                1.dp,
                if (selected) AccentOrange.copy(alpha = 0.45f) else NightBorder,
                RoundedCornerShape(50)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) AccentOrange else TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun MarketRow(
    stock: Stock,
    quote: StockQuote?,
    watched: Boolean,
    onClick: () -> Unit,
    onToggleWatch: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StockLogo(stock, 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stock.name,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Text(stock.code, color = TextTertiary, fontSize = 9.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                buildString {
                    append(stock.sector)
                    if (quote != null) {
                        append(" · 成交 ")
                        append(formatVolume(quote.volume))
                        append("股")
                    }
                },
                color = TextTertiary,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                quote?.let { formatPrice(it.price) } ?: "--",
                color = quote?.let { priceColor(it.change) } ?: TextSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            if (quote != null) {
                RiseFallPill(quote.changePct)
            } else {
                Text("待加载", color = TextTertiary, fontSize = 9.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = if (watched) Icons.Default.Star else Icons.Outlined.StarBorder,
            contentDescription = if (watched) "移除自选" else "添加自选",
            tint = if (watched) AccentOrange else TextTertiary,
            modifier = Modifier
                .size(22.dp)
                .clickable { onToggleWatch() }
        )
    }
}


@Composable
private fun RecommendationSection(
    state: AppUiState,
    onOpenStock: (String) -> Unit,
    onBuy: (String) -> Unit,
    onSell: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val sorted = state.recommendations.sortedByDescending { it.analysis.score }
    val longs = sorted.take(3)
    val longCodes = longs.map { it.quote.code }.toSet()
    val shorts = sorted.asReversed().filter { it.quote.code !in longCodes }.take(3)
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("今日 AI 推荐", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(7.dp))
            Pill("AI 快速扫描", AccentOrange)
            Spacer(Modifier.weight(1f))
            Text(
                if (state.recommendationsLoading) "扫描中…" else "刷新",
                color = if (state.recommendationsLoading) TextTertiary else AccentOrange,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable(enabled = !state.recommendationsLoading) { onRefresh() }
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            if (state.recommendationsAt > 0) {
                val online = if (state.recommendationsOnlineCount > 0) " · 在线复核 ${state.recommendationsOnlineCount} 只" else ""
                "今日扫描 ${state.recommendationsScanned} 只$online · 生成于 ${formatClock(state.recommendationsAt)} · 不构成投资建议"
            } else {
                "基于当前行情、分时买卖、均线、美债/美元、政策与 SFC 淡仓"
            },
            color = TextTertiary,
            fontSize = 8.5.sp
        )
        Spacer(Modifier.height(9.dp))
        when {
            state.recommendations.isEmpty() && state.recommendationsLoading -> {
                LoadingBlock("AI 正在扫描港股…")
            }
            state.recommendations.isEmpty() && state.recommendationsError != null -> {
                Text(
                    "推荐生成失败：${state.recommendationsError}",
                    color = TextSecondary,
                    fontSize = 10.sp,
                    lineHeight = 15.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "重试",
                    color = AccentOrange,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { onRefresh() }
                )
            }
            state.recommendations.isEmpty() -> {
                Text("尚未生成今日推荐。", color = TextTertiary, fontSize = 10.sp)
            }
            else -> {
                if (longs.isNotEmpty()) {
                    RecommendationGroupHeader("AI 看涨候选", longCodes.size, RiseRed)
                    longs.forEach { item ->
                        RecommendationRow(
                            item = item,
                            state = state,
                            onOpenStock = onOpenStock,
                            onBuy = onBuy,
                            onSell = onSell,
                            showBuy = true
                        )
                    }
                }
                if (shorts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    HLine()
                    Spacer(Modifier.height(8.dp))
                    RecommendationGroupHeader("AI 看跌候选", shorts.size, FallGreen)
                    shorts.forEach { item ->
                        RecommendationRow(
                            item = item,
                            state = state,
                            onOpenStock = onOpenStock,
                            onBuy = onBuy,
                            onSell = onSell,
                            showBuy = false
                        )
                    }
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    "偏多/偏空由 AI 评分决定；信号强度不足时显示「观望」。快捷买卖只进入人工账户。快速扫描未逐只检索个股新闻，详情页的完整研判会补齐新闻因子。",
                    color = TextTertiary,
                    fontSize = 8.5.sp,
                    lineHeight = 13.sp
                )
            }
        }
        if (state.recommendations.isNotEmpty() && state.recommendationsError != null) {
            Spacer(Modifier.height(5.dp))
            Text("刷新失败：${state.recommendationsError}", color = TextTertiary, fontSize = 8.5.sp)
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun RecommendationGroupHeader(title: String, count: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 3.dp)) {
        Box(Modifier.size(5.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(title, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(5.dp))
        Text("$count 只", color = TextTertiary, fontSize = 8.5.sp)
    }
}

@Composable
private fun RecommendationRow(
    item: RecommendationItem,
    state: AppUiState,
    onOpenStock: (String) -> Unit,
    onBuy: (String) -> Unit,
    onSell: (String) -> Unit,
    showBuy: Boolean
) {
    val quote = item.quote
    val analysis = item.analysis
    val stock = StockCatalog.find(quote.code) ?: StockCatalog.stockFromQuote(quote)
    val signalColor = when (analysis.signal) {
        Signal.BUY -> RiseRed
        Signal.SELL -> FallGreen
        Signal.HOLD -> AccentOrange
    }
    val signalLabel = when (analysis.signal) {
        Signal.BUY -> "偏多"
        Signal.SELL -> "偏空"
        Signal.HOLD -> "观望"
    }
    val hasManualPosition = state.data.manualBook.positions[quote.code] != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenStock(quote.code) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StockLogo(stock, 34.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    quote.name,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(5.dp))
                Text(quote.code, color = TextTertiary, fontSize = 8.5.sp)
                Spacer(Modifier.width(5.dp))
                Pill("$signalLabel · 强度 ${analysis.confidence}", signalColor)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                analysis.summary,
                color = TextTertiary,
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(7.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatPrice(quote.price),
                color = priceColor(quote.change),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                String.format("%+.2f%%", quote.changePct),
                color = priceColor(quote.changePct),
                fontSize = 9.sp
            )
            when {
                showBuy && analysis.signal == Signal.BUY -> RecommendationAction("买入", RiseRed) {
                    onBuy(quote.code)
                }
                !showBuy && analysis.signal == Signal.SELL && hasManualPosition ->
                    RecommendationAction("卖出", FallGreen) { onSell(quote.code) }
                else -> Unit
            }
        }
    }
}

@Composable
private fun RecommendationAction(label: String, color: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.15f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
