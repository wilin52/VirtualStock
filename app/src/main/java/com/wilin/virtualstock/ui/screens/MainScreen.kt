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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wilin.virtualstock.AppUiState
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.data.MainTab
import com.wilin.virtualstock.data.MarketClock
import com.wilin.virtualstock.ui.components.Dot
import com.wilin.virtualstock.ui.theme.AccentOrange
import com.wilin.virtualstock.ui.theme.FallGreen
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightBorder
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.TextSecondary
import com.wilin.virtualstock.ui.theme.TextTertiary
import java.util.Calendar

@Composable
fun MainScreen(
    state: AppUiState,
    viewModel: AppViewModel,
    onOpenStock: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val tab = (state.screen as? com.wilin.virtualstock.Screen.Main)?.tab ?: MainTab.WATCHLIST
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Scaffold(
        containerColor = NightBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            BottomNavBar(
                selected = tab,
                onSelect = { viewModel.selectTab(it) }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            when (tab) {
                MainTab.WATCHLIST -> WatchlistScreen(state, viewModel, onOpenStock = onOpenStock)
                MainTab.MARKET -> MarketScreen(state, viewModel, onOpenStock = onOpenStock)
                MainTab.TRADE -> TradeScreen(state, viewModel, onOpenStock = onOpenStock)
                MainTab.AI -> AiScreen(state, viewModel, onOpenStock = onOpenStock)
                MainTab.PROFILE -> ProfileScreen(
                    state = state,
                    viewModel = viewModel,
                    onOpenSettings = onOpenSettings
                )
            }
            // Keep scrolled tab content from drawing under the transparent status bar.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(statusBarHeight)
                    .background(NightBg)
            )
        }
    }
}

@Composable
private fun BottomNavBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NightSurface2)
            .border(width = 0.5.dp, color = NightBorder)
            .navigationBarsPadding()
            .height(58.dp)
    ) {
        val items = listOf(
            Triple(MainTab.WATCHLIST, Icons.Outlined.Star, "自选"),
            Triple(MainTab.MARKET, Icons.Outlined.CandlestickChart, "行情"),
            Triple(MainTab.TRADE, Icons.Outlined.AccountBalanceWallet, "交易"),
            Triple(MainTab.AI, Icons.Outlined.AutoAwesome, "AI"),
            Triple(MainTab.PROFILE, Icons.Outlined.Person, "我的")
        )
        items.forEach { (tab, icon, label) ->
            val active = tab == selected
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (active) AccentOrange else TextTertiary,
                        modifier = Modifier.size(22.dp)
                    )
                    if (tab == MainTab.AI) {
                        Box(
                            Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(AccentOrange)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    label,
                    color = if (active) AccentOrange else TextTertiary,
                    fontSize = 9.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    badgeColor: Color = AccentOrange,
    onRefresh: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    settingsIcon: ImageVector = Icons.Outlined.Settings,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(badgeColor.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(badge, color = badgeColor, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val open = MarketClock.isOpen()
                    Dot(if (open) FallGreen else TextTertiary, 5.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "$subtitle · ${MarketClock.statusLabel()}",
                        color = TextSecondary,
                        fontSize = 10.5.sp
                    )
                }
            }
        }
        if (onRefresh != null) {
            HeaderIcon(Icons.Outlined.Refresh, "刷新", onRefresh)
        }
        if (onSettings != null) {
            Spacer(Modifier.width(6.dp))
            HeaderIcon(settingsIcon, "设置", onSettings)
        }
    }
}

@Composable
private fun HeaderIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(NightSurface2)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = TextSecondary, modifier = Modifier.size(19.dp))
    }
}

fun hkClockNow(): Calendar = Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Hong_Kong"))
