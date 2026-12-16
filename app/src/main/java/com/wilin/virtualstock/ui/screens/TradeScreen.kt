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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.wilin.virtualstock.data.AccountKind
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.Position
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.Stock
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatTime
import com.wilin.virtualstock.ui.components.AccountSwitch
import com.wilin.virtualstock.ui.components.EmptyState
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.SegmentedTabs
import com.wilin.virtualstock.ui.components.StockLogo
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
fun TradeScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenStock: (String) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            ScreenHeader(
                title = "交易",
                subtitle = "模拟撮合 · 港股 T+0",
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
        item { TradeAccountCard(state) }
        item {
            SegmentedTabs(
                labels = listOf("持仓 ${state.data.positions.size}", "委托 ${state.data.pendingOrders.size}", "成交 ${state.data.orders.size}"),
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
        when (tab) {
            0 -> {
                if (state.data.positions.isEmpty()) {
                    item {
                        EmptyState(
                            title = "暂无持仓",
                            subtitle = "从自选股进入详情，使用“买入”建立模拟仓位",
                            glyph = "▤"
                        )
                    }
                } else {
                    items(state.data.positions.values.toList(), key = { "pos-${it.code}" }) { position ->
                        PositionRow(
                            position = position,
                            price = state.quotes[position.code]?.price ?: position.avgCost,
                            quoteChange = state.quotes[position.code]?.changePct ?: 0.0,
                            allowManualTrade = state.data.activeAccount == AccountKind.MANUAL,
                            onClick = { onOpenStock(position.code) },
                            onBuy = { viewModel.openTicket(position.code, Side.BUY) },
                            onSell = { viewModel.openTicket(position.code, Side.SELL) }
                        )
                    }
                }
            }
            1 -> {
                if (state.data.pendingOrders.isEmpty()) {
                    item {
                        EmptyState(
                            title = "暂无未成交委托",
                            subtitle = "限价单会在行情触及限价时自动模拟成交",
                            glyph = "◷"
                        )
                    }
                } else {
                    items(state.data.pendingOrders, key = { "pending-${it.id}" }) { pending ->
                        PendingRow(
                            name = pending.name,
                            code = pending.code,
                            side = pending.side,
                            quantity = pending.quantity,
                            limitPrice = pending.limitPrice,
                            createdAt = pending.createdAt,
                            onCancel = { viewModel.cancelPending(pending.id) }
                        )
                    }
                }
            }
            else -> {
                if (state.data.orders.isEmpty()) {
                    item {
                        EmptyState(
                            title = "暂无成交记录",
                            subtitle = "每笔模拟交易都会显示手续费与订单来源",
                            glyph = "≡"
                        )
                    }
                } else {
                    items(state.data.orders, key = { "order-${it.id}" }) { order ->
                        TradeRow(order)
                    }
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
                HLine()
                Spacer(Modifier.height(12.dp))
                Text(
                    "费用按港股常见标准估算：佣金 0.03%（最低 HK$3）、印花税 0.1%、交易费 0.00565%、SFC 征费 0.0027%、AFRC 征费 0.00015%。",
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun TradeAccountCard(state: AppUiState) {
    val metrics = state.metrics
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(NightSurface)
            .border(1.dp, NightBorder, RoundedCornerShape(16.dp))
            .padding(15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AccentOrange.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Outlined.AccountBalanceWallet,
                contentDescription = null,
                tint = AccentOrange,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text("可用资金", color = TextTertiary, fontSize = 9.5.sp)
            Text(
                "HK$ " + String.format(Locale.US, "%,.2f", metrics.cash),
                color = TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Column(Modifier.weight(1f)) {
            Text("持仓市值", color = TextTertiary, fontSize = 9.5.sp)
            Text(
                "HK$ " + String.format(Locale.US, "%,.2f", metrics.marketValue),
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                String.format(Locale.US, "今日 %+,.2f", metrics.todayPnl),
                color = priceColor(metrics.todayPnl),
                fontSize = 9.5.sp
            )
            Text(
                String.format(Locale.US, "累计 %+,.2f", metrics.totalPnl),
                color = priceColor(metrics.totalPnl),
                fontSize = 9.5.sp
            )
        }
    }
}

@Composable
private fun PositionRow(
    position: Position,
    price: Double,
    quoteChange: Double,
    allowManualTrade: Boolean,
    onClick: () -> Unit,
    onBuy: () -> Unit,
    onSell: () -> Unit
) {
    val pnl = position.pnl(price)
    val pnlPct = position.pnlPct(price)
    val stock = StockCatalog.find(position.code)
        ?: Stock(position.code, position.name, "港股", 100, price, paletteIndex = 0)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StockLogo(stock, 36.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    position.name,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(6.dp))
                Text(position.code, color = TextTertiary, fontSize = 9.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "持仓 ${String.format(Locale.US, "%,d", position.quantity)} 股 · 成本 ${formatPrice(position.avgCost)}",
                color = TextTertiary,
                fontSize = 9.5.sp
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatPrice(price),
                color = priceColor(quoteChange),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                String.format(Locale.US, "%+,.2f", pnl),
                color = priceColor(pnl),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                String.format(Locale.US, "%+.2f%%", pnlPct),
                color = priceColor(pnl),
                fontSize = 9.5.sp
            )
        }
        if (allowManualTrade) {
            Spacer(Modifier.width(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                SmallTradeButton("买", RiseRed, true, onBuy)
                SmallTradeButton("卖", FallGreen, false, onSell)
            }
        } else {
            Spacer(Modifier.width(8.dp))
            Text("AI", color = Color(0xFF7C9CFF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SmallTradeButton(label: String, color: Color, filled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(40.dp)
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (filled) color.copy(alpha = 0.18f) else color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun PendingRow(
    name: String,
    code: String,
    side: Side,
    quantity: Int,
    limitPrice: Double,
    createdAt: Long,
    onCancel: () -> Unit
) {
    val color = if (side == Side.BUY) RiseRed else FallGreen
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (side == Side.BUY) "买入" else "卖出",
                    color = color,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(6.dp))
                Text(name, color = TextPrimary, fontSize = 12.sp)
                Spacer(Modifier.width(5.dp))
                Text(code, color = TextTertiary, fontSize = 9.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "限价 ${formatPrice(limitPrice)} · ${String.format(Locale.US, "%,d", quantity)} 股 · ${formatTime(createdAt)}",
                color = TextTertiary,
                fontSize = 9.5.sp
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(NightSurface2)
                .border(1.dp, NightBorder, RoundedCornerShape(7.dp))
                .clickable { onCancel() }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text("撤单", color = TextSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun TradeRow(order: TradeRecord) {
    val sideColor = if (order.side == Side.BUY) RiseRed else FallGreen
    val source = when (order.source) {
        OrderSource.MANUAL -> "手动"
        OrderSource.AI -> "AI"
        OrderSource.AUTO -> "自动"
        OrderSource.STOP_LOSS -> "止损"
        OrderSource.TAKE_PROFIT -> "止盈"
        OrderSource.LIMIT -> "限价"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (order.side == Side.BUY) RiseRedSoft else FallGreenSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (order.side == Side.BUY) "买" else "卖",
                color = sideColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(order.name, color = TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(5.dp))
                Text(order.code, color = TextTertiary, fontSize = 9.sp)
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(NightSurface2)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(source, color = TextTertiary, fontSize = 8.sp)
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                "${formatTime(order.timestamp)} · ${String.format(Locale.US, "%,d", order.quantity)} 股 @${formatPrice(order.price)} · 费 ${String.format(Locale.US, "%.2f", order.fee)}",
                color = TextTertiary,
                fontSize = 9.sp
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                String.format(Locale.US, "%+,.2f", order.net),
                color = if (order.net >= 0) RiseRed else FallGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                "成交额 ${String.format(Locale.US, "%,.0f", order.gross)}",
                color = TextTertiary,
                fontSize = 8.5.sp
            )
        }
    }
}
