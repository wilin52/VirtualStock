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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.AutoTradeConfig
import com.wilin.virtualstock.data.MarketClock
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatShortDate
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.StockLogo
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.RiseRed
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AutoTradeScreen(state: AppUiState, viewModel: AppViewModel, code: String) {
    val config = viewModel.autoConfigFor(code)
    val aiSettings = state.data.aiSettings
    val risk = state.data.autoRisk
    var draft by remember(code) { mutableStateOf(config) }
    val quote = state.quotes[code]
    val stock = StockCatalog.find(code) ?: quote?.let { StockCatalog.stockFromQuote(it) }
    val logs = state.data.autoLogs.filter { it.code == code }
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
                Text("AI 自动交易", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("AI 自动账户 · 前台自动盯盘", color = TextTertiary, fontSize = 9.5.sp)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (stock != null) StockLogo(stock, 42.dp)
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                quote?.name ?: stock?.name ?: code,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text("$code · ${stock?.sector ?: "港股"}", color = TextTertiary, fontSize = 9.5.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                quote?.let { formatPrice(it.price) } ?: "--",
                                color = quote?.let { priceColor(it.change) } ?: TextSecondary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            quote?.let {
                                Text(
                                    String.format(Locale.US, "%+.2f%%", it.changePct),
                                    color = priceColor(it.changePct),
                                    fontSize = 9.5.sp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(11.dp))
                    HLine()
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("当前状态", color = TextTertiary, fontSize = 9.sp)
                            Text(
                                if (config.enabled) "运行中 · 等待信号" else "已暂停",
                                color = if (config.enabled) FallGreen else TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Pill(
                            "SFC 淡仓 + 分时买卖",
                            Color(0xFF7C9CFF)
                        )
                    }
                }
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("启用自动策略", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "开启后约每 4–8 秒使用最新快照评估；休市时按最新价演练。",
                                color = TextTertiary,
                                fontSize = 9.5.sp,
                                lineHeight = 14.sp
                            )
                        }
                        Switch(
                            checked = config.enabled,
                            onCheckedChange = {
                                val next = config.copy(enabled = it)
                                draft = next
                                viewModel.updateAutoConfig(next)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF1B1207),
                                checkedTrackColor = AccentOrange,
                                uncheckedThumbColor = TextTertiary,
                                uncheckedTrackColor = NightSurface2
                            )
                        )
                    }
                }
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("自动买卖使用在线模型", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (aiSettings.autoUseOnline && aiSettings.configured) {
                                    "全局开启：所有已启用自动策略使用在线评分；约15分钟刷新，额外消耗Token"
                                } else {
                                    "全局关闭：使用本地量化引擎评分"
                                },
                                color = TextTertiary,
                                fontSize = 9.sp,
                                lineHeight = 13.sp
                            )
                        }
                        Switch(
                            checked = aiSettings.autoUseOnline && aiSettings.configured,
                            onCheckedChange = { viewModel.setAutoUseOnline(it) },
                            enabled = aiSettings.configured,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF1B1207),
                                checkedTrackColor = AccentOrange,
                                uncheckedThumbColor = TextTertiary,
                                uncheckedTrackColor = NightSurface2
                            )
                        )
                    }
                    if (!aiSettings.configured) {
                        Spacer(Modifier.height(7.dp))
                        Text(
                            "需要先在 AI 模型设置中启用在线模型并填写 API Key。",
                            color = TextTertiary,
                            fontSize = 8.5.sp
                        )
                    }
                }
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text("账户级自动交易风控", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "对所有已启用自动策略生效；只限制新开仓，不影响止损/止盈/信号卖出。",
                        color = TextTertiary,
                        fontSize = 8.5.sp,
                        lineHeight = 12.sp
                    )
                    ConfigSlider(
                        label = "最大同时持仓数",
                        value = "${risk.maxPositions} 只",
                        sliderValue = risk.maxPositions.toFloat(),
                        range = 1f..10f,
                        onChange = {
                            viewModel.updateAutoRisk(risk.copy(maxPositions = it.roundToInt()))
                        }
                    )
                    ConfigSlider(
                        label = "当日亏损熔断",
                        value = if (risk.dailyLossLimitPct <= 0) "关闭" else String.format(Locale.US, "%.1f%%", risk.dailyLossLimitPct),
                        sliderValue = risk.dailyLossLimitPct.toFloat(),
                        range = 0f..10f,
                        onChange = {
                            viewModel.updateAutoRisk(risk.copy(dailyLossLimitPct = (it * 2f).roundToInt() / 2.0))
                        }
                    )
                    ConfigSlider(
                        label = "连续止损暂停",
                        value = if (risk.pauseAfterStops <= 0) "关闭" else "${risk.pauseAfterStops} 次",
                        sliderValue = risk.pauseAfterStops.toFloat(),
                        range = 0f..5f,
                        onChange = {
                            viewModel.updateAutoRisk(risk.copy(pauseAfterStops = it.roundToInt()))
                        }
                    )
                }
            }
            item {
                Text(
                    "风控参数",
                    color = TextTertiary,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 5.dp)
                )
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                ) {
                    ConfigSlider(
                        label = "单次预算上限",
                        value = String.format(Locale.US, "HK$ %,.0f", draft.budgetHkd),
                        sliderValue = draft.budgetHkd.toFloat(),
                        range = 20_000f..1_000_000f,
                        onChange = {
                            draft = draft.copy(budgetHkd = (it / 1000f).roundToInt() * 1000.0)
                        }
                    )
                    ConfigSlider(
                        label = "止损线",
                        value = String.format(Locale.US, "%.0f%%", draft.stopLossPct),
                        sliderValue = draft.stopLossPct.toFloat(),
                        range = 2f..20f,
                        onChange = {
                            draft = draft.copy(stopLossPct = ((it * 2f).roundToInt() / 2f).toDouble())
                        }
                    )
                    ConfigSlider(
                        label = "止盈线",
                        value = String.format(Locale.US, "%.0f%%", draft.takeProfitPct),
                        sliderValue = draft.takeProfitPct.toFloat(),
                        range = 5f..50f,
                        onChange = {
                            draft = draft.copy(takeProfitPct = ((it * 2f).roundToInt() / 2f).toDouble())
                        }
                    )
                    ConfigSlider(
                        label = "最低信号强度",
                        value = "${draft.minConfidence}/100",
                        sliderValue = draft.minConfidence.toFloat(),
                        range = 50f..90f,
                        onChange = {
                            draft = draft.copy(minConfidence = it.roundToInt())
                        }
                    )
                    ConfigSlider(
                        label = "最少同向因子",
                        value = if (draft.minConfirmingFactors == 0) "不额外要求" else "${draft.minConfirmingFactors} 个",
                        sliderValue = draft.minConfirmingFactors.toFloat(),
                        range = 0f..4f,
                        onChange = {
                            draft = draft.copy(minConfirmingFactors = it.roundToInt())
                        }
                    )
                    ConfigSlider(
                        label = "每日最多自动成交",
                        value = "${draft.maxTradesPerDay} 次",
                        sliderValue = draft.maxTradesPerDay.toFloat(),
                        range = 1f..10f,
                        onChange = {
                            draft = draft.copy(maxTradesPerDay = it.roundToInt())
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("休市演练", color = TextPrimary, fontSize = 11.5.sp)
                            Text("非交易时段仍按最新快照模拟成交", color = TextTertiary, fontSize = 9.sp)
                        }
                        Switch(
                            checked = draft.allowOffHours,
                            onCheckedChange = { draft = draft.copy(allowOffHours = it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF1B1207),
                                checkedTrackColor = AccentOrange,
                                uncheckedThumbColor = TextTertiary,
                                uncheckedTrackColor = NightSurface2
                            )
                        )
                    }
                }
            }
            item {
                VCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("执行规则", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(7.dp))
                    Rule("无持仓且 AI 信号为「偏多」、信号强度与同向因子数均达到阈值时，按预算分批买入（同向因子设为 0 表示不额外限制）。")
                    Rule("持仓后触发止损或止盈时，优先全部卖出。")
                    Rule("AI 转为「偏空」，信号强度与同向因子数均达到阈值时，模拟卖出。")
                    Rule("同一股票两次自动成交至少间隔 2 分钟，每日最多 ${draft.maxTradesPerDay} 次。")
                    Rule("使用 SFC 每周淡仓、前一交易日宏观与当天盘口快照；数据过期会自动刷新。")
                    Rule("在线模型自动评分按股票缓存约 15 分钟；订单日志会记录实际使用的是本地还是在线模型。")
                }
            }
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("最近执行", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (state.autoLastDataAt > 0) "数据 ${formatShortDate(state.autoLastDataAt)}" else "等待数据",
                        color = TextTertiary,
                        fontSize = 8.5.sp
                    )
                }
            }
            if (logs.isEmpty()) {
                item {
                    Text(
                        "暂无自动执行记录。启用策略并等待信号，或查看 AI 研判后再决定。",
                        color = TextTertiary,
                        fontSize = 10.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                }
            } else {
                items(logs.take(12), key = { it.id }) { log ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when (log.action) {
                                        "BUY" -> RiseRed
                                        "SELL", "STOP", "TAKE" -> FallGreen
                                        "ERROR" -> RiseRed
                                        else -> AccentOrange
                                    }
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(log.message, color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp)
                            if (log.reason.isNotBlank()) {
                                Text(
                                    "原因：${log.reason}",
                                    color = TextTertiary,
                                    fontSize = 9.sp,
                                    lineHeight = 13.sp
                                )
                            }
                            if (log.model.isNotBlank() && log.action in setOf("BUY", "SELL", "STOP", "TAKE")) {
                                Text(
                                    "模型：${log.model}",
                                    color = TextTertiary,
                                    fontSize = 9.sp,
                                    lineHeight = 13.sp
                                )
                            }
                            Text(formatShortDate(log.timestamp), color = TextTertiary, fontSize = 8.5.sp)
                        }
                    }
                }
            }
            item {
                Text(
                    "自动交易只在本机模拟账户内执行，应用退到后台、锁屏或进程被杀后会停止轮询。策略可能因数据延迟、网络错误或模型误判产生亏损。",
                    color = TextTertiary,
                    fontSize = 9.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(NightSurface)
                .border(width = 0.5.dp, color = NightBorder)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(AccentOrange)
                    .clickable {
                        viewModel.updateAutoConfig(draft)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "保存策略参数",
                    color = Color(0xFF1B1207),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ConfigSlider(
    label: String,
    value: String,
    sliderValue: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(Modifier.padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextSecondary, fontSize = 10.5.sp, modifier = Modifier.weight(1f))
            Text(value, color = AccentOrange, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = sliderValue.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AccentOrange,
                activeTrackColor = AccentOrange,
                inactiveTrackColor = NightBorder
            )
        )
    }
}

@Composable
private fun Rule(text: String) {
    Row(Modifier.padding(bottom = 5.dp), verticalAlignment = Alignment.Top) {
        Text("•", color = AccentOrange, fontSize = 11.sp)
        Spacer(Modifier.width(6.dp))
        Text(text, color = TextTertiary, fontSize = 9.5.sp, lineHeight = 14.sp)
    }
}
