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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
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
import com.wilin.virtualstock.ai.AiReviewResult
import com.wilin.virtualstock.ai.ReviewEngine
import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.Factor
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.MainTab
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.ShortPosition
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.formatBigMoney
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatShortDate
import com.wilin.virtualstock.ui.components.ChangeText
import com.wilin.virtualstock.ui.components.ConfidenceGauge
import com.wilin.virtualstock.ui.components.EmptyState
import com.wilin.virtualstock.ui.components.GradientCard
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.LoadingBlock
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.ScoreBar
import com.wilin.virtualstock.ui.components.SectionHeader
import com.wilin.virtualstock.ui.components.StockLogo
import com.wilin.virtualstock.ui.components.Tag
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.FallGreenSoft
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
fun AiScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenStock: (String) -> Unit
) {
    val code = state.aiCode ?: state.data.watchlist.firstOrNull()
    val analysis = state.analysis.takeIf { state.analysisCode == code }
    val review = ReviewEngine.review(
        aiBook = state.data.aiBook,
        manualBook = state.data.manualBook,
        initialCapital = state.data.initialCapital,
        autoLogs = state.data.autoLogs,
        quotes = state.quotes
    )
    var showSearch by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
        item {
            ScreenHeader(
                title = "AI 投研",
                subtitle = "可解释量化 · 隔夜信息聚合",
                badge = if (state.data.aiSettings.configured) "在线模型" else "本地引擎",
                badgeColor = if (state.data.aiSettings.configured) AccentOrange else FallGreen,
                onSettings = { viewModel.openAiSettings() }
            )
        }
        item { QaEntryCard(onOpen = { viewModel.openQa() }) }
        item {
            StockPicker(
                state = state,
                selected = code,
                onSelect = { viewModel.selectAiStock(it) },
                onSearch = { showSearch = true }
            )
        }
        if (code == null) {
            item {
                EmptyState("请先添加一只港股", "从行情页搜索并加入自选，AI 才有分析对象", glyph = "✦")
            }
            return@LazyColumn
        }
        item {
            GenerateBar(
                state = state,
                code = code,
                onGenerate = { viewModel.generateAnalysis(code) }
            )
        }
        if (state.aiLoading) {
            item {
                AnalysisLoading(state.aiStep)
            }
        } else if (state.aiError != null) {
            item {
                VCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text("研判失败", color = RiseRed, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(state.aiError, color = TextSecondary, fontSize = 11.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "重试",
                        color = AccentOrange,
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { viewModel.generateAnalysis(code) }
                    )
                }
            }
        }
        if (analysis != null) {
            item { SignalCard(analysis, state.quotes[code]?.name ?: code) }
            item {
                SectionHeader(
                    title = "因子拆解",
                    action = "每项均可追溯",
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }
            items(analysis.factors, key = { "factor-${it.key}" }) { factor ->
                FactorRow(factor)
            }
            item {
                SectionHeader(
                    title = "隔夜与前一交易日信息",
                    action = "数据快照",
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }
            item { MacroGrid(state.macro) }
            item { ShortCard(state.shortPosition?.takeIf { it.code == code }) }
            item {
                SectionHeader(
                    title = "资讯摘要",
                    action = "${state.news.size} 条",
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }
            if (state.news.isEmpty()) {
                item { EmptyState("暂无新闻", "Google News 不可用或近3日无相关报道", glyph = "◌") }
            } else {
                items(state.news.take(8), key = { "news-${it.title}" }) { news ->
                    NewsRow(news)
                }
            }
        } else if (!state.aiLoading) {
            item { AiIntroCard(onGenerate = { viewModel.generateAnalysis(code) }) }
            item {
                SectionHeader(
                    title = "隔夜宏观快照",
                    action = "公开数据",
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
                )
            }
            item { MacroGrid(state.macro) }
            item { ShortCard(state.shortPosition?.takeIf { it.code == code }) }
        }
        item {
            SectionHeader(
                title = "AI 自动交易",
                action = "策略设置",
                onAction = { viewModel.openAutoTrade(code) },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
            )
        }
        item { AutoTradeCard(state, viewModel, code) }
        item {
            SectionHeader(
                title = "AI 自动交易复盘",
                action = "进入复盘",
                onAction = { viewModel.openReview() },
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)
            )
        }
        item { ReviewTeaserCard(review, onOpen = { viewModel.openReview() }) }
        item {
            Text(
                "AI 结论由公开数据与规则模型生成，可能滞后或出错；不构成任何投资建议。模拟交易不接入交易所。",
                color = TextTertiary,
                fontSize = 9.5.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)
            )
        }
    }
    if (showSearch) {
        AiStockSearchSheet(
            state = state,
            viewModel = viewModel,
            onDismiss = { showSearch = false }
        )
    }
}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiStockSearchSheet(
    state: AppUiState,
    viewModel: AppViewModel,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) { viewModel.onSearchQueryChange("") }
    ModalBottomSheet(
        onDismissRequest = {
            viewModel.clearSearch()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = NightSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("搜索并选中股票", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("选中后可直接做 AI 研判与自动交易", color = TextTertiary, fontSize = 9.5.sp)
                }
                Icon(
                    Icons.Default.Close,
                    contentDescription = "关闭",
                    tint = TextTertiary,
                    modifier = Modifier
                        .size(22.dp)
                        .clickable {
                            viewModel.clearSearch()
                            onDismiss()
                        }
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(NightSurface2)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::onSearchQueryChange,
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = TextPrimary, fontSize = 13.sp),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (state.searchQuery.isEmpty()) {
                                Text("港股代码或名称，如 09911 / 腾讯", color = TextTertiary, fontSize = 12.sp)
                            }
                            inner()
                        }
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            when {
                state.searchQuery.isBlank() -> {
                    Text(
                        "输入关键字开始搜索；结果来自腾讯港股搜索接口。",
                        color = TextTertiary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                }
                state.searchLoading && state.searchResults.isEmpty() -> LoadingBlock("正在搜索港股…")
                state.searchResults.isEmpty() -> {
                    Text(
                        "没有找到匹配的港股，试试 5 位代码或英文名。",
                        color = TextTertiary,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 390.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        state.searchResults.forEach { stock ->
                            val quote = state.quotes[stock.code]
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        viewModel.selectAiStock(stock.code)
                                        viewModel.clearSearch()
                                        onDismiss()
                                    }
                                    .padding(vertical = 9.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StockLogo(stock, 34.dp)
                                Spacer(Modifier.width(9.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(stock.name, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${stock.code} · ${stock.sector}",
                                        color = TextTertiary,
                                        fontSize = 9.sp
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        quote?.let { formatPrice(it.price) } ?: "--",
                                        color = quote?.let { priceColor(it.change) } ?: TextSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (quote != null) {
                                        Text(
                                            String.format(Locale.US, "%+.2f%%", quote.changePct),
                                            color = priceColor(quote.changePct),
                                            fontSize = 9.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "选中后可在「AI 自动交易」里启用策略；当前持仓与现金不会因选中而改变。",
                color = TextTertiary,
                fontSize = 8.5.sp,
                lineHeight = 13.sp
            )
        }
    }
}

@Composable
private fun StockPicker(
    state: AppUiState,
    selected: String?,
    onSelect: (String) -> Unit,
    onSearch: () -> Unit
) {
    val codes = (state.data.watchlist + listOfNotNull(selected)).distinct()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .border(1.dp, NightBorder, RoundedCornerShape(11.dp))
                    .clickable { onSearch() }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("+ 搜索", color = TextTertiary, fontSize = 11.sp)
            }
        }
        items(codes) { code ->
            val stock = StockCatalog.find(code)
            val quote = state.quotes[code]
            val active = code == selected
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (active) AccentOrange.copy(alpha = 0.13f) else NightSurface)
                    .border(
                        1.dp,
                        if (active) AccentOrange.copy(alpha = 0.45f) else NightBorder,
                        RoundedCornerShape(11.dp)
                    )
                    .clickable { onSelect(code) }
                    .padding(horizontal = 11.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stock?.name ?: quote?.name ?: code,
                    color = if (active) AccentOrange else TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
                if (quote != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        String.format(Locale.US, "%+.2f%%", quote.changePct),
                        color = priceColor(quote.changePct),
                        fontSize = 9.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun GenerateBar(state: AppUiState, code: String, onGenerate: () -> Unit) {
    val quote = state.quotes[code]
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(NightSurface2)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                quote?.name ?: code,
                color = TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                if (quote == null) "正在获取行情" else "${formatPrice(quote.price)} · ${if (quote.isLive) "公开行情" else "离线演示"}",
                color = if (quote == null) TextTertiary else priceColor(quote.change),
                fontSize = 9.5.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(AccentOrange)
                .clickable(enabled = !state.aiLoading) { onGenerate() }
                .padding(horizontal = 13.dp, vertical = 8.dp)
        ) {
            Text(
                if (state.aiLoading) "分析中…" else if (state.analysisCode == code) "重新研判" else "生成研判",
                color = Color(0xFF1B1207),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AnalysisLoading(step: String) {
    VCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(AccentOrange.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text("✦", color = AccentOrange, fontSize = 15.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("正在构建研判", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Text(step.ifBlank { "检索公开数据…" }, color = TextTertiary, fontSize = 10.sp)
            }
        }
        LoadingBlock("检索腾讯行情 / 美债美元 / SFC / Google News…")
    }
}

@Composable
private fun SignalCard(analysis: AiAnalysis, stockName: String) {
    val color = when (analysis.signal) {
        Signal.BUY -> RiseRed
        Signal.SELL -> FallGreen
        Signal.HOLD -> AccentOrange
    }
    GradientCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(
                        when (analysis.signal) {
                            Signal.BUY -> "偏多"
                            Signal.SELL -> "偏空"
                            Signal.HOLD -> "观望"
                        },
                        color = color,
                        filled = true
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(stockName, color = TextSecondary, fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (analysis.signal == Signal.BUY) "关注分批机会" else if (analysis.signal == Signal.SELL) "控制仓位风险" else "等待信号确认",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(3.dp))
                val scoreSource = when {
                    analysis.model.startsWith("在线模型") -> "在线模型"
                    analysis.model.contains("在线模型调用失败") -> "本地回退"
                    else -> "本地模型"
                }
                Text(
                    "综合评分 ${String.format(Locale.US, "%+.2f", analysis.score * 100)} / 100 · $scoreSource",
                    color = TextTertiary,
                    fontSize = 10.sp
                )
            }
            ConfidenceGauge(analysis.signal, analysis.confidence, size = 118.dp)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            analysis.summary,
            color = TextSecondary,
            fontSize = 11.5.sp,
            lineHeight = 18.sp
        )
        Spacer(Modifier.height(12.dp))
        HLine(Color(0xFF3A2C1C))
        Spacer(Modifier.height(10.dp))
        Text("操作计划", color = AccentOrange, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(analysis.actionPlan, color = TextSecondary, fontSize = 11.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(10.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("参考支撑", color = TextTertiary, fontSize = 9.sp)
                Text(
                    analysis.support?.let { formatPrice(it) } ?: "--",
                    color = FallGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Column(Modifier.weight(1f)) {
                Text("参考压力", color = TextTertiary, fontSize = 9.sp)
                Text(
                    analysis.resistance?.let { formatPrice(it) } ?: "--",
                    color = RiseRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Column(Modifier.weight(1.4f)) {
                Text("模型 / 数据", color = TextTertiary, fontSize = 9.sp)
                Text(
                    analysis.model,
                    color = TextSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (analysis.risks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            analysis.risks.take(3).forEach { risk ->
                Row(verticalAlignment = Alignment.Top) {
                    Text("•", color = AccentOrange, fontSize = 10.sp)
                    Spacer(Modifier.width(5.dp))
                    Text(risk, color = TextTertiary, fontSize = 9.5.sp, lineHeight = 14.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "生成于 ${formatShortDate(analysis.generatedAt)} · ${analysis.dataQuality}",
            color = TextTertiary,
            fontSize = 8.5.sp,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun FactorRow(factor: Factor) {
    val color = when {
        factor.score > 0.1 -> RiseRed
        factor.score < -0.1 -> FallGreen
        else -> TextSecondary
    }
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp),
        padding = PaddingValues(horizontal = 13.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(factor.label, color = TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(7.dp))
            Text(
                factor.value,
                color = TextTertiary,
                fontSize = 9.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                String.format(Locale.US, "%+.2f", factor.score),
                color = color,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(6.dp))
        ScoreBar(factor.score)
        Spacer(Modifier.height(6.dp))
        Text(factor.detail, color = TextTertiary, fontSize = 9.5.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun MacroGrid(macro: MacroData?) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MacroCell(
                "美债 10Y",
                macro?.us10y?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--",
                macro?.us10yChangeBp?.let { String.format(Locale.US, "%+.1fbp / 5日", it) } ?: "暂无数据",
                Modifier.weight(1f),
                macro?.us10yChangeBp ?: 0.0
            )
            MacroCell(
                "美联储有效利率",
                macro?.fedRate?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--",
                macro?.fedChangeBp?.let { String.format(Locale.US, "%+.1fbp / 20日", it) } ?: "暂无数据",
                Modifier.weight(1f),
                macro?.fedChangeBp ?: 0.0
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MacroCell(
                "美元指数${if (macro?.dollarIsProxy == true) "代理" else " DXY"}",
                macro?.dollarIndex?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                macro?.dollarChangePct?.let { String.format(Locale.US, "%+.2f%% / 5日", it) } ?: "暂无数据",
                Modifier.weight(1f),
                macro?.dollarChangePct ?: 0.0
            )
            MacroCell(
                "恒生指数",
                macro?.hsi?.let { String.format(Locale.US, "%,.2f", it) } ?: "--",
                macro?.hsiChangePct?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "暂无数据",
                Modifier.weight(1f),
                macro?.hsiChangePct ?: 0.0
            )
        }
        Text(
            "宏观快照：${macro?.source?.ifBlank { "FRED" } ?: "等待加载"}" +
                "（${macro?.asOf?.ifBlank { "近期" } ?: "等待加载"}）· 数据可能滞后于最新交易时段",
            color = TextTertiary,
            fontSize = 8.5.sp
        )
    }
}

@Composable
private fun MacroCell(
    label: String,
    value: String,
    change: String,
    modifier: Modifier,
    changeValue: Double
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(NightSurface)
            .border(1.dp, NightBorder, RoundedCornerShape(13.dp))
            .padding(12.dp)
    ) {
        Text(label, color = TextTertiary, fontSize = 9.5.sp)
        Spacer(Modifier.height(5.dp))
        Text(value, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(
            change,
            color = priceColor(changeValue),
            fontSize = 9.sp
        )
    }
}

@Composable
private fun ShortCard(short: ShortPosition?) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SFC 淡仓申报", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Tag("每周", Color(0xFF7C9CFF))
            Spacer(Modifier.weight(1f))
            Icon(Icons.Outlined.Public, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(short?.reportDate ?: "暂无", color = TextTertiary, fontSize = 9.sp)
        }
        Spacer(Modifier.height(9.dp))
        if (short == null) {
            Text("未取得该股票的 SFC 合计淡仓数据。", color = TextTertiary, fontSize = 10.5.sp)
        } else {
            Row {
                Column(Modifier.weight(1f)) {
                    Text("合计淡仓", color = TextTertiary, fontSize = 9.sp)
                    Text(
                        "${formatBigMoney(short.shares.toDouble())} 股",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("占已发行股本", color = TextTertiary, fontSize = 9.sp)
                    Text(
                        short.pctOfShares?.let { String.format(Locale.US, "%.2f%%", it) } ?: "--",
                        color = if ((short.pctOfShares ?: 0.0) >= 3) RiseRed else TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("淡仓市值", color = TextTertiary, fontSize = 9.sp)
                    Text(
                        "HK$ " + formatBigMoney(short.valueHkd),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                "SFC 合计淡仓为每周申报口径，不等于当日沽空成交；仅作为空头压力参考。",
                color = TextTertiary,
                fontSize = 8.5.sp,
                lineHeight = 12.sp
            )
        }
    }
}

@Composable
private fun NewsRow(news: NewsItem) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                if (news.url.isNotBlank()) runCatching { uriHandler.openUri(news.url) }
            }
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
            Text(
                news.title,
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Default.ArrowForward,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(13.dp).padding(top = 14.dp)
        )
    }
}

@Composable
private fun AiIntroCard(onGenerate: () -> Unit) {
    GradientCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(AccentOrange.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = AccentOrange,
                    modifier = Modifier.size(21.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text("一键生成可解释研判", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("不是黑盒预测，每个因子都能追溯来源", color = TextTertiary, fontSize = 9.5.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "系统会并行检索前一交易日的美国国债、美元与美联储利率，中国政策与个股资讯，" +
                "SFC 合计淡仓，以及当天的分时成交与主动买卖估算，再给出偏多 / 观望 / 偏空结论和风险提示。",
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 18.sp
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AccentOrange)
                .clickable { onGenerate() },
            contentAlignment = Alignment.Center
        ) {
            Text("开始 AI 研判", color = Color(0xFF1B1207), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun QaEntryCard(onOpen: () -> Unit) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        onClick = onOpen
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentOrange.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text("问", color = AccentOrange, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("交易问答", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    Pill("本地 / 在线", AccentOrange)
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "为什么买入、为什么卖出、复盘还有哪些疑问，可以直接追问",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
            }
            Text("进入 →", color = AccentOrange, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ReviewTeaserCard(review: AiReviewResult, onOpen: () -> Unit) {
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable { onOpen() }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AI 自动账户逐笔归因", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "自动成交 ${review.autoTrades} 笔 · 已平仓 ${review.closedTrades} 笔 · 胜率 " +
                        if (review.closedTrades > 0) String.format(Locale.US, "%.1f%%", review.winRatePct) else "--",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    String.format(Locale.US, "%+,.2f", review.totalPnl),
                    color = priceColor(review.totalPnl),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text("合计盈亏", color = TextTertiary, fontSize = 8.5.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        HLine()
        Spacer(Modifier.height(9.dp))
        Text(
            review.narrative,
            color = TextSecondary,
            fontSize = 10.sp,
            lineHeight = 15.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Text("查看逐笔原因与模型复盘 →", color = AccentOrange, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AutoTradeCard(state: AppUiState, viewModel: AppViewModel, code: String) {
    val config = viewModel.autoConfigFor(code)
    val logs = state.data.autoLogs.filter { it.code == code }.take(2)
    VCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("AI自动账户 · 自动盯盘", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(7.dp))
                    if (config.enabled) {
                        if (state.autoLastDataAt > 0) {
                            Pill("监控中", FallGreen, filled = true)
                        } else {
                            Pill("准备数据", AccentOrange)
                        }
                    }
                }
                Text(
                    if (config.enabled) "根据实时信号与止盈止损自动模拟下单；仅应用前台运行时持续评估" else "启用后按 AI 信号、止损止盈与仓位上限执行",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
            }
            Switch(
                checked = config.enabled,
                onCheckedChange = { viewModel.toggleAuto(code, it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF1B1207),
                    checkedTrackColor = AccentOrange,
                    uncheckedThumbColor = TextTertiary,
                    uncheckedTrackColor = NightSurface2
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tag("预算 HK$ ${String.format(Locale.US, "%,.0f", config.budgetHkd)}", TextSecondary)
            Tag("止损 ${String.format(Locale.US, "%.0f", config.stopLossPct)}%", FallGreen)
            Tag("止盈 ${String.format(Locale.US, "%.0f", config.takeProfitPct)}%", RiseRed)
            Tag("强度 ≥${config.minConfidence}/100", AccentOrange)
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .clickable { viewModel.openAutoTrade(code) }
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("调整预算 / 止损止盈 / 查看执行日志", color = TextSecondary, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
            Text("策略设置 →", color = AccentOrange, fontSize = 10.5.sp)
        }
        if (logs.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            HLine()
            Spacer(Modifier.height(8.dp))
            logs.forEach { log ->
                Row(verticalAlignment = Alignment.Top) {
                    Text("·", color = AccentOrange, fontSize = 10.sp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "${formatShortDate(log.timestamp)}  ${log.message}",
                        color = TextTertiary,
                        fontSize = 9.sp,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}
