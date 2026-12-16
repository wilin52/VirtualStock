package com.wilin.virtualstock.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.OrderTicket
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.TradingEngine
import com.wilin.virtualstock.data.formatPrice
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
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderTicketSheet(
    state: AppUiState,
    viewModel: AppViewModel,
    ticket: OrderTicket
) {
    val quote = state.quotes[ticket.code]
    val position = state.data.positions[ticket.code]
    val lot = quote?.lotSize?.coerceAtLeast(1) ?: 100
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var side by remember(ticket.code) { mutableStateOf(ticket.side) }
    var isLimit by remember(ticket.code) { mutableStateOf(false) }
    var priceText by remember(ticket.code) {
        mutableStateOf(quote?.price?.let { String.format(Locale.US, "%.3f", it) } ?: "")
    }
    var quantityText by remember(ticket.code) { mutableStateOf(lot.toString()) }
    var error by remember(ticket.code) { mutableStateOf<String?>(null) }

    val quantity = quantityText.filter { it.isDigit() }.toIntOrNull() ?: 0
    val limitPrice = priceText.toDoubleOrNull() ?: 0.0
    val effectivePrice = if (isLimit) limitPrice else (quote?.price ?: 0.0)
    val gross = effectivePrice * quantity
    val fees = TradingEngine.fees(gross, side)
    val available = if (side == Side.BUY) state.data.cash else (position?.quantity ?: 0).toDouble()
    val maxBuyQty = quote?.let { TradingEngine.quantityForBudget(state.data.cash * 0.995, it.price, lot) } ?: 0

    LaunchedEffect(lot) {
        if (quantityText.toIntOrNull() == null || quantityText.toIntOrNull()!! < lot) {
            quantityText = lot.toString()
        }
    }
    LaunchedEffect(quote?.price) {
        if (priceText.isBlank() && quote != null) {
            priceText = String.format(Locale.US, "%.3f", quote.price)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.closeTicket() },
        sheetState = sheetState,
        containerColor = NightSurface,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 12.dp)
        ) {
            Box(
                Modifier
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(NightBorder)
                    .align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        quote?.name ?: ticket.code,
                        color = TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "人工账户 · ${ticket.code} · 每手 $lot 股",
                        color = TextTertiary,
                        fontSize = 9.5.sp
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        quote?.let { formatPrice(it.price) } ?: "--",
                        color = quote?.let { priceColor(it.change) } ?: TextSecondary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        quote?.let { String.format(Locale.US, "%+.2f%%", it.changePct) } ?: "",
                        color = quote?.let { priceColor(it.changePct) } ?: TextTertiary,
                        fontSize = 9.5.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(NightSurface2)
                    .padding(3.dp)
            ) {
                SideButton("买入", side == Side.BUY, RiseRed, Modifier.weight(1f)) {
                    side = Side.BUY
                    error = null
                }
                SideButton("卖出", side == Side.SELL, FallGreen, Modifier.weight(1f)) {
                    side = Side.SELL
                    error = null
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TypeChip("市价", !isLimit) { isLimit = false }
                TypeChip("限价", isLimit) { isLimit = true }
                Spacer(Modifier.weight(1f))
                Text(
                    if (side == Side.BUY) "可用 HK$ ${String.format(Locale.US, "%,.2f", available)}"
                    else "可卖 ${String.format(Locale.US, "%,d", position?.quantity ?: 0)} 股",
                    color = TextTertiary,
                    fontSize = 9.5.sp
                )
            }
            if (isLimit) {
                Spacer(Modifier.height(10.dp))
                InputRow(
                    label = "限价",
                    value = priceText,
                    suffix = "",
                    onChange = {
                        priceText = it.filter { c -> c.isDigit() || c == '.' }.take(8)
                        error = null
                    },
                    keyboardType = KeyboardType.Decimal
                )
            }
            Spacer(Modifier.height(10.dp))
            InputRow(
                label = "数量",
                value = quantityText,
                suffix = "股",
                onChange = {
                    quantityText = it.filter { c -> c.isDigit() }.take(9)
                    error = null
                },
                keyboardType = KeyboardType.Number,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StepButton("−") {
                            quantityText = max(lot, quantity - lot).toString()
                        }
                        StepButton("+") {
                            quantityText = (quantity + lot).toString()
                        }
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                if (side == Side.BUY) {
                    QuickChip("1手") { quantityText = lot.toString() }
                    QuickChip("2手") { quantityText = (lot * 2).toString() }
                    QuickChip("最大") { quantityText = maxBuyQty.toString() }
                } else {
                    QuickChip("1/4") { quantityText = ((position?.quantity ?: 0) / 4 / lot * lot).toString() }
                    QuickChip("1/2") { quantityText = ((position?.quantity ?: 0) / 2 / lot * lot).toString() }
                    QuickChip("全部") { quantityText = (position?.quantity ?: 0).toString() }
                }
            }
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(NightSurface2)
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                FeeLine("成交金额", String.format(Locale.US, "HK$ %,.2f", gross))
                FeeLine("佣金（0.03%，最低3）", String.format(Locale.US, "%.2f", fees.commission))
                FeeLine("印花税（0.1%）", String.format(Locale.US, "%.2f", fees.stampDuty))
                FeeLine("交易费 / SFC / AFRC", String.format(Locale.US, "%.2f", fees.tradingFee + fees.sfcLevy + fees.afrcLevy))
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(0.5.dp).background(NightBorder))
                Spacer(Modifier.height(4.dp))
                FeeLine(
                    if (side == Side.BUY) "预计支出" else "预计收入",
                    String.format(Locale.US, "HK$ %,.2f", if (side == Side.BUY) gross + fees.total else gross - fees.total),
                    AccentOrange
                )
            }
            if (error != null) {
                Spacer(Modifier.height(6.dp))
                Text(error!!, color = RiseRed, fontSize = 10.5.sp)
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (side == Side.BUY) RiseRed else FallGreen)
                    .clickable {
                        if (quantity <= 0) {
                            error = "请输入有效数量"
                        } else if (quantity % lot != 0) {
                            error = "港股按每手 $lot 股交易，请调整数量"
                        } else if (quantity > 0 && effectivePrice <= 0) {
                            error = "请输入有效价格"
                        } else if (side == Side.BUY && gross + fees.total > state.data.cash + 0.01) {
                            error = "可用资金不足"
                        } else if (side == Side.SELL && quantity > (position?.quantity ?: 0)) {
                            error = "可卖数量不足"
                        } else {
                            viewModel.submitOrder(side, quantity, limitPrice, isLimit)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${if (side == Side.BUY) "买入" else "卖出"} ${quote?.name ?: ticket.code}",
                    color = Color(0xFF1B1207),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "模拟成交，不进入真实市场。市价单按最新快照即时撮合；限价单在价格触及时成交。",
                color = TextTertiary,
                fontSize = 8.5.sp,
                lineHeight = 12.sp
            )
        }
    }
}

@Composable
private fun SideButton(
    label: String,
    selected: Boolean,
    color: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) color.copy(alpha = 0.18f) else Color.Transparent)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) color else TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun TypeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) AccentOrange.copy(alpha = 0.14f) else NightSurface2)
            .border(
                1.dp,
                if (selected) AccentOrange.copy(alpha = 0.4f) else NightBorder,
                RoundedCornerShape(7.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            color = if (selected) AccentOrange else TextSecondary,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun InputRow(
    label: String,
    value: String,
    suffix: String,
    onChange: (String) -> Unit,
    keyboardType: KeyboardType,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(NightSurface2)
            .border(1.dp, NightBorder, RoundedCornerShape(9.dp))
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextTertiary, fontSize = 10.5.sp, modifier = Modifier.width(36.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.weight(1f)
        )
        if (suffix.isNotEmpty()) {
            Text(suffix, color = TextTertiary, fontSize = 10.5.sp)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(NightSurface)
            .border(1.dp, NightBorder, RoundedCornerShape(6.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = TextSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(NightSurface2)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(label, color = TextSecondary, fontSize = 9.5.sp)
    }
}

@Composable
private fun FeeLine(label: String, value: String, valueColor: Color = TextSecondary) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextTertiary, fontSize = 9.5.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontSize = 10.sp)
    }
}
