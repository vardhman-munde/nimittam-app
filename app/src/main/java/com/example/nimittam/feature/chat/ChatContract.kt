package com.example.nimittam.feature.chat

import android.net.Uri
import com.example.nimittam.model.ChatMessage

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isDarkTheme: Boolean = false,
    val currentModelName: String? = null,
    val pendingImages: List<Uri> = emptyList(),
    val isGenerating: Boolean = false,
    val prunedMessageCount: Int = 0,
    val contextUsagePercent: Int = 0,
    val memoryCount: Int = 0,
    val systemPrompt: String = "",
    val validationErrors: List<String> = emptyList()
)

sealed interface ChatEvent {
    data class SendText(val text: String) : ChatEvent
    data class ToggleTheme(val toDark: Boolean) : ChatEvent
    data class PickModel(val uri: Uri?, val name: String?) : ChatEvent
    data class ConfirmModelSwitch(val uri: Uri, val name: String) : ChatEvent
    data class SetPendingImages(val uris: List<Uri>) : ChatEvent
    data class AddPendingImages(val uris: List<Uri>) : ChatEvent
    data class RemovePendingImage(val uri: Uri) : ChatEvent
    data class EditSystemPrompt(val prompt: String) : ChatEvent
    object ClearPendingImages : ChatEvent
    object ResetChat : ChatEvent
    object StopGeneration : ChatEvent
    object ManualPrune : ChatEvent
}
