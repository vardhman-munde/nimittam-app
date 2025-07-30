package com.example.nimittam.feature.chat

import android.net.Uri
import com.example.nimittam.model.ChatMessage

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isDarkTheme: Boolean = false,
    val currentModelName: String? = null,
    val pendingImage: Uri? = null,
    val isGenerating: Boolean = false
)

sealed interface ChatEvent {
    data class SendText(val text: String) : ChatEvent
    data class ToggleTheme(val toDark: Boolean) : ChatEvent
    data class PickModel(val uri: Uri?, val name: String?) : ChatEvent
    data class ConfirmModelSwitch(val uri: Uri, val name: String) : ChatEvent
    data class SetPendingImage(val uri: Uri) : ChatEvent
    object ClearPendingImage : ChatEvent
    object ResetChat : ChatEvent
    object StopGeneration : ChatEvent
}
