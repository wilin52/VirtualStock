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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.formatClock
import com.wilin.virtualstock.ui.components.AccountSwitch
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.MetricCard
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.components.priceColor
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Locale

@Composable
fun ProfileScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenSettings: () -> Unit
) {
    var showReset by remember { mutableStateOf(false) }
    var resetAmount by remember { mutableStateOf("1,000,000") }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                title = "我的",
                subtitle = "模拟账户与偏好"
            )
        }
        item {
            AccountSwitch(
                selected = state.data.activeAccount,
                onSelect = viewModel::selectAccount,
                modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 9.dp)
            )
        }
        item {
            VCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(AccentOrange.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("HK", color = AccentOrange, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(state.data.activeAccount.label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "创建于 ${formatClock(state.data.createdAt)}",
                            color = TextTertiary,
                            fontSize = 9.5.sp
                        )
                    }
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(FallGreen.copy(alpha = 0.1f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text("仅模拟", color = FallGreen, fontSize = 9.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                HLine()
                Spacer(Modifier.height(12.dp))
                Row {
                    ProfileStat("初始本金", String.format(Locale.US, "%,.0f", state.data.initialCapital), Modifier.weight(1f))
                    ProfileStat("累计收益", String.format(Locale.US, "%+,.2f", state.metrics.totalPnl), Modifier.weight(1f), priceColor(state.metrics.totalPnl))
                    ProfileStat("累计费用", String.format(Locale.US, "%.2f", state.data.totalFees), Modifier.weight(1f), TextSecondary)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricCard("已实现盈亏", String.format(Locale.US, "%+,.2f", state.data.realizedPnl), "含手续费", Modifier.weight(1f), priceColor(state.data.realizedPnl))
                MetricCard("自动策略", "${state.data.autoConfigs.values.count { it.enabled }} 个运行中", "共 ${state.data.autoConfigs.size} 个配置", Modifier.weight(1f), AccentOrange)
            }
        }
        item {
            SectionLabel("研究设置")
        }
        item {
            SettingsGroup {
                SettingsRow(Icons.Outlined.AutoAwesome, "AI 模型设置", if (state.data.aiSettings.configured) "在线 · ${state.data.aiSettings.model}" else "本地量化引擎", onClick = onOpenSettings)
                SettingsRow(Icons.Outlined.Storage, "数据源与刷新", "腾讯行情 · 美债/美元 · SFC · Google News")
                SettingsRow(Icons.Outlined.Shield, "风险与免责声明", "模拟交易，不构成投资建议")
            }
        }
        item {
            SectionLabel("账户")
        }
        item {
            SettingsGroup {
                SettingsRow(
                    Icons.Outlined.RestartAlt,
                    "重置模拟账户",
                    "清空持仓、成交与自动策略",
                    accent = true,
                    onClick = {
                        resetAmount = String.format(Locale.US, "%,.0f", state.data.initialCapital)
                        showReset = true
                    }
                )
            }
        }
        item {
            VCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("关于港股模拟盘", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "版本 1.0 · 一个用于练习港股交易与 AI 研判的本地模拟器。所有买卖均为虚拟撮合，" +
                        "不会连接券商或交易所。公开行情可能延迟，AI 结论可能出错。",
                    color = TextTertiary,
                    fontSize = 9.5.sp,
                    lineHeight = 15.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "数据来源：腾讯行情、FRED/美国财政部、纽约联储、Frankfurter、SFC 淡仓申报、Google News RSS。",
                    color = TextTertiary,
                    fontSize = 9.sp,
                    lineHeight = 14.sp
                )
            }
        }
        item {
            Text(
                "不构成投资建议 · 请独立判断风险",
                color = TextTertiary,
                fontSize = 9.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)
            )
        }
    }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            containerColor = NightSurface,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("重置模拟账户") },
            text = {
                Column {
                    Text("输入新的初始资金。人工账户与 AI 自动账户的持仓、委托、成交和自动策略都会被清空。")
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(NightSurface2)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("HK$", color = AccentOrange, fontSize = 13.sp)
                        Spacer(Modifier.width(7.dp))
                        BasicTextField(
                            value = resetAmount,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(10)
                                resetAmount = if (digits.isEmpty()) "" else {
                                    digits.reversed().chunked(3).joinToString(",").reversed()
                                }
                            },
                            textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = resetAmount.filter { it.isDigit() }.toDoubleOrNull() ?: 0.0
                    if (amount >= 10_000) {
                        viewModel.resetSimulation(amount)
                        showReset = false
                    }
                }) {
                    Text("确认重置", color = AccentOrange)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReset = false }) {
                    Text("取消", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProfileStat(label: String, value: String, modifier: Modifier, valueColor: Color = TextPrimary) {
    Column(modifier) {
        Text(label, color = TextTertiary, fontSize = 9.5.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SectionLabel(title: String) {
    Text(
        title,
        color = TextTertiary,
        fontSize = 10.sp,
        modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(NightSurface)
            .border(1.dp, NightBorder, RoundedCornerShape(15.dp))
    ) {
        content()
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (accent) AccentOrange.copy(alpha = 0.12f) else NightSurface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (accent) AccentOrange else TextSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 12.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextTertiary, fontSize = 9.sp)
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(17.dp)
        )
    }
}
