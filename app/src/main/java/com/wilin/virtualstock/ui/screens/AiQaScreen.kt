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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.ai.QaOptimizationPlan
import com.wilin.virtualstock.ai.QaOptimizer
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.QaMessage
import com.wilin.virtualstock.data.QaMode
import com.wilin.virtualstock.data.QaRole
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatShortDate
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.SegmentedTabs
import com.wilin.virtualstock.ui.components.VCard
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
fun AiQaScreen(state: AppUiState, viewModel: AppViewModel) {
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    val focusOrder = remember(state.data.aiBook.orders.size, state.data.manualBook.orders.size, state.qaFocusTradeId) {
        state.qaFocusTradeId.takeIf { it.isNotBlank() }?.let { id ->
            state.data.aiBook.orders.firstOrNull { it.id == id }
                ?: state.data.manualBook.orders.firstOrNull { it.id == id }
        }
    }
    val focusLabel = focusOrder?.let {
        "${it.name} ${it.code} · ${formatShortDate(it.timestamp)} " +
            "${if (it.side == Side.BUY) "买入" else "卖出"} ${String.format(Locale.US, "%,d", it.quantity)} 股 @${formatPrice(it.price)}"
    } ?: state.qaFocusCode?.let { code ->
        "当前关注：${StockCatalog.find(code)?.name ?: code} $code"
    }
    val suggestions = remember(
        state.data.aiBook.orders.size,
        state.data.aiBook.orders.firstOrNull()?.id,
        state.qaFocusTradeId,
        state.qaFocusCode
    ) {
        qaSuggestions(state, focusOrder)
    }
    val onlineReady = state.data.aiSettings.configured
    val canSend = input.isNotBlank() && !state.qaLoading

    fun send() {
        if (!canSend) return
        val question = input.trim()
        input = ""
        viewModel.askQa(question)
    }

    LaunchedEffect(state.qaMessages.size, state.qaLoading, state.qaProposal) {
        val extra = (if (state.qaLoading) 1 else 0) + (if (state.qaProposal != null) 1 else 0)
        val target = state.qaMessages.lastIndex + extra
        if (target >= 0) listState.animateScrollToItem(target)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NightBg)
            .imePadding()
    ) {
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
            Column(Modifier.weight(1f)) {
                Text("交易问答", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("解释模拟盘每一笔买入、卖出和复盘", color = TextTertiary, fontSize = 9.5.sp)
            }
            Text(
                "清空",
                color = TextSecondary,
                fontSize = 10.5.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewModel.clearQa() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }

        Column(Modifier.padding(horizontal = 16.dp)) {
            SegmentedTabs(
                labels = listOf("本地模型", "在线模型"),
                selectedIndex = if (state.qaMode == QaMode.LOCAL) 0 else 1,
                onSelect = { index ->
                    viewModel.setQaMode(if (index == 0) QaMode.LOCAL else QaMode.ONLINE)
                }
            )
            Spacer(Modifier.height(6.dp))
            val modeNote = when {
                state.qaMode == QaMode.ONLINE && onlineReady ->
                    "在线：问题和相关订单/复盘上下文会发送到已配置接口，可能产生服务商费用。"
                state.qaMode == QaMode.ONLINE ->
                    "在线模型未配置，请在 AI 投研页右上角配置后再切换。"
                onlineReady -> "本地：不调用外部接口；也可以切换到已配置的在线模型。"
                else -> "本地：不调用外部接口。在线模型尚未配置（AI 投研页右上角）。"
            }
            Text(modeNote, color = TextTertiary, fontSize = 8.5.sp, lineHeight = 13.sp)
            if (focusLabel != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(NightSurface2)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("当前聚焦", color = AccentOrange, fontSize = 8.5.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(focusLabel, color = TextSecondary, fontSize = 9.sp, maxLines = 1)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.qaMessages, key = { it.id }) { message ->
                QaMessageBubble(message)
            }
            if (state.qaLoading) {
                item { QaTypingBubble(state.qaMode) }
            }
            if (state.qaError != null) {
                item {
                    Text(state.qaError, color = AccentOrange, fontSize = 9.5.sp)
                }
            }
            state.qaProposal?.let { plan ->
                item {
                    QaProposalCard(
                        plan = plan,
                        onApply = { viewModel.applyQaProposal() },
                        onDismiss = viewModel::dismissQaProposal
                    )
                }
            }
        }

        if (!state.qaLoading && suggestions.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(suggestions) { suggestion ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(NightSurface)
                            .border(1.dp, NightBorder, RoundedCornerShape(50))
                            .clickable { viewModel.askQa(suggestion) }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                    ) {
                        Text(suggestion, color = TextSecondary, fontSize = 9.5.sp)
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(NightSurface)
                .border(width = 0.5.dp, color = NightBorder)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NightSurface2)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                if (input.isBlank()) {
                    Text(
                        "问：为什么买入、为什么卖出、现在盈亏？",
                        color = TextTertiary,
                        fontSize = 11.5.sp
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    singleLine = false,
                    maxLines = 4,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 12.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (canSend) AccentOrange else NightSurface2)
                    .clickable(enabled = canSend) { send() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "发送",
                    color = if (canSend) Color(0xFF1B1207) else TextTertiary,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun QaMessageBubble(message: QaMessage) {
    if (message.role == QaRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp))
                    .background(AccentOrange)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(message.text, color = Color(0xFF1B1207), fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    } else {
        VCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("复盘助手", color = TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(6.dp))
                Pill(
                    text = message.mode?.label?.let { "${it}模型" } ?: "本地模型",
                    color = if (message.mode == QaMode.ONLINE) AccentOrange else TextTertiary
                )
            }
            if (message.dataNote.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    "线上查询：${message.dataNote}",
                    color = TextTertiary,
                    fontSize = 8.5.sp,
                    lineHeight = 12.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                message.text,
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun QaTypingBubble(mode: QaMode) {
    VCard(
        modifier = Modifier.fillMaxWidth(),
        padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("复盘助手", color = TextPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Pill(if (mode == QaMode.ONLINE) "在线模型" else "本地模型", if (mode == QaMode.ONLINE) AccentOrange else TextTertiary)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (mode == QaMode.ONLINE) "正在查询线上行情/新闻并整理上下文…" else "正在整理订单和复盘上下文…",
            color = TextTertiary,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun QaProposalCard(
    plan: QaOptimizationPlan,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    VCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("优化建议", color = AccentOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Pill(plan.source.label.let { "${it}优化" }, AccentOrange)
            Spacer(Modifier.weight(1f))
            Text("需确认", color = TextTertiary, fontSize = 8.5.sp)
        }
        Spacer(Modifier.height(7.dp))
        plan.changes.forEach { change ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(
                    "${change.name} ${change.code}",
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                QaOptimizer.changeDescriptions(change).forEach { description ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = AccentOrange, fontSize = 10.sp)
                        Spacer(Modifier.width(5.dp))
                        Text(description, color = TextSecondary, fontSize = 9.5.sp, lineHeight = 14.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            "只调整 AI 自动账户的模拟策略参数；应用后从下一次自动评估开始生效，不会立即下单。",
            color = TextTertiary,
            fontSize = 8.5.sp,
            lineHeight = 13.sp
        )
        Spacer(Modifier.height(9.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AccentOrange)
                    .clickable { onApply() }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("应用到自动策略", color = Color(0xFF1B1207), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(NightSurface2)
                    .border(1.dp, NightBorder, RoundedCornerShape(10.dp))
                    .clickable { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("暂不应用", color = TextSecondary, fontSize = 11.sp)
            }
        }
    }
}

private fun qaSuggestions(state: AppUiState, focusOrder: TradeRecord?): List<String> {
    val list = mutableListOf<String>()
    if (focusOrder != null) {
        if (focusOrder.side == Side.SELL) list += "为什么这笔卖出？" else list += "为什么这笔买入？"
        list += "这笔现在盈亏怎么样？"
        list += "什么条件下会卖出？"
        list += "帮我优化自动策略"
        return list
    }
    val autoSources = setOf(OrderSource.AUTO, OrderSource.STOP_LOSS, OrderSource.TAKE_PROFIT)
    val lastBuy = state.data.aiBook.orders
        .filter { it.side == Side.BUY && it.source in autoSources }
        .sortedByDescending { it.timestamp }
        .firstOrNull()
    val hasSell = state.data.aiBook.orders.any { it.side == Side.SELL && it.source in autoSources }
    if (lastBuy != null) list += "为什么买入${shortName(lastBuy.name)}？" else list += "AI 什么条件下买入？"
    list += if (hasSell) "为什么卖出？" else "为什么还没有卖出？"
    list += "今天 AI 收益怎么看？"
    list += "帮我优化自动策略"
    list += "模型是怎么打分的？"
    return list.distinct().take(5)
}

private fun shortName(name: String): String =
    name.substringBefore("-")
        .removeSuffix("集团")
        .removeSuffix("控股")
        .removeSuffix("股份")
        .removeSuffix("银行")
        .removeSuffix("保险")
        .removeSuffix("生物")
        .removeSuffix("科技")
        .removeSuffix("能源")
        .removeSuffix("置地")
        .removeSuffix("地产")
        .ifEmpty { name }
