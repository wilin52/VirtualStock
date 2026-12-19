package com.wilin.virtualstock.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wilin.virtualstock.AppViewModel
import com.wilin.virtualstock.Screen
import com.wilin.virtualstock.ui.components.OrderTicketSheet
import com.wilin.virtualstock.ui.screens.AiQaScreen
import com.wilin.virtualstock.ui.screens.AiReviewScreen
import com.wilin.virtualstock.ui.screens.AiSettingsScreen
import com.wilin.virtualstock.ui.screens.AutoTradeScreen
import com.wilin.virtualstock.ui.screens.CompareScreen
import com.wilin.virtualstock.ui.screens.DetailScreen
import com.wilin.virtualstock.ui.screens.MainScreen
import com.wilin.virtualstock.ui.screens.ModelSelectionScreen
import com.wilin.virtualstock.ui.screens.SetupScreen
import com.wilin.virtualstock.ui.theme.NightBg
import com.wilin.virtualstock.ui.theme.NightSurface2
import com.wilin.virtualstock.ui.theme.TextPrimary
import com.wilin.virtualstock.ui.theme.VirtualStockTheme

@Composable
fun VirtualStockApp(viewModel: AppViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.dismissMessage()
    }

    LifecycleResumeEffect(Unit) {
        if (state.data.onboarded) viewModel.refreshNow()
        onPauseOrDispose { }
    }

    BackHandler(enabled = state.ticket != null || state.screen !is Screen.Setup) {
        if (state.ticket != null) {
            viewModel.closeTicket()
        } else {
            viewModel.back()
        }
    }

    VirtualStockTheme {
        Box(Modifier.fillMaxSize()) {
            when (val screen = state.screen) {
                Screen.Setup -> SetupScreen(onCreate = viewModel::createAccount)
                is Screen.Main -> MainScreen(
                    state = state,
                    viewModel = viewModel,
                    onOpenStock = viewModel::openStock,
                    onOpenSettings = viewModel::openAiSettings
                )
                is Screen.Detail -> DetailScreen(
                    state = state,
                    viewModel = viewModel,
                    code = screen.code
                )
                is Screen.AutoTrade -> AutoTradeScreen(
                    state = state,
                    viewModel = viewModel,
                    code = screen.code
                )
                Screen.Compare -> CompareScreen(
                    state = state,
                    viewModel = viewModel
                )
                Screen.AiReview -> AiReviewScreen(
                    state = state,
                    viewModel = viewModel
                )
                Screen.AiQa -> AiQaScreen(
                    state = state,
                    viewModel = viewModel
                )
                Screen.AiSettings -> AiSettingsScreen(
                    state = state,
                    viewModel = viewModel
                )
                Screen.ModelSelect -> ModelSelectionScreen(
                    state = state,
                    viewModel = viewModel
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 76.dp)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = NightSurface2,
                    contentColor = TextPrimary,
                    actionColor = MaterialTheme.colorScheme.primary,
                    shape = MaterialTheme.shapes.medium
                )
            }

            if (state.ticket != null) {
                OrderTicketSheet(
                    state = state,
                    viewModel = viewModel,
                    ticket = state.ticket!!
                )
            }
        }
    }
}
