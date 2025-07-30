package com.example.nimittam.feature.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nimittam.data.llm.ChatApi
import com.example.nimittam.model.ChatMessage
import com.example.nimittam.util.ModelStorage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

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

            is ChatEvent.ToggleTheme -> {
                _uiState.update { it.copy(isDarkTheme = event.toDark) }
            }

            is ChatEvent.PickModel -> {
                val uri = event.uri
                val name = event.name

                if (uri != null && name != null) {
                    val current = _uiState.value.currentModelName
                    val modelUri = ChatApi.getModelUri()

                    val modelAlreadyLoaded = ChatApi.isReady()
                            && modelUri != null
                            && modelUri == uri
                            && current == name

                    val noModelLoadedYet = !ChatApi.isReady() || modelUri == null || current == null

                    when {
                        modelAlreadyLoaded -> {
                            viewModelScope.launch {
                                _snackbar.emit("✅ Model '$name' is already loaded.")
                            }
                        }

                        noModelLoadedYet -> {
                            // First time loading, no confirmation needed
                            onEvent(ChatEvent.ConfirmModelSwitch(uri, name))
                        }

                        else -> {
                            // A different model is already loaded — ask for confirmation
                            viewModelScope.launch {
                                _confirmSwitchModel.emit(uri to name)
                            }
                        }
                    }
                }
            }


            is ChatEvent.ConfirmModelSwitch -> {
                val ctx = getApplication<Application>()
                val uri = event.uri
                val name = event.name

                _uiState.update {
                    it.copy(
                        isGenerating = true,
                        messages = emptyList()
                    )
                }

                ModelStorage.saveModel(ctx, name, uri.toString())

                viewModelScope.launch {
                    try {
                        ChatApi.stop()
                        ChatApi.clearCachedModel(ctx)
                        CacheUtils.deleteAllCache(ctx)

                        ChatApi.setModelUri(uri, ctx)
                        ChatApi.prepare(ctx)

                        _uiState.update {
                            it.copy(
                                currentModelName = name,
                                isGenerating = false
                            )
                        }

                        _snackbar.emit("✅ Switched to model: $name")
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isGenerating = false) }
                        _snackbar.emit("❌ Failed to load model: ${e.message ?: "Unknown error"}")
                    }
                }
            }

            is ChatEvent.SetPendingImage -> {
                _uiState.update { it.copy(pendingImage = event.uri) }
            }

            ChatEvent.ClearPendingImage -> {
                _uiState.update { it.copy(pendingImage = null) }
            }

            ChatEvent.ResetChat -> {
                val ctx = getApplication<Application>()

                if (!ChatApi.isReady()) {
                    viewModelScope.launch {
                        _snackbar.emit("⚠️ Please load a model before clearing the chat.")
                    }
                    return
                }

                _uiState.update { it.copy(messages = emptyList()) }

                viewModelScope.launch {
                    ChatApi.resetSession(ctx)
                    _snackbar.emit("✅ Chat session reset.")
                }
            }

            ChatEvent.StopGeneration -> {
                ChatApi.stop()
                streamJob?.cancel()
                _uiState.update { it.copy(isGenerating = false) }
            }
        }
    }

    private fun stream(text: String) {
        if (text.isBlank()) return

        if (!ChatApi.isReady()) {
            viewModelScope.launch {
                _snackbar.emit("⚠️ Please load a model before sending a message.")
            }
            return
        }

        if (_uiState.value.isGenerating) {
            viewModelScope.launch {
                _snackbar.emit("⏳ Wait for the current response to finish or tap stop.")
            }
            return
        }

        val ctx = getApplication<Application>()
        val image = _uiState.value.pendingImage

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
            ChatApi.streamPromptResponse(
                context = ctx,
                prompt = text,
                imageUri = image
            ) { chunk ->
                if (chunk.startsWith("Error:")) {
                    launch {
                        _snackbar.emit(chunk)
                    }
                    return@streamPromptResponse
                }

                _uiState.update { state ->
                    val msgs = state.messages.toMutableList()
                    val idx = msgs.indexOfFirst { it is ChatMessage.Assistant && it.id == assistantId }
                    if (idx != -1) {
                        val old = msgs[idx] as ChatMessage.Assistant
                        msgs[idx] = old.copy(text = (old.text ?: "") + chunk)
                    }
                    state.copy(messages = msgs)
                }
            }

            _uiState.update { it.copy(isGenerating = false) }
            streamJob = null
        }
    }

    fun resetChat() {
        onEvent(ChatEvent.ResetChat)
    }

    override fun onCleared() {
        super.onCleared()
        ChatApi.clearCachedModel(getApplication())
    }
}
