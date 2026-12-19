package com.wilin.virtualstock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.AiSettings
import com.wilin.virtualstock.ui.components.HLine
import com.wilin.virtualstock.ui.components.Pill
import com.wilin.virtualstock.ui.components.VCard
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary

@Composable
fun AiSettingsScreen(state: AppUiState, viewModel: AppViewModel) {
    val current = state.data.aiSettings
    var remote by remember(current.apiKey, current.model, current.baseUrl, current.remoteEnabled) {
        mutableStateOf(current.remoteEnabled)
    }
    var autoUseOnline by remember(current.autoUseOnline, current.remoteEnabled) {
        mutableStateOf(current.autoUseOnline && current.remoteEnabled)
    }
    var baseUrl by remember(current.baseUrl) { mutableStateOf(current.baseUrl) }
    var model by remember(current.model) { mutableStateOf(current.model) }
    var apiKey by remember(current.apiKey) { mutableStateOf(current.apiKey) }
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
                Text("AI 模型设置", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("本地量化引擎开箱即用，可接入兼容接口", color = TextTertiary, fontSize = 9.5.sp)
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            VCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = AccentOrange, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text("本地量化引擎", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("无需 API Key，始终可用", color = TextTertiary, fontSize = 9.5.sp)
                    }
                    Pill("已启用", FallGreen, filled = true)
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    "模型把美债、美元、政策/新闻情绪、SFC 淡仓、均线结构、分时主动买卖与行情转换成加权因子，" +
                        "输出可解释的偏多/观望/偏空结论。它不预测未来价格，也不会保证收益。",
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 16.sp
                )
            }
            VCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用在线模型", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("OpenAI 兼容 / DeepSeek · 股票评分与问答", color = TextTertiary, fontSize = 9.5.sp)
                    }
                    Switch(
                        checked = remote,
                        onCheckedChange = {
                            remote = it
                            if (!it) autoUseOnline = false
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF1B1207),
                            checkedTrackColor = AccentOrange,
                            uncheckedThumbColor = TextTertiary,
                            uncheckedTrackColor = NightSurface2
                        )
                    )
                }
                Spacer(Modifier.height(9.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(9.dp))
                        .background(NightSurface2)
                        .clickable { viewModel.openModelSelect() }
                        .padding(horizontal = 11.dp, vertical = 9.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "选择模型 / 服务商",
                            color = AccentOrange,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text("Claude · DeepSeek · Codex · Gemini →", color = TextTertiary, fontSize = 9.5.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                FieldLabel("Base URL")
                Field(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    placeholder = "https://api.deepseek.com/v1",
                    enabled = remote
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("模型名称")
                Field(
                    value = model,
                    onValueChange = { model = it },
                    placeholder = "deepseek-chat",
                    enabled = remote
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("API Key")
                Field(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    placeholder = "sk-…",
                    enabled = remote,
                    password = true
                )
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "Key 只保存在本机应用私有存储中，会随请求发送到你填写的服务商。不要使用无法信任的接口地址。",
                        color = TextTertiary,
                        fontSize = 8.5.sp,
                        lineHeight = 13.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动买卖使用在线模型", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (!remote || apiKey.isBlank()) {
                                "需先启用在线模型并填写 API Key"
                            } else {
                                "自动策略使用在线评分；约每15分钟刷新，会额外消耗Token。默认使用本地模型。"
                            },
                            color = TextTertiary,
                            fontSize = 8.5.sp,
                            lineHeight = 12.sp
                        )
                    }
                    Switch(
                        checked = autoUseOnline && remote,
                        onCheckedChange = { autoUseOnline = it },
                        enabled = remote && apiKey.isNotBlank(),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF1B1207),
                            checkedTrackColor = AccentOrange,
                            uncheckedThumbColor = TextTertiary,
                            uncheckedTrackColor = NightSurface2
                        )
                    )
                }
                Spacer(Modifier.height(10.dp))
                HLine()
                Spacer(Modifier.height(9.dp))
                Text(
                    "在线模型会收到当前行情快照、因子摘要、淡仓数据、近 10 条新闻标题。在线问答时，模型可通过应用提供的工具查询公开行情、日K、新闻和宏观快照，应用会把工具结果回传给模型，并连同你的问题及模拟账户、订单、复盘摘要一起发送；这不是模型自行浏览网页。" +
                        "若调用失败，会自动回退到本地引擎。自动买卖使用在线模型时，交易日志会记录实际使用的模型。",
                    color = TextTertiary,
                    fontSize = 8.5.sp,
                    lineHeight = 13.sp
                )
            }
            VCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("当前状态", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                InfoLine("研判引擎", if (current.configured) "在线 · ${current.model}" else "本地量化引擎")
                InfoLine("自动买卖模型", if (current.autoUseOnline && current.configured) "在线 · ${current.model}" else "本地量化引擎")
                InfoLine("接口地址", current.baseUrl.ifBlank { "未配置" })
                InfoLine("Key", if (current.apiKey.isBlank()) "未配置" else "已保存（${current.apiKey.take(4)}…${current.apiKey.takeLast(3)}）")
            }
            Spacer(Modifier.height(10.dp))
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
                        viewModel.saveAiSettings(
                            AiSettings(
                                remoteEnabled = remote,
                                autoUseOnline = autoUseOnline && remote,
                                provider = current.provider,
                                baseUrl = baseUrl,
                                model = model,
                                apiKey = apiKey
                            )
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("保存模型设置", color = Color(0xFF1B1207), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, color = TextTertiary, fontSize = 9.sp)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    password: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(NightSurface2)
            .border(1.dp, NightBorder, RoundedCornerShape(9.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            enabled = enabled,
            textStyle = TextStyle(
                color = if (enabled) TextPrimary else TextTertiary,
                fontSize = 11.5.sp
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri
            ),
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) {
                        Text(placeholder, color = TextTertiary, fontSize = 11.sp)
                    }
                    inner()
                }
            }
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = TextTertiary, fontSize = 9.5.sp, modifier = Modifier.width(72.dp))
        Text(value, color = TextSecondary, fontSize = 9.5.sp)
    }
}
