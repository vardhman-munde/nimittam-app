package com.example.nimittam.feature.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nimittam.CacheUtils
import com.example.nimittam.data.llm.ChatApi
import com.example.nimittam.model.ChatMessage
import com.example.nimittam.util.ModelStorage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>()
    val snackbar: SharedFlow<String> = _snackbar.asSharedFlow()

    private val _confirmSwitchModel = MutableSharedFlow<Pair<Uri, String>>()
    val confirmSwitchModel: SharedFlow<Pair<Uri, String>> = _confirmSwitchModel.asSharedFlow()

    private var streamJob: Job? = null

    fun onEvent(event: ChatEvent) {
        when (event) {
            is ChatEvent.SendText -> stream(event.text)

            is ChatEvent.ToggleTheme ->
                _uiState.update { it.copy(isDarkTheme = event.toDark) }

            is ChatEvent.PickModel -> handleModelSelection(event.uri, event.name)

            is ChatEvent.ConfirmModelSwitch -> confirmModelSwitch(event.uri, event.name)

            is ChatEvent.SetPendingImage ->
                _uiState.update { it.copy(pendingImage = event.uri) }

            ChatEvent.ClearPendingImage ->
                _uiState.update { it.copy(pendingImage = null) }

            ChatEvent.ResetChat -> resetChat()

            ChatEvent.StopGeneration -> stopGeneration()
        }
    }

    private fun handleModelSelection(uri: Uri?, name: String?) {
        if (uri == null || name == null) return

        val currentName = _uiState.value.currentModelName
        val currentUri = ChatApi.getModelUri()

        when {
            ChatApi.isReady() && currentUri == uri && currentName == name -> {
                emitSnackbar("✅ Model '$name' is already loaded.")
            }

            !ChatApi.isReady() || currentUri == null || currentName == null -> {
                onEvent(ChatEvent.ConfirmModelSwitch(uri, name))
            }

            else -> {
                viewModelScope.launch { _confirmSwitchModel.emit(uri to name) }
            }
        }
    }

    private fun confirmModelSwitch(uri: Uri, name: String) {
        val ctx = getApplication<Application>()

        _uiState.update {
            it.copy(isGenerating = true, messages = emptyList())
        }

        ModelStorage.saveModel(ctx, name, uri.toString())

        viewModelScope.launch {
            val result = runCatching {
                ChatApi.stop()
                ChatApi.clearCachedModel(ctx)
                CacheUtils.deleteAllCache(ctx)
                ChatApi.setModelUri(uri)
                ChatApi.prepare(ctx)
            }

            result.onSuccess {
                _uiState.update {
                    it.copy(currentModelName = name, isGenerating = false)
                }
                emitSnackbar("✅ Switched to model: $name")
            }.onFailure { e ->
                _uiState.update { it.copy(isGenerating = false) }
                emitSnackbar("❌ Failed to load model: ${e.message ?: "Unknown error"}")
            }
        }
    }

    private fun stream(text: String) {
        if (text.isBlank()) return

        val ctx = getApplication<Application>()
        val image = _uiState.value.pendingImage

        if (!ChatApi.isReady()) {
            emitSnackbar("⚠️ Please load a model before sending a message.")
            return
        }

        if (_uiState.value.isGenerating) {
            emitSnackbar("⏳ Wait for the current response to finish or tap stop.")
            return
        }

        val userMsg = ChatMessage.User(text = text, imageUri = image)
        val assistantId = System.nanoTime()
        val assistantMsg = ChatMessage.Assistant(id = assistantId, text = "", imageUri = null)

        _uiState.update {
            it.copy(
                messages = it.messages + userMsg + assistantMsg,
                pendingImage = null,
                isGenerating = true
            )
        }

        streamJob = viewModelScope.launch {
            ChatApi.streamPromptResponse(ctx, text, image) { chunk ->
                if (chunk.startsWith("Error:")) {
                    emitSnackbar(chunk)
                    return@streamPromptResponse
                }

                _uiState.update { state ->
                    val updatedMessages = state.messages.toMutableList()
                    val idx = updatedMessages.indexOfFirst {
                        it is ChatMessage.Assistant && it.id == assistantId
                    }

                    if (idx != -1) {
                        val assistant = updatedMessages[idx] as ChatMessage.Assistant
                        updatedMessages[idx] = assistant.copy(
                            text = (assistant.text ?: "") + chunk
                        )
                    }

                    state.copy(messages = updatedMessages)
                }
            }

            _uiState.update { it.copy(isGenerating = false) }
            streamJob = null
        }
    }

    private fun stopGeneration() {
        ChatApi.stop()
        streamJob?.cancel()
        _uiState.update { it.copy(isGenerating = false) }
    }

    fun resetChat() {
        if (!ChatApi.isReady()) {
            emitSnackbar("⚠️ Please load a model before clearing the chat.")
            return
        }

        _uiState.update { it.copy(messages = emptyList()) }

        viewModelScope.launch {
            ChatApi.resetSession()
            emitSnackbar("✅ Chat session reset.")
        }
    }

    private fun emitSnackbar(message: String) {
        viewModelScope.launch { _snackbar.emit(message) }
    }

    override fun onCleared() {
        ChatApi.clearCachedModel(getApplication())
        super.onCleared()
    }
}
