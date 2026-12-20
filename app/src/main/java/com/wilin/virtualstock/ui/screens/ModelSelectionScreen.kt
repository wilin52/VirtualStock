package com.wilin.virtualstock.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Icon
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
import com.wilin.virtualstock.data.AiProviderInfo
import com.wilin.virtualstock.data.AiProviders
import com.wilin.virtualstock.ui.components.HLine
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
fun ModelSelectionScreen(state: AppUiState, viewModel: AppViewModel) {
    val settings = state.data.aiSettings
    var provider by remember(state.modelSelectProvider, settings.provider) {
        mutableStateOf(state.modelSelectProvider)
    }
    var draftModels by remember(settings.provider, settings.model, settings.providerModels) {
        mutableStateOf(settings.providerModels + (settings.provider to settings.model))
    }
    var draftBaseUrls by remember(settings.provider, settings.baseUrl, settings.providerBaseUrls) {
        mutableStateOf(settings.providerBaseUrls + (settings.provider to settings.baseUrl))
    }
    var baseUrl by remember(settings.provider, settings.baseUrl, settings.providerBaseUrls) {
        mutableStateOf(settings.providerBaseUrls[provider] ?: if (provider == settings.provider) settings.baseUrl else "")
    }
    var model by remember(settings.provider, settings.model, settings.providerModels) {
        mutableStateOf(settings.providerModels[provider] ?: if (provider == settings.provider) settings.model else "")
    }
    var draftApiKeys by remember(settings.provider, settings.apiKey, settings.apiKeys) {
        mutableStateOf(
            settings.apiKeys + (if (settings.apiKey.isNotBlank()) mapOf(settings.provider to settings.apiKey) else emptyMap())
        )
    }
    var apiKey by remember(settings.provider, settings.apiKey, settings.apiKeys) {
        mutableStateOf(settings.apiKeys[provider] ?: if (provider == settings.provider) settings.apiKey else "")
    }
    val info = AiProviders.from(provider)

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
                Text("选择在线模型", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Claude / DeepSeek / Codex / Gemini", color = TextTertiary, fontSize = 9.5.sp)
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
                    Text("服务商", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AiProviders.all.forEach { p ->
                        ProviderChip(
                            info = p,
                            selected = p.id == provider,
                            onClick = {
                                provider = p.id
                                baseUrl = draftBaseUrls[p.id]
                                    ?: if (p.id == settings.provider) settings.baseUrl else p.baseUrl
                                model = draftModels[p.id]
                                    ?: if (p.id == settings.provider) settings.model else p.defaultModel
                                apiKey = draftApiKeys[p.id]
                                    ?: if (p.id == settings.provider) settings.apiKey else ""
                                viewModel.setModelSelectProvider(p.id)
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                HLine()
                Spacer(Modifier.height(10.dp))
                Text(
                    info.label,
                    color = TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "兼容该服务商全部模型；模型列表由接口实时拉取，也可手动填写。",
                    color = TextTertiary,
                    fontSize = 8.5.sp,
                    lineHeight = 12.sp
                )
            }

            VCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                FieldLabel("Base URL")
                Field(
                    value = baseUrl,
                    onValueChange = {
                        baseUrl = it
                        draftBaseUrls = draftBaseUrls + (provider to it)
                    },
                    placeholder = info.baseUrl
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("API Key")
                Field(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        draftApiKeys = draftApiKeys + (provider to it)
                    },
                    placeholder = info.keyHint,
                    password = true
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "每个服务商分别保存 API Key、Base URL 和模型名称；切换时会恢复对应配置。",
                    color = TextTertiary,
                    fontSize = 8.5.sp
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(NightSurface2)
                        .border(width = 0.5.dp, color = NightBorder)
                        .clickable { viewModel.loadModelList(provider, baseUrl, apiKey) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (state.modelListLoading) "正在获取模型列表…" else "获取该服务商模型列表",
                        color = AccentOrange,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                state.modelListError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = FallGreen, fontSize = 8.5.sp)
                }
            }

            VCard(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                FieldLabel("模型名称")
                Field(
                    value = model,
                    onValueChange = {
                        model = it
                        draftModels = draftModels + (provider to it)
                    },
                    placeholder = info.defaultModel
                )
                if (state.modelList.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("可用模型（${state.modelList.size}）", color = TextTertiary, fontSize = 9.sp)
                    Spacer(Modifier.height(6.dp))
                    state.modelList.forEach { id ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (id == model) AccentOrange.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    model = id
                                    draftModels = draftModels + (provider to id)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                id,
                                color = if (id == model) AccentOrange else TextSecondary,
                                fontSize = 10.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (id == model) {
                                Text("已选择", color = AccentOrange, fontSize = 9.sp)
                            }
                        }
                    }
                } else if (!state.modelListLoading && state.modelListError == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "点击上方按钮获取模型列表；也可以直接填写模型 ID。",
                        color = TextTertiary,
                        fontSize = 8.5.sp
                    )
                }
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
                        viewModel.saveModelSelection(
                            provider, baseUrl, model, apiKey,
                            draftApiKeys, draftModels, draftBaseUrls
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("保存并启用", color = Color(0xFF1B1207), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ProviderChip(info: AiProviderInfo, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AccentOrange else NightSurface2)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            info.label,
            color = if (selected) Color(0xFF1B1207) else TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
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
    enabled: Boolean = true,
    password: Boolean = false
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(NightSurface2)
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = TextPrimary, fontSize = 12.sp),
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth()
        ) { inner ->
            if (value.isEmpty()) {
                Text(placeholder, color = TextTertiary, fontSize = 12.sp)
            }
            inner()
        }
    }
}
