package com.wilin.virtualstock.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Typeface
import com.wilin.virtualstock.data.Candle
import com.wilin.virtualstock.data.PricePoint
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.TradeAccount
import com.wilin.virtualstock.data.TradePointSummary
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.tradePointSummariesByAccount
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.InfoBlue
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.RiseRed
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun minuteOfDay(time: String): Int {
    val parts = time.split(":")
    if (parts.size < 2) return 570
    val h = parts[0].toIntOrNull() ?: 9
    val m = parts[1].toIntOrNull() ?: 30
    return h * 60 + m
}

private fun sessionFraction(time: String): Float {
    val minutes = minuteOfDay(time)
    val start = 570
    val end = 960
    return ((minutes - start).toFloat() / (end - start)).coerceIn(0f, 1f)
}

private val chartZone: TimeZone = TimeZone.getTimeZone("Asia/Hong_Kong")

/** Date key in the Hong Kong trading time zone, formatted yyyy-MM-dd. */
fun hkDateKey(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = chartZone }.format(Date(timestamp))

/** Derive the trading date from a Tencent quote timestamp, with a local fallback. */
fun quoteSessionDate(raw: String, fallbackMillis: Long = System.currentTimeMillis()): String {
    val match = Regex("""(\d{4})[/-](\d{1,2})[/-](\d{1,2})""").find(raw)
    return if (match != null) {
        String.format(
            Locale.US,
            "%04d-%02d-%02d",
            match.groupValues[1].toInt(),
            match.groupValues[2].toInt(),
            match.groupValues[3].toInt()
        )
    } else {
        hkDateKey(fallbackMillis)
    }
}

private fun minuteOfDayForTimestamp(timestamp: Long): Int {
    val calendar = Calendar.getInstance(chartZone).apply { timeInMillis = timestamp }
    return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
}

private fun sessionFractionForTimestamp(timestamp: Long): Float {
    val minutes = minuteOfDayForTimestamp(timestamp)
    return ((minutes - 570).toFloat() / (960 - 570)).coerceIn(0f, 1f)
}

/**
 * A single pointer handler for tap + horizontal drag. The selected chart point
 * follows the finger while the gesture is horizontal; a vertical gesture is
 * left to the parent scroll container.
 */
private suspend fun PointerInputScope.observeChartScrub(onX: (Float) -> Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var totalX = 0f
        var totalY = 0f
        var horizontal = false
        var vertical = false
        var tapPosition = down.position.x
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            tapPosition = change.position.x
            if (!change.pressed) {
                // A plain tap selects on release; a vertical page scroll leaves
                // the chart untouched.
                if (!horizontal && !vertical) onX(tapPosition)
                break
            }
            totalX += change.position.x - change.previousPosition.x
            totalY += change.position.y - change.previousPosition.y
            if (!horizontal && !vertical) {
                val slop = viewConfiguration.touchSlop
                if (abs(totalX) > slop || abs(totalY) > slop) {
                    horizontal = abs(totalX) >= abs(totalY)
                    vertical = !horizontal
                }
            }
            if (horizontal) {
                onX(change.position.x)
                change.consume()
            } else if (vertical) {
                break
            }
        }
    }
}

private fun shortDate(value: String): String {
    val parsed = runCatching {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Hong_Kong")
        }.parse(value)
    }.getOrNull() ?: return value.takeLast(5)
    return SimpleDateFormat("MM-dd", Locale.US).format(parsed)
}

@Composable
fun IntradayChart(
    points: List<PricePoint>,
    prevClose: Double,
    orders: List<TradeRecord> = emptyList(),
    onSelectedTrades: (List<TradeRecord>) -> Unit = {},
    modifier: Modifier = Modifier,
    height: Dp = 230.dp
) {
    if (points.size < 2) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("开盘后生成分时走势", color = TextTertiary, fontSize = 12.sp)
        }
        return
    }
    val rising = points.last().price >= prevClose
    val color = if (rising) RiseRed else FallGreen
    val gridEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
    val latest = String.format("%.3f", points.last().price)
    var selected by remember { mutableStateOf<Int?>(null) }
    val tradeGroups = remember(points, orders) {
        orders.groupBy { nearestIntradayPointIndex(it, points) }
            .mapValues { tradePointSummariesByAccount(it.value) }
    }
    LaunchedEffect(selected, tradeGroups) {
        onSelectedTrades(selected?.let { index -> tradeGroups[index]?.flatMap { it.orders } }.orEmpty())
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = "分时图 最新价 $latest 成交点 ${tradeGroups.size} 个" }
            .pointerInput(points) {
                observeChartScrub { x ->
                    val left = 2.dp.toPx()
                    val rightPad = 50.dp.toPx()
                    val chartW = size.width.toFloat() - left - rightPad
                    if (chartW > 0f) {
                        val fraction = ((x - left) / chartW).coerceIn(0f, 1f)
                        selected = points.indices.minByOrNull { index ->
                            abs(sessionFraction(points[index].time) - fraction)
                        }
                    }
                }
            }
    ) {
        val rightPad = 50.dp.toPx()
        val left = 2.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 38.dp.toPx()
        val volumeTop = bottom + 5.dp.toPx()
        val volumeBottom = size.height - 17.dp.toPx()
        val chartW = size.width - rightPad - left
        val chartH = bottom - top

        val visibleOrders = orders
        val prices = points.map { it.price } + prevClose + visibleOrders.map { it.price }
        var minPrice = prices.min()
        var maxPrice = prices.max()
        if (maxPrice - minPrice < 0.001) {
            maxPrice += 0.01
            minPrice -= 0.01
        }
        val pad = (maxPrice - minPrice) * 0.08
        minPrice -= pad
        maxPrice += pad
        fun yFor(price: Double): Float =
            (top + ((maxPrice - price) / (maxPrice - minPrice) * chartH)).toFloat()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.5.sp.toPx()
            textAlign = Paint.Align.RIGHT
        }
        // Horizontal grid + right-hand price labels.
        for (i in 0..3) {
            val price = maxPrice - (maxPrice - minPrice) * i / 3.0
            val y = yFor(price)
            drawLine(
                color = NightBorder.copy(alpha = 0.65f),
                start = Offset(left, y),
                end = Offset(left + chartW, y),
                strokeWidth = 0.7f,
                pathEffect = gridEffect
            )
            paint.color = TextTertiary.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                String.format("%.3f", price),
                size.width - 2.dp.toPx(),
                y + 3.dp.toPx(),
                paint
            )
        }
        // Previous close reference.
        val prevY = yFor(prevClose)
        drawLine(
            color = TextSecondary.copy(alpha = 0.5f),
            start = Offset(left, prevY),
            end = Offset(left + chartW, prevY),
            strokeWidth = 0.8f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
        )

        val linePath = Path()
        points.forEachIndexed { index, point ->
            val x = left + sessionFraction(point.time) * chartW
            val y = yFor(point.price)
            if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }
        val fillPath = Path().apply {
            addPath(linePath)
            val lastX = left + sessionFraction(points.last().time) * chartW
            lineTo(lastX, bottom)
            lineTo(left, bottom)
            close()
        }
        drawPath(
            fillPath,
            brush = Brush.verticalGradient(
                listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.01f)),
                startY = top,
                endY = bottom
            )
        )
        drawPath(
            linePath,
            color = color,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        )
        val lastX = left + sessionFraction(points.last().time) * chartW
        val lastY = yFor(points.last().price)
        drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(lastX, lastY))

        // Volume bars.
        val maxDelta = points.zipWithNext { a, b -> (b.volume - a.volume).coerceAtLeast(0) }
            .maxOrNull()?.coerceAtLeast(1) ?: 1
        points.forEachIndexed { index, point ->
            if (index == 0) return@forEachIndexed
            val delta = (point.volume - points[index - 1].volume).coerceAtLeast(0)
            if (delta == 0L) return@forEachIndexed
            val x = left + sessionFraction(point.time) * chartW
            val barH = (delta.toFloat() / maxDelta * (volumeBottom - volumeTop)).coerceAtLeast(0.6f)
            val barColor = if (point.price >= points[index - 1].price) RiseRed else FallGreen
            drawRect(
                color = barColor.copy(alpha = 0.55f),
                topLeft = Offset(x - 1.2f, volumeBottom - barH),
                size = Size(2.4f, barH)
            )
        }

        tradeGroups.forEach { (index, summaries) ->
            if (index !in points.indices) return@forEach
            val x = left + sessionFraction(points[index].time) * chartW
            drawTradeMarkersAt(x, summaries, ::yFor)
        }

        paint.textAlign = Paint.Align.LEFT
        paint.color = TextTertiary.toArgb()
        drawContext.canvas.nativeCanvas.drawText(
            "09:30", left, size.height - 3.dp.toPx(), paint
        )
        paint.textAlign = Paint.Align.CENTER
        drawContext.canvas.nativeCanvas.drawText(
            "12:00", left + chartW * 0.385f, size.height - 3.dp.toPx(), paint
        )
        paint.textAlign = Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(
            "16:00", left + chartW, size.height - 3.dp.toPx(), paint
        )

        selected?.takeIf { it in points.indices }?.let { index ->
            val point = points[index]
            val x = left + sessionFraction(point.time) * chartW
            val y = yFor(point.price)
            val delta = if (index > 0) {
                (point.volume - points[index - 1].volume).coerceAtLeast(0)
            } else 0L
            drawLine(
                color = TextSecondary.copy(alpha = 0.55f),
                start = Offset(x, top),
                end = Offset(x, volumeBottom),
                strokeWidth = 0.8f
            )
            drawLine(
                color = TextSecondary.copy(alpha = 0.55f),
                start = Offset(left, y),
                end = Offset(left + chartW, y),
                strokeWidth = 0.8f
            )
            drawCircle(color = color, radius = 4.dp.toPx(), center = Offset(x, y))
            drawCircle(color = NightSurface, radius = 2.dp.toPx(), center = Offset(x, y))
            drawCrosshairTooltip(
                anchorX = x,
                anchorY = y,
                lines = listOf(
                    "${point.time}  ${String.format("%.3f", point.price)}",
                    "成交量 ${formatVolume(delta)}"
                ) + tradeTooltipLines(tradeGroups[index]),
                lineColor = color
            )
        }
    }
}

@Composable
fun CandleChart(
    candles: List<Candle>,
    orders: List<TradeRecord> = emptyList(),
    onSelectedTrades: (List<TradeRecord>) -> Unit = {},
    modifier: Modifier = Modifier,
    height: Dp = 240.dp
) {
    if (candles.size < 2) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("暂无K线数据", color = TextTertiary, fontSize = 12.sp)
        }
        return
    }
    val visible = candles.takeLast(46)
    val mappedOrders = mapOrdersToCandles(orders, visible)
    val ma5 = movingAverageSeries(candles, 5).takeLast(visible.size)
    val ma10 = movingAverageSeries(candles, 10).takeLast(visible.size)
    var selected by remember { mutableStateOf<Int?>(null) }
    val tradeGroups = remember(mappedOrders) {
        mappedOrders.groupBy({ it.first }, { it.second })
            .mapValues { tradePointSummariesByAccount(it.value) }
    }
    LaunchedEffect(selected, tradeGroups) {
        onSelectedTrades(selected?.let { index -> tradeGroups[index]?.flatMap { it.orders } }.orEmpty())
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(candles) {
                observeChartScrub { x ->
                    val left = 2.dp.toPx()
                    val rightPad = 48.dp.toPx()
                    val chartW = size.width.toFloat() - left - rightPad
                    if (chartW > 0f) {
                        val step = chartW / visible.size
                        selected = ((x - left) / step).toInt().coerceIn(0, visible.lastIndex)
                    }
                }
            }
    ) {
        val rightPad = 48.dp.toPx()
        val left = 2.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 38.dp.toPx()
        val volumeTop = bottom + 5.dp.toPx()
        val volumeBottom = size.height - 17.dp.toPx()
        val chartW = size.width - rightPad - left
        val chartH = bottom - top
        var minPrice = visible.minOf { it.low }
        var maxPrice = visible.maxOf { it.high }
        mappedOrders.forEach { (_, order) ->
            minPrice = min(minPrice, order.price)
            maxPrice = max(maxPrice, order.price)
        }
        if (maxPrice - minPrice < 0.001) {
            maxPrice += 0.01
            minPrice -= 0.01
        }
        val pad = (maxPrice - minPrice) * 0.07
        minPrice -= pad
        maxPrice += pad
        fun yFor(price: Double): Float =
            (top + ((maxPrice - price) / (maxPrice - minPrice) * chartH)).toFloat()

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 8.5.sp.toPx()
            textAlign = Paint.Align.RIGHT
        }
        for (i in 0..3) {
            val price = maxPrice - (maxPrice - minPrice) * i / 3.0
            val y = yFor(price)
            drawLine(
                color = NightBorder.copy(alpha = 0.65f),
                start = Offset(left, y),
                end = Offset(left + chartW, y),
                strokeWidth = 0.7f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
            )
            paint.color = TextTertiary.toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                String.format("%.3f", price),
                size.width - 2.dp.toPx(),
                y + 3.dp.toPx(),
                paint
            )
        }
        val step = chartW / visible.size
        val bodyWidth = (step * 0.58f).coerceIn(1.5f, 8.dp.toPx())
        val maxVolume = visible.maxOf { it.volume }.coerceAtLeast(1)
        visible.forEachIndexed { index, candle ->
            val x = left + step * (index + 0.5f)
            val color = if (candle.close >= candle.open) RiseRed else FallGreen
            drawLine(
                color = color,
                start = Offset(x, yFor(candle.high)),
                end = Offset(x, yFor(candle.low)),
                strokeWidth = 1f
            )
            val openY = yFor(candle.open)
            val closeY = yFor(candle.close)
            val topY = min(openY, closeY)
            val bodyH = max(abs(closeY - openY), 1.2f)
            drawRect(
                color = color,
                topLeft = Offset(x - bodyWidth / 2, topY),
                size = Size(bodyWidth, bodyH)
            )
            val barH = candle.volume.toFloat() / maxVolume * (volumeBottom - volumeTop)
            drawRect(
                color = color.copy(alpha = 0.5f),
                topLeft = Offset(x - bodyWidth / 2, volumeBottom - barH),
                size = Size(bodyWidth, barH)
            )
        }
        // MA5 / MA10.
        drawMaLine(ma5, left, chartW, ::yFor, AccentOrange)
        drawMaLine(ma10, left, chartW, ::yFor, InfoBlue)

        tradeGroups.forEach { (index, summaries) ->
            if (index !in visible.indices) return@forEach
            val x = left + step * (index + 0.5f)
            drawTradeMarkersAt(x, summaries, ::yFor)
        }

        paint.textAlign = Paint.Align.LEFT
        paint.color = TextTertiary.toArgb()
        drawContext.canvas.nativeCanvas.drawText(shortDate(visible.first().time), left, size.height - 3.dp.toPx(), paint)
        paint.textAlign = Paint.Align.CENTER
        drawContext.canvas.nativeCanvas.drawText(shortDate(visible[visible.size / 2].time), left + chartW / 2, size.height - 3.dp.toPx(), paint)
        paint.textAlign = Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(shortDate(visible.last().time), left + chartW, size.height - 3.dp.toPx(), paint)

        paint.textSize = 8.sp.toPx()
        paint.textAlign = Paint.Align.LEFT
        paint.color = AccentOrange.toArgb()
        drawContext.canvas.nativeCanvas.drawText("MA5", left + 2.dp.toPx(), top + 10.dp.toPx(), paint)
        paint.color = InfoBlue.toArgb()
        drawContext.canvas.nativeCanvas.drawText("MA10", left + 30.dp.toPx(), top + 10.dp.toPx(), paint)

        selected?.takeIf { it in visible.indices }?.let { index ->
            val candle = visible[index]
            val x = left + step * (index + 0.5f)
            val y = yFor(candle.close)
            val candleColor = if (candle.close >= candle.open) RiseRed else FallGreen
            drawLine(
                color = TextSecondary.copy(alpha = 0.55f),
                start = Offset(x, top),
                end = Offset(x, volumeBottom),
                strokeWidth = 0.8f
            )
            drawLine(
                color = candleColor.copy(alpha = 0.5f),
                start = Offset(left, y),
                end = Offset(left + chartW, y),
                strokeWidth = 0.8f
            )
            drawCircle(color = candleColor, radius = 3.dp.toPx(), center = Offset(x, y))
            drawCrosshairTooltip(
                anchorX = x,
                anchorY = y,
                lines = listOf(
                    candle.time,
                    "开 ${String.format("%.3f", candle.open)}  收 ${String.format("%.3f", candle.close)}",
                    "高 ${String.format("%.3f", candle.high)}  低 ${String.format("%.3f", candle.low)}",
                    "量 ${formatVolume(candle.volume)}"
                ) + tradeTooltipLines(tradeGroups[index]),
                lineColor = candleColor
            )
        }
    }
}

private fun tradeTooltipLines(summaries: List<TradePointSummary>?): List<String> =
    summaries.orEmpty().flatMap { summary ->
        summary.tooltipLines.map { line -> "${summary.account.label} · $line" }
    }

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTradeMarkersAt(
    baseX: Float,
    summaries: List<TradePointSummary>,
    yFor: (Double) -> Float
) {
    val multiple = summaries.size > 1
    summaries.forEach { summary ->
        val shift = if (!multiple) 0f else if (summary.account == TradeAccount.MANUAL) {
            -7.dp.toPx()
        } else {
            7.dp.toPx()
        }
        drawTradeMarker(
            center = Offset(baseX + shift, yFor(summary.avgPrice)),
            summary = summary,
            labelOnLeft = multiple && summary.account == TradeAccount.MANUAL
        )
    }
}

private fun nearestIntradayPointIndex(order: TradeRecord, points: List<PricePoint>): Int {
    if (points.isEmpty()) return 0
    val fraction = sessionFractionForTimestamp(order.timestamp)
    return points.indices.minByOrNull { index ->
        abs(sessionFraction(points[index].time) - fraction)
    } ?: 0
}

internal fun mapOrdersToCandles(
    orders: List<TradeRecord>,
    candles: List<Candle>
): List<Pair<Int, TradeRecord>> {
    if (candles.isEmpty()) return emptyList()
    val dates = candles.map { it.time.take(10) }
    return orders.sortedBy { it.timestamp }.mapNotNull { order ->
        val orderDate = hkDateKey(order.timestamp)
        // Candle times are the first date of the bucket (day/week/month), so
        // the last bucket start not after the trade date owns this order.
        val index = dates.indexOfLast { it <= orderDate }
        if (index < 0) null else index to order
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTradeMarker(
    center: Offset,
    summary: TradePointSummary,
    labelOnLeft: Boolean = false
) {
    val color = when {
        summary.both -> InfoBlue
        summary.hasBuy -> RiseRed
        else -> FallGreen
    }
    val radius = 6.2.dp.toPx()
    if (summary.account == TradeAccount.AI) {
        drawRoundRect(
            color = color.copy(alpha = 0.94f),
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
        drawRoundRect(
            color = NightBg,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = 1.2.dp.toPx())
        )
    } else {
        drawCircle(color.copy(alpha = 0.94f), radius = radius, center = center)
        drawCircle(
            color = NightBg,
            radius = radius,
            center = center,
            style = Stroke(width = 1.2.dp.toPx())
        )
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 7.2.sp.toPx()
        typeface = Typeface.DEFAULT_BOLD
        this.color = Color.White.toArgb()
    }
    drawContext.canvas.nativeCanvas.drawText(
        summary.markerLabel,
        center.x,
        center.y + paint.textSize * 0.32f,
        paint
    )
    val quantityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 7.2.sp.toPx()
        typeface = Typeface.DEFAULT_BOLD
        this.color = TextPrimary.toArgb()
        setShadowLayer(2f, 0f, 1f, Color.Black.toArgb())
    }
    val quantity = "${summary.quantityLabel} ${summary.account.shortLabel}"
    val gap = 2.dp.toPx()
    val textWidth = quantityPaint.measureText(quantity)
    var leftSide = labelOnLeft
    if (!leftSide && center.x + radius + gap + textWidth > size.width - 2.dp.toPx()) {
        leftSide = true
    }
    quantityPaint.textAlign = if (leftSide) Paint.Align.RIGHT else Paint.Align.LEFT
    val labelX = if (leftSide) center.x - radius - gap else center.x + radius + gap
    drawContext.canvas.nativeCanvas.drawText(
        quantity,
        labelX,
        center.y + quantityPaint.textSize * 0.32f,
        quantityPaint
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMaLine(
    values: List<Double?>,
    left: Float,
    chartW: Float,
    yFor: (Double) -> Float,
    color: Color
) {
    if (values.size < 2) return
    val step = chartW / values.size
    val path = Path()
    var started = false
    values.forEachIndexed { index, value ->
        if (value == null) return@forEachIndexed
        val x = left + step * (index + 0.5f)
        val y = yFor(value)
        if (!started) {
            path.moveTo(x, y)
            started = true
        } else {
            path.lineTo(x, y)
        }
    }
    if (started) {
        drawPath(path, color = color.copy(alpha = 0.9f), style = Stroke(width = 1.2f))
    }
}

@Composable
fun CloseLineChart(
    candles: List<Candle>,
    orders: List<TradeRecord> = emptyList(),
    onSelectedTrades: (List<TradeRecord>) -> Unit = {},
    modifier: Modifier = Modifier,
    height: Dp = 230.dp
) {
    if (candles.size < 2) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Text("暂无5日数据", color = TextTertiary, fontSize = 12.sp)
        }
        return
    }
    val values = candles.map { it.close }
    val mappedOrders = mapOrdersToCandles(orders, candles)
    val color = if (values.last() >= values.first()) RiseRed else FallGreen
    var selected by remember { mutableStateOf<Int?>(null) }
    val tradeGroups = remember(mappedOrders) {
        mappedOrders.groupBy({ it.first }, { it.second })
            .mapValues { tradePointSummariesByAccount(it.value) }
    }
    LaunchedEffect(selected, tradeGroups) {
        onSelectedTrades(selected?.let { index -> tradeGroups[index]?.flatMap { it.orders } }.orEmpty())
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(candles) {
                observeChartScrub { x ->
                    val left = 2.dp.toPx()
                    val rightPad = 48.dp.toPx()
                    val chartW = size.width.toFloat() - left - rightPad
                    if (chartW > 0f) {
                        val step = chartW / (values.size - 1)
                        selected = ((x - left) / step).roundToInt().coerceIn(0, values.lastIndex)
                    }
                }
            }
    ) {
        val rightPad = 48.dp.toPx()
        val left = 2.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        val chartW = size.width - rightPad - left
        val chartH = bottom - top
        var minV = values.min()
        var maxV = values.max()
        mappedOrders.forEach { (_, order) ->
            minV = min(minV, order.price)
            maxV = max(maxV, order.price)
        }
        if (maxV - minV < 0.001) {
            maxV += 0.01
            minV -= 0.01
        }
        val pad = (maxV - minV) * 0.1
        minV -= pad
        maxV += pad
        fun yFor(v: Double): Float = (top + ((maxV - v) / (maxV - minV) * chartH)).toFloat()
        val step = chartW / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = left + step * index
            val y = yFor(value)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(left + chartW, bottom)
            lineTo(left, bottom)
            close()
        }
        drawPath(
            fill,
            brush = Brush.verticalGradient(
                listOf(color.copy(alpha = 0.26f), color.copy(alpha = 0.0f)),
                startY = top,
                endY = bottom
            )
        )
        drawPath(path, color = color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        tradeGroups.forEach { (index, summaries) ->
            if (index !in values.indices) return@forEach
            val x = left + step * index
            drawTradeMarkersAt(x, summaries, ::yFor)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 9.sp.toPx()
            this.color = TextTertiary.toArgb()
            textAlign = Paint.Align.LEFT
        }
        drawContext.canvas.nativeCanvas.drawText(shortDate(candles.first().time), left, size.height - 4.dp.toPx(), paint)
        paint.textAlign = Paint.Align.RIGHT
        drawContext.canvas.nativeCanvas.drawText(shortDate(candles.last().time), left + chartW, size.height - 4.dp.toPx(), paint)
        paint.textAlign = Paint.Align.RIGHT
        paint.color = TextPrimary.toArgb()
        drawContext.canvas.nativeCanvas.drawText(
            String.format("%.3f", values.last()),
            size.width - 2.dp.toPx(),
            yFor(values.last()) + 4.dp.toPx(),
            paint
        )
        selected?.takeIf { it in values.indices }?.let { index ->
            val x = left + chartW / (values.size - 1) * index
            val y = yFor(values[index])
            drawLine(
                color = TextSecondary.copy(alpha = 0.55f),
                start = Offset(x, top),
                end = Offset(x, bottom),
                strokeWidth = 0.8f
            )
            drawCircle(color = color, radius = 3.dp.toPx(), center = Offset(x, y))
            drawCrosshairTooltip(
                anchorX = x,
                anchorY = y,
                lines = listOf(
                    candles[index].time,
                    "收盘 ${String.format("%.3f", values[index])}"
                ) + tradeTooltipLines(tradeGroups[index]),
                lineColor = color
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCrosshairTooltip(
    anchorX: Float,
    anchorY: Float,
    lines: List<String>,
    lineColor: Color
) {
    if (lines.isEmpty()) return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.textSize = 9.sp.toPx()
    val lineHeight = 13.sp.toPx()
    val pad = 6.dp.toPx()
    val maxWidth = lines.maxOf { paint.measureText(it) }
    val boxWidth = maxWidth + pad * 2
    val boxHeight = lines.size * lineHeight + pad * 2
    val gap = 10.dp.toPx()
    val x = if (anchorX + gap + boxWidth > size.width - 2.dp.toPx()) {
        anchorX - gap - boxWidth
    } else {
        anchorX + gap
    }.coerceAtLeast(2.dp.toPx())
    val y = if (anchorY - boxHeight - gap > 2.dp.toPx()) {
        anchorY - boxHeight - gap
    } else {
        anchorY + gap
    }.coerceAtMost(size.height - boxHeight - 2.dp.toPx())
    drawRoundRect(
        color = NightSurface2.copy(alpha = 0.97f),
        topLeft = Offset(x, y),
        size = Size(boxWidth, boxHeight),
        cornerRadius = CornerRadius(8.dp.toPx())
    )
    drawRoundRect(
        color = NightBorder,
        topLeft = Offset(x, y),
        size = Size(boxWidth, boxHeight),
        cornerRadius = CornerRadius(8.dp.toPx()),
        style = Stroke(width = 1f)
    )
    lines.forEachIndexed { index, line ->
        paint.color = if (index == 0) lineColor.toArgb() else TextSecondary.toArgb()
        drawContext.canvas.nativeCanvas.drawText(
            line,
            x + pad,
            y + pad + lineHeight * (index + 1) - 3.dp.toPx(),
            paint
        )
    }
}

private fun movingAverageSeries(candles: List<Candle>, period: Int): List<Double?> {
    if (candles.size < period) return List(candles.size) { null }
    var sum = 0.0
    return candles.mapIndexed { index, candle ->
        sum += candle.close
        if (index >= period) sum -= candles[index - period].close
        if (index >= period - 1) sum / period else null
    }
}

@Composable
fun ConfidenceGauge(
    signal: Signal,
    confidence: Int,
    modifier: Modifier = Modifier,
    size: Dp = 132.dp
) {
    val color = when (signal) {
        Signal.BUY -> RiseRed
        Signal.SELL -> FallGreen
        Signal.HOLD -> AccentOrange
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 9.dp.toPx()
            val inset = stroke / 2 + 2.dp.toPx()
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(
                color = NightBorder,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = 135f,
                sweepAngle = 270f * (confidence / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = when (signal) {
                    Signal.BUY -> "偏多"
                    Signal.SELL -> "偏空"
                    Signal.HOLD -> "观望"
                },
                color = color,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Text("信号强度 $confidence/100", color = TextSecondary, fontSize = 10.5.sp)
        }
    }
}

@Composable
fun ScoreBar(
    score: Double,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp
) {
    val fraction = ((score + 1.0) / 2.0).coerceIn(0.0, 1.0).toFloat()
    val color = if (score >= 0) RiseRed else FallGreen
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .padding(0.dp)
    ) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            drawRoundRect(
                color = NightBorder,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(height.toPx() / 2)
            )
            if (fraction > 0.01f) {
                drawRoundRect(
                    color = color.copy(alpha = 0.8f),
                    size = Size(size.width * fraction, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(height.toPx() / 2)
                )
            }
            drawLine(
                color = TextTertiary.copy(alpha = 0.55f),
                start = Offset(size.width / 2, 0f),
                end = Offset(size.width / 2, size.height),
                strokeWidth = 1f
            )
        }
    }
}
