package com.example.nimittam

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.nimittam.ui.theme.NimittamTheme
import com.example.nimittam.feature.chat.ChatRoute
import com.example.nimittam.feature.chat.ChatViewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue


@Composable
fun NimittamApp(
    vm: ChatViewModel = viewModel()
) {
    val uiState by vm.uiState.collectAsState()

    NimittamTheme(darkTheme = uiState.isDarkTheme) {
        ChatRoute(viewModel = vm)
    }
}
