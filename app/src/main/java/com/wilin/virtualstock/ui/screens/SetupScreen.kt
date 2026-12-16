package com.wilin.virtualstock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.StockPalette
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.GradientBottom
import com.wilin.virtualstock.ui.theme.GradientTop
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun SetupScreen(onCreate: (Double) -> Unit) {
    var amountText by remember { mutableStateOf("1,000,000") }
    var riskAccepted by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val amount = amountText.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(GradientTop, GradientBottom, GradientBottom)))
    ) {
        Box(
            modifier = Modifier
                .size(280.dp)
                .align(Alignment.TopEnd)
                .padding(top = 30.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(AccentOrange.copy(alpha = 0.15f), Color.Transparent)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(Modifier.height(38.dp))
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AccentOrange)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.ShowChart,
                    contentDescription = null,
                    tint = Color(0xFF1B1207),
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(22.dp))
            Text("港股模拟盘", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                "用真实公开行情，练习你的港股交易决策。",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("实时行情", AccentOrange)
                Pill("AI 辅助", Color(0xFF7C9CFF))
                Pill("自动策略", Color(0xFF5ED6A8))
            }
            Spacer(Modifier.height(32.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(NightSurface)
                    .border(1.dp, NightBorder, RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Text("设置初始资金（每个账户）", color = TextSecondary, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("HK$", color = AccentOrange, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(10)
                            amountText = if (digits.isEmpty()) "" else {
                                digits.reversed().chunked(3).joinToString(",").reversed()
                            }
                            error = null
                        },
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontSize = 31.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box {
                                if (amountText.isEmpty()) {
                                    Text("1,000,000", color = TextTertiary, fontSize = 31.sp)
                                }
                                inner()
                            }
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "人工账户与 AI 自动账户各获得这笔资金；仅用于模拟交易。",
                    color = TextTertiary,
                    fontSize = 10.5.sp
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100_000.0 to "10万", 500_000.0 to "50万", 1_000_000.0 to "100万", 5_000_000.0 to "500万")
                        .forEach { (value, label) ->
                            QuickAmount(
                                label = label,
                                selected = amount == value,
                                modifier = Modifier.weight(1f)
                            ) {
                                amountText = String.format(Locale.US, "%,.0f", value)
                                error = null
                            }
                        }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(NightSurface2)
                    .clickable { riskAccepted = !riskAccepted }
                    .padding(13.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (riskAccepted) AccentOrange else Color.Transparent)
                        .border(
                            1.dp,
                            if (riskAccepted) AccentOrange else TextTertiary,
                            RoundedCornerShape(5.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (riskAccepted) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = Color(0xFF1B1207),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "我已了解模拟交易与真实交易存在差异",
                        color = TextPrimary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "本应用不构成投资建议。行情来自公开数据，可能延迟；AI 结论可能出错。",
                        color = TextTertiary,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp
                    )
                }
            }

            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 11.5.sp)
            }

            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        if (riskAccepted && amount >= 10_000) AccentOrange
                        else NightSurface2
                    )
                    .clickable(enabled = riskAccepted && amount >= 10_000) {
                        if (amount < 10_000) {
                            error = "初始资金不能低于 HK$ 10,000"
                        } else {
                            onCreate(amount)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "创建人工 + AI 模拟账户",
                    color = if (riskAccepted && amount >= 10_000) Color(0xFF1B1207) else TextTertiary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Shield,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "腾讯行情 · FRED · SFC 淡仓申报 · Google News",
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun QuickAmount(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) AccentOrange.copy(alpha = 0.14f) else NightSurface2)
            .border(
                1.dp,
                if (selected) AccentOrange.copy(alpha = 0.5f) else NightBorder,
                RoundedCornerShape(9.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) AccentOrange else TextSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
