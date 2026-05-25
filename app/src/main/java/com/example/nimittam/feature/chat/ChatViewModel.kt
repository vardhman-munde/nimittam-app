package com.example.nimittam.feature.chat

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nimittam.context.ContextManager
import com.example.nimittam.data.llm.ChatApi
import com.example.nimittam.data.local.ConversationStorage
import com.example.nimittam.model.ChatMessage
import com.example.nimittam.util.DebugLogger
import com.example.nimittam.util.ImageUtils
import com.example.nimittam.util.ModelStorage
import com.example.nimittam.util.SystemPromptStorage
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
    private val memoryBank = mutableListOf<String>()
    private val processedImageMap = mutableMapOf<String, String?>()

    init {
        DebugLogger.init(app)
        DebugLogger.d("ChatViewModel: Initialized")
        val ctx = getApplication<Application>()
        val savedMemories = ConversationStorage.loadMemories(ctx)
        memoryBank.addAll(savedMemories)
        if (savedMemories.isNotEmpty()) {
            DebugLogger.d("Loaded ${savedMemories.size} saved memory items")
        }
        val systemPrompt = SystemPromptStorage.get(ctx)
        _uiState.update { it.copy(memoryCount = memoryBank.size, systemPrompt = systemPrompt) }
        loadSavedConversation()
        loadModelFromAssets()
    }

    private fun loadSavedConversation() {
        val context = getApplication<Application>()
        val savedMessages = ConversationStorage.load(context)
        if (savedMessages.isNotEmpty()) {
            _uiState.update { it.copy(messages = savedMessages) }
            ChatApi.setInitialHistory(savedMessages)
            ChatApi.setSystemPrompt(buildCombinedSystemPrompt(
                _uiState.value.systemPrompt, memoryBank
            ))
            DebugLogger.d("Loaded ${savedMessages.size} saved messages from storage")
        }
    }

    private fun loadModelFromAssets() {
        val context = getApplication<Application>()
        DebugLogger.d("loadModelFromAssets() called")
        
        viewModelScope.launch {
            try {
                DebugLogger.d("Calling ChatApi.prepare()")
                _uiState.update { it.copy(isGenerating = true) }
                ChatApi.prepare(context)
                
                _uiState.update {
                    it.copy(
                        currentModelName = "Gemma 4 E2B",
                        isGenerating = false
                    )
                }
                DebugLogger.i("Model loaded successfully!")
                emitSnackbar("✅ Model loaded successfully!")
            } catch (e: Exception) {
                DebugLogger.e("Failed to load model: ${e.message}", e)
                _uiState.update { it.copy(isGenerating = false) }
                emitSnackbar("⚠️ Model not found. Use file picker to select model")
            }
        }
    }

    private fun processImages(uris: List<Uri>) {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.Default) {
            val results = mutableMapOf<String, String?>()
            val errors = mutableListOf<String>()
            for (uri in uris) {
                val key = uri.toString()
                val validation = ImageUtils.validateImage(ctx, uri)
                if (!validation.valid) {
                    errors.add(validation.error ?: "Invalid image")
                    results[key] = null
                } else {
                    val path = ImageUtils.compressForInference(ctx, uri)
                    results[key] = path
                }
            }
            processedImageMap.putAll(results)
            _uiState.update {
                it.copy(
                    pendingImages = uris,
                    validationErrors = errors
                )
            }
            if (errors.isNotEmpty()) {
                emitSnackbar("⚠️ ${errors.size} image(s) failed: ${errors.first()}")
            }
        }
    }

    fun onEvent(event: ChatEvent) {
        when (event) {
            is ChatEvent.SendText -> stream(event.text)

            is ChatEvent.ToggleTheme ->
                _uiState.update { it.copy(isDarkTheme = event.toDark) }

            is ChatEvent.PickModel -> handleModelSelection(event.uri, event.name)

            is ChatEvent.ConfirmModelSwitch -> confirmModelSwitch(event.uri, event.name)

            is ChatEvent.SetPendingImages -> processImages(event.uris)

            is ChatEvent.AddPendingImages -> {
                val newUris = event.uris.filter { it.toString() !in processedImageMap }
                if (newUris.isNotEmpty()) {
                    processImages(_uiState.value.pendingImages + newUris)
                }
            }

            is ChatEvent.RemovePendingImage -> {
                val remaining = _uiState.value.pendingImages.filter { it != event.uri }
                processedImageMap.remove(event.uri.toString())
                _uiState.update { it.copy(pendingImages = remaining) }
            }

            ChatEvent.ClearPendingImages -> {
                processedImageMap.clear()
                _uiState.update { it.copy(pendingImages = emptyList(), validationErrors = emptyList()) }
            }

            ChatEvent.ResetChat -> resetChat()

            ChatEvent.StopGeneration -> stopGeneration()

            ChatEvent.ManualPrune -> manualPrune()

            is ChatEvent.EditSystemPrompt -> {
                val ctx = getApplication<Application>()
                SystemPromptStorage.set(ctx, event.prompt)
                _uiState.update { it.copy(systemPrompt = event.prompt) }
            }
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
            it.copy(isGenerating = true, messages = emptyList(), prunedMessageCount = 0, contextUsagePercent = 0)
        }
        memoryBank.clear()
        ConversationStorage.clear(ctx)

        ModelStorage.saveModel(ctx, uri.toString())

        viewModelScope.launch {
            try {
                ChatApi.stop()
                ChatApi.clearCachedModel(ctx)
                ChatApi.setModelUri(uri)
                ChatApi.prepare(ctx)

                _uiState.update {
                    it.copy(currentModelName = name, isGenerating = false)
                }
                emitSnackbar("✅ Switched to model: $name")
            } catch (e: Exception) {
                _uiState.update { it.copy(isGenerating = false) }
                emitSnackbar("❌ Failed to load model: ${e.message ?: "Unknown error"}")
            }
        }
    }

    private fun stream(text: String) {
        DebugLogger.d("stream() called with: '$text'")

        val ctx = getApplication<Application>()
        val pendingImages = _uiState.value.pendingImages

        if (text.isBlank() && pendingImages.isEmpty()) return

        if (!ChatApi.isReady()) {
            DebugLogger.w("Model not ready")
            emitSnackbar("⚠️ Please load a model first.")
            return
        }

        if (_uiState.value.isGenerating) {
            DebugLogger.w("Already generating")
            emitSnackbar("⏳ Wait for current response...")
            return
        }

        val imageFiles = pendingImages.mapNotNull { uri ->
            val key = uri.toString()
            processedImageMap[key] ?: ImageUtils.compressForInference(ctx, uri).also {
                processedImageMap[key] = it
            }
        }

        val firstDisplayUri = pendingImages.firstOrNull()
        val userMsg = ChatMessage.User(
            text = text,
            imageUri = firstDisplayUri,
            processedImagePaths = imageFiles.ifEmpty { null }
        )
        val assistantId = System.nanoTime()
        val assistantMsg = ChatMessage.Assistant(id = assistantId, text = "", imageUri = null)

        DebugLogger.d("Adding messages to UI, isGenerating=true (${imageFiles.size} images)")
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg + assistantMsg,
                pendingImages = emptyList(),
                validationErrors = emptyList(),
                isGenerating = true
            )
        }

        val imageFilesForApi = imageFiles.ifEmpty { null }
        processedImageMap.clear()

        streamJob = viewModelScope.launch {
            DebugLogger.d("Starting LLM inference...")

            ChatApi.streamPromptResponse(ctx, text, imageFilesForApi) { chunk ->
                DebugLogger.d("Got chunk: ${chunk.take(50)}")
                
                if (chunk.startsWith("Error:")) {
                    DebugLogger.e("Error in chunk: $chunk")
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
            }.collect()

            DebugLogger.d("Inference complete, isGenerating=false")
            _uiState.update {
                it.copy(
                    isGenerating = false,
                    contextUsagePercent = ContextManager.getContextUsagePercent(it.messages)
                )
            }
            streamJob = null

            val currentMessages = _uiState.value.messages
            if (ContextManager.isApproachingLimit(currentMessages)) {
                val decision = ContextManager.decide(currentMessages)
                if (decision.shouldPrune && decision.messagesToKeep != null) {
                    DebugLogger.d("Pruning context: dropping ${decision.droppedCount}/${currentMessages.size} messages")

                    decision.droppedMessages?.let { dropped ->
                        val allMemories = ContextManager.extractMemories(dropped, memoryBank)
                        memoryBank.clear()
                        memoryBank.addAll(allMemories)
                        ConversationStorage.saveMemories(ctx, memoryBank)
                        if (memoryBank.isNotEmpty()) {
                            DebugLogger.d("Extracted ${memoryBank.size} memory items from dropped messages")
                        }
                    }

                    _uiState.update {
                        it.copy(
                            messages = decision.messagesToKeep,
                            prunedMessageCount = it.prunedMessageCount + decision.droppedCount,
                            contextUsagePercent = ContextManager.getContextUsagePercent(decision.messagesToKeep),
                            memoryCount = memoryBank.size
                        )
                    }

                    val entries = ChatApi.buildHistoryContents(decision.messagesToKeep)
                    val combinedPrompt = buildCombinedSystemPrompt(
                        _uiState.value.systemPrompt, memoryBank
                    )
                    ChatApi.rebuildConversation(entries, combinedPrompt)
                }
            }

            ConversationStorage.save(ctx, _uiState.value.messages)
        }
    }

    private fun manualPrune() {
        val ctx = getApplication<Application>()
        val currentMessages = _uiState.value.messages
        if (currentMessages.size < 4) {
            emitSnackbar("Not enough messages to prune.")
            return
        }
        val decision = ContextManager.decide(currentMessages)
        if (!decision.shouldPrune || decision.messagesToKeep == null) {
            emitSnackbar("Context usage is within limits.")
            return
        }

        decision.droppedMessages?.let { dropped ->
            val allMemories = ContextManager.extractMemories(dropped, memoryBank)
            memoryBank.clear()
            memoryBank.addAll(allMemories)
            ConversationStorage.saveMemories(ctx, memoryBank)
        }

        _uiState.update {
            it.copy(
                messages = decision.messagesToKeep,
                prunedMessageCount = it.prunedMessageCount + decision.droppedCount,
                contextUsagePercent = ContextManager.getContextUsagePercent(decision.messagesToKeep),
                memoryCount = memoryBank.size
            )
        }

        val entries = ChatApi.buildHistoryContents(decision.messagesToKeep)
        val systemPrompt = _uiState.value.systemPrompt
        val memoryPrompt = ContextManager.buildMemoryPrompt(memoryBank)
        val combinedPrompt = if (memoryPrompt.isNotBlank()) {
            "$systemPrompt\n\n$memoryPrompt"
        } else {
            systemPrompt
        }
        viewModelScope.launch {
            ChatApi.rebuildConversation(entries, combinedPrompt)
        }
        emitSnackbar("Context pruned (dropped ${decision.droppedCount} messages, ${memoryBank.size} memories)")
    }

    private fun buildCombinedSystemPrompt(systemPrompt: String, memoryBank: List<String>): String {
        val memoryPrompt = ContextManager.buildMemoryPrompt(memoryBank)
        return if (memoryPrompt.isNotBlank()) {
            "$systemPrompt\n\n$memoryPrompt"
        } else {
            systemPrompt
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

        val ctx = getApplication<Application>()
        _uiState.update { it.copy(messages = emptyList(), prunedMessageCount = 0, contextUsagePercent = 0) }
        memoryBank.clear()
        processedImageMap.clear()
        ConversationStorage.clear(ctx)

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