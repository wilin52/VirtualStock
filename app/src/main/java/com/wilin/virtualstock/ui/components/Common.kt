package com.wilin.virtualstock.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.data.Stock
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

val StockPalette = listOf(
    Color(0xFF8A5CF6), Color(0xFF2E8BFF), Color(0xFFFF9F43), Color(0xFFFFD93D),
    Color(0xFF1FC47C), Color(0xFFEF5DA8), Color(0xFF5B9CFF), Color(0xFF8E7CFF),
    Color(0xFF37C6D8), Color(0xFFF05A5A), Color(0xFF7ED957), Color(0xFFB37FEB)
)

fun priceColor(change: Double): Color = if (change >= 0) RiseRed else FallGreen

fun stockColor(paletteIndex: Int): Color = StockPalette[abs(paletteIndex) % StockPalette.size]

@Composable
fun VCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(14.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(NightSurface)
            .border(1.dp, NightBorder, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun GradientCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF241A0F), Color(0xFF16130F), NightSurface)
                )
            )
            .border(1.dp, Color(0xFF4A3520), shape)
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun StockLogo(stock: Stock, size: Dp = 38.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3.2f))
            .background(stockColor(stock.paletteIndex).copy(alpha = 0.18f))
            .border(1.dp, stockColor(stock.paletteIndex).copy(alpha = 0.35f), RoundedCornerShape(size / 3.2f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stock.name.take(1),
            color = stockColor(stock.paletteIndex),
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.38f).sp
        )
    }
}

@Composable
fun ChangeText(
    changePct: Double,
    modifier: Modifier = Modifier,
    fontSize: Int = 12,
    showArrow: Boolean = false
) {
    val color = priceColor(changePct)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showArrow) {
            Text(
                text = if (changePct >= 0) " ▲" else " ▼",
                color = color,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text = String.format("%+.2f%%", changePct),
            color = color,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun Pill(
    text: String,
    color: Color = AccentOrange,
    modifier: Modifier = Modifier,
    filled: Boolean = false
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (filled) color.copy(alpha = 0.18f) else color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.28f), shape)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text, color = color, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun RiseFallPill(changePct: Double, modifier: Modifier = Modifier) {
    val color = priceColor(changePct)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (changePct >= 0) RiseRedSoft else FallGreenSoft)
            .padding(horizontal = 7.dp, vertical = 4.dp)
    ) {
        Text(
            text = String.format("%+.2f%%", changePct),
            color = color,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (action != null) {
            Text(
                action,
                color = AccentOrange,
                fontSize = 12.sp,
                modifier = Modifier.clickable(enabled = onAction != null) { onAction?.invoke() }
            )
        }
    }
}

@Composable
fun HLine(color: Color = NightBorder, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun LabelValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary,
    fontSize: Int = 12
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = (fontSize - 1).sp)
        Spacer(Modifier.width(5.dp))
        Text(
            value,
            color = valueColor,
            fontSize = fontSize.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun QuoteCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary
) {
    Column(modifier = modifier) {
        Text(label, color = TextTertiary, fontSize = 10.5.sp)
        Spacer(Modifier.height(2.dp))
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
fun EmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    glyph: String = "◎"
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(glyph, color = TextTertiary, fontSize = 30.sp)
        Spacer(Modifier.height(10.dp))
        Text(title, color = TextSecondary, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = TextTertiary, fontSize = 11.5.sp)
    }
}

@Composable
fun LoadingBlock(text: String = "加载中…", modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            color = AccentOrange,
            strokeWidth = 2.dp
        )
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextSecondary, fontSize = 12.sp)
    }
}

@Composable
fun Sparkline(
    values: List<Double>,
    change: Double,
    modifier: Modifier = Modifier
) {
    val color = priceColor(change)
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        if (values.size < 2) {
            drawLine(
                color = color.copy(alpha = 0.35f),
                start = Offset(0f, size.height / 2),
                end = Offset(size.width, size.height / 2),
                strokeWidth = 1.5f
            )
            return@Canvas
        }
        val minValue = values.min()
        val maxValue = values.max()
        val range = max(maxValue - minValue, 0.0001)
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = index * step
            val y = size.height - ((value - minValue) / range * (size.height * 0.78f) + size.height * 0.11f).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(
            fill,
            brush = Brush.verticalGradient(
                listOf(color.copy(alpha = 0.24f), color.copy(alpha = 0f)),
                endY = size.height
            )
        )
        drawPath(
            path,
            color = color,
            style = Stroke(width = 1.8f, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun Dot(color: Color, size: Dp = 6.dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun SegmentedTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = AccentOrange
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NightSurface2)
            .padding(3.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) selectedColor.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelect(index) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (selected) selectedColor else TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
fun MetricCard(
    label: String,
    value: String,
    sub: String? = null,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(NightSurface2)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(label, color = TextTertiary, fontSize = 10.5.sp)
        Spacer(Modifier.height(5.dp))
        Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        if (sub != null) {
            Spacer(Modifier.height(2.dp))
            Text(sub, color = TextSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
fun Tag(text: String, color: Color = TextSecondary) {
    Surface(
        color = color.copy(alpha = 0.1f),
        shape = RoundedCornerShape(5.dp)
    ) {
        Text(
            text,
            color = color,
            fontSize = 9.5.sp,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

fun clampScore(score: Double): Float = ((score + 1.0) / 2.0).coerceIn(0.0, 1.0).toFloat()

fun formatSigned(value: Double, digits: Int = 2): String =
    String.format("%+." + digits + "f", value)

fun safeDiv(a: Double, b: Double): Double = if (b == 0.0) 0.0 else a / b

fun minPositive(values: List<Double>): Double = values.filter { it > 0 }.minOrNull() ?: 0.0

fun formatVolume(volume: Long): String = when {
    volume >= 100_000_000 -> String.format("%.2f亿", volume / 100_000_000.0)
    volume >= 10_000 -> String.format("%.1f万", volume / 10_000.0)
    else -> volume.toString()
}

fun formatBigMoney(value: Double): String = when {
    value >= 100_000_000 -> String.format("%.2f亿", value / 100_000_000.0)
    value >= 10_000 -> String.format("%.2f万", value / 10_000.0)
    else -> String.format("%.2f", value)
}

fun normalizePoints(values: List<Double>): List<Double> {
    if (values.size < 2) return values
    val min = values.min()
    val max = values.max()
    if (max - min < 0.0001) return values.map { 0.5 }
    return values.map { (it - min) / (max - min) }
}

@Composable
fun AccountSwitch(
    selected: com.wilin.virtualstock.data.AccountKind,
    onSelect: (com.wilin.virtualstock.data.AccountKind) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(NightSurface2)
            .padding(4.dp)
    ) {
        com.wilin.virtualstock.data.AccountKind.entries.forEach { kind ->
            val active = kind == selected
            val color = if (kind == com.wilin.virtualstock.data.AccountKind.AI) Color(0xFF7C9CFF) else AccentOrange
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) color.copy(alpha = 0.15f) else Color.Transparent)
                    .clickable { onSelect(kind) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (active) color else TextTertiary)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    kind.label,
                    color = if (active) color else TextSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}
