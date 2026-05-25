package com.example.nimittam.data.llm

import android.content.Context
import android.net.Uri
import com.example.nimittam.model.ChatMessage
import com.example.nimittam.util.DebugLogger
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

object ChatApi {

    private const val TAG = "ChatApi"

    data class HistoryEntry(
        val imagePaths: List<String>?,
        val userText: String,
        val assistantText: String
    )

    private var engine: Engine? = null
    private var conversation: com.google.ai.edge.litertlm.Conversation? = null
    private var modelPath: String? = null
    private var modelUri: Uri? = null
    private var pendingHistory: List<ChatMessage>? = null
    private var pendingSystemPrompt: String = ""

    private val isGenerating = AtomicBoolean(false)
    @Volatile var ready = false
        private set

    private val maxNumTokens = 8192

    fun getMaxContextTokens(): Int = maxNumTokens

    private val samplerConfig = SamplerConfig(
        temperature = 0.7,
        topK = 40,
        topP = 0.95
    )

    fun initLogger(context: Context) {
        try {
            DebugLogger.init(context)
            DebugLogger.d("ChatApi: Logger initialized")
        } catch (_: Exception) { }
    }

    suspend fun setModelUri(uri: Uri) = withContext(Dispatchers.IO) {
        DebugLogger.d("setModelUri called: $uri")
        modelUri = uri
        modelPath = null
        ready = false
    }

    suspend fun prepare(context: Context) = withContext(Dispatchers.IO) {
        DebugLogger.d("prepare() called")
        close()

        val path = if (modelUri != null) {
            DebugLogger.d("Loading from URI: $modelUri")
            copyModelFromUri(context, modelUri!!)
        } else {
            try {
                copyModelFromAssets(context)
            } catch (e: Exception) {
                DebugLogger.e("Model not found in assets: ${e.message}")
                throw IllegalStateException("Model not found. Please select model.")
            }
        }

        modelPath = path
        DebugLogger.d("Model path: $path")
        DebugLogger.d("File size: ${File(path).length()} bytes")

        DebugLogger.d("Initializing engine with CPU backend (GPU has no OpenCL)...")
        val newEngine = tryInitializeEngine(path, context, Backend.CPU())
            ?: run {
                DebugLogger.e("CPU backend also failed")
                throw IllegalStateException("Failed to initialize model with CPU")
            }

        engine = newEngine
        ready = true
        DebugLogger.i("Model ready! Engine: $engine")

        val history = pendingHistory
        if (history != null && history.size >= 2) {
            val entries = buildHistoryContents(history)
            if (entries.isNotEmpty()) {
                try {
                    val initialMessages = entries.flatMap { entry ->
                        val contents = mutableListOf<Content>()
                        entry.imagePaths?.forEach { path ->
                            if (File(path).exists()) {
                                contents.add(Content.ImageFile(path))
                            }
                        }
                        if (entry.userText.isNotBlank()) {
                            contents.add(Content.Text(entry.userText))
                        }
                        listOf(
                            Message.user(Contents.of(contents)),
                            Message.model(entry.assistantText)
                        )
                    }
                    val systemInstruction = if (pendingSystemPrompt.isNotBlank()) {
                        Contents.of(pendingSystemPrompt)
                    } else null
                    conversation = newEngine.createConversation(
                        ConversationConfig(
                            systemInstruction = systemInstruction,
                            initialMessages = initialMessages,
                            samplerConfig = samplerConfig
                        )
                    )
                    DebugLogger.d("Conversation created with ${entries.size} history entries and system prompt")
                } catch (e: Exception) {
                    DebugLogger.e("Failed to create conversation with history: ${e.message}", e)
                }
            }
            pendingHistory = null
            pendingSystemPrompt = ""
        }
    }

    private fun tryInitializeEngine(path: String, context: Context, backend: Backend): Engine? {
        val backendName = if (backend is Backend.GPU) "GPU" else "CPU"
        DebugLogger.d("Trying $backendName backend...")

        return try {
            val config = EngineConfig(
                modelPath = path,
                backend = backend,
                visionBackend = backend,
                maxNumTokens = maxNumTokens,
                cacheDir = context.cacheDir.absolutePath
            )

            DebugLogger.d("Creating Engine with config...")
            val eng = Engine(config)

            DebugLogger.d("Initializing engine...")
            eng.initialize()

            DebugLogger.i("$backendName backend initialized successfully!")
            eng
        } catch (e: Exception) {
            DebugLogger.e("$backendName failed: ${e.message}", e)
            null
        }
    }

    private val EXPECTED_MODEL_SIZE = 2_500_000_000L

    private fun copyModelFromAssets(context: Context): String {
        val cachedModel = File(context.cacheDir, "model.litertlm")
        if (cachedModel.exists()) {
            if (cachedModel.length() < EXPECTED_MODEL_SIZE) {
                DebugLogger.w("Cached model is too small: ${cachedModel.length()} bytes, expected ~2.6GB. Re-copying...")
                cachedModel.delete()
            } else {
                DebugLogger.d("Using cached model: ${cachedModel.absolutePath}")
                return cachedModel.absolutePath
            }
        }

        val assetName = "gemma_4_e2b_it.litertlm"
        try {
            context.assets.open(assetName).use { input ->
                FileOutputStream(cachedModel).use { output ->
                    input.copyTo(output)
                }
            }
            DebugLogger.d("Copied model from assets: ${cachedModel.absolutePath}")
            return cachedModel.absolutePath
        } catch (e: Exception) {
            DebugLogger.e("Failed to copy from assets: ${e.message}")
        }

        val downloadFile = File("/sdcard/Download/gemma-4-E2B-it.litertlm")
        if (downloadFile.exists() && downloadFile.length() >= EXPECTED_MODEL_SIZE) {
            DebugLogger.d("Copying model from Downloads folder...")
            downloadFile.inputStream().use { input ->
                FileOutputStream(cachedModel).use { output ->
                    input.copyTo(output)
                }
            }
            DebugLogger.d("Copied model from Downloads: ${cachedModel.absolutePath}")
            return cachedModel.absolutePath
        }

        throw IllegalStateException("Model not found in assets or Downloads folder.")
    }

    private fun copyModelFromUri(context: Context, uri: Uri): String {
        val cachedModel = File(context.cacheDir, "model.litertlm")

        if (cachedModel.exists()) {
            DebugLogger.d("Using cached model: ${cachedModel.absolutePath}")
            return cachedModel.absolutePath
        }

        return try {
            DebugLogger.d("Copying from URI to cache...")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(cachedModel).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Failed to open model file")

            DebugLogger.d("Copied model: ${cachedModel.absolutePath}, size: ${cachedModel.length()}")
            cachedModel.absolutePath
        } catch (e: Exception) {
            DebugLogger.e("Failed to copy from URI: ${e.message}", e)
            throw IllegalStateException("Failed to read model file: ${e.message}")
        }
    }

    fun setInitialHistory(messages: List<ChatMessage>) {
        pendingHistory = messages
    }

    fun setSystemPrompt(prompt: String) {
        pendingSystemPrompt = prompt
    }

    fun isReady(): Boolean = ready

    fun getModelUri(): Uri? = modelUri

    fun streamPromptResponse(
        context: Context,
        prompt: String,
        imageFiles: List<String>? = null,
        onChunk: (String) -> Unit
    ): Flow<String> = flow {
        DebugLogger.d("streamPromptResponse called, ready=$ready, engine=${engine != null}")

        if (!isGenerating.compareAndSet(false, true)) {
            DebugLogger.w("Already generating")
            emit("Error: Already generating.")
            return@flow
        }

        if (!ready || engine == null) {
            DebugLogger.e("Model not ready")
            emit("Error: Model not loaded.")
            isGenerating.set(false)
            return@flow
        }

        try {
            val eng = engine
            if (eng == null) {
                emit("Error: Engine is null")
                return@flow
            }

            val conv = conversation ?: run {
                DebugLogger.d("Creating conversation (lazy init)...")
                eng.createConversation().also {
                    conversation = it
                    DebugLogger.d("Conversation created")
                }
            }

            DebugLogger.d("Sending prompt via streaming...")

            val contents = mutableListOf<Content>()
            imageFiles?.forEach { path ->
                if (File(path).exists()) {
                    contents.add(Content.ImageFile(path))
                } else {
                    DebugLogger.w("Image file not found: $path")
                }
            }
            if (prompt.isNotBlank()) {
                contents.add(Content.Text(prompt))
            }

            DebugLogger.d("Sending ${contents.size} content items (${imageFiles?.size ?: 0} images)")

            conv.sendMessageAsync(Contents.of(*contents.toTypedArray()))
                .catch { e ->
                    DebugLogger.e("Stream error: ${e.message}", e)
                    val msg = "Error: ${e.message?.take(100) ?: "Unknown"}"
                    onChunk(msg)
                    emit(msg)
                }
                .collect { message ->
                    val text = message.toString()
                    onChunk(text)
                    emit(text)
                }

        } catch (e: Throwable) {
            DebugLogger.e("Fatal error: ${e.message}", e)
            val msg = "Error: ${e.message?.take(100)}"
            onChunk(msg)
            emit(msg)
        } finally {
            isGenerating.set(false)
            DebugLogger.d("Generation complete")
        }
    }.flowOn(Dispatchers.IO)

    fun stop() {
        DebugLogger.d("stop() called")
        isGenerating.set(false)
    }

    suspend fun rebuildConversation(
        entries: List<HistoryEntry>,
        systemInstruction: String = ""
    ) {
        if (entries.isEmpty()) return
        withContext(Dispatchers.IO) {
            DebugLogger.d("Rebuilding conversation with ${entries.size} history entries")
            if (systemInstruction.isNotBlank()) {
                DebugLogger.d("System instruction: ${systemInstruction.take(80)}...")
            }
            try {
                conversation?.close()
            } catch (_: Exception) { }
            conversation = null

            val initialMessages = entries.flatMap { entry ->
                val contents = mutableListOf<Content>()
                entry.imagePaths?.forEach { path ->
                    if (File(path).exists()) {
                        contents.add(Content.ImageFile(path))
                    }
                }
                if (entry.userText.isNotBlank()) {
                    contents.add(Content.Text(entry.userText))
                }
                listOf(
                    Message.user(Contents.of(contents)),
                    Message.model(entry.assistantText)
                )
            }

            try {
                val config = ConversationConfig(
                    systemInstruction = if (systemInstruction.isNotBlank()) {
                        Contents.of(systemInstruction)
                    } else null,
                    initialMessages = initialMessages,
                    samplerConfig = samplerConfig
                )
                conversation = engine?.createConversation(config)
                DebugLogger.d("Conversation rebuilt successfully")
            } catch (e: Exception) {
                DebugLogger.e("Failed to rebuild conversation: ${e.message}", e)
                conversation = engine?.createConversation()
            }
        }
    }

    fun buildHistoryContents(messages: List<ChatMessage>): List<HistoryEntry> {
        val entries = mutableListOf<HistoryEntry>()
        var i = 0
        while (i < messages.size - 1) {
            val curr = messages[i]
            val next = messages[i + 1]
            if (curr is ChatMessage.User && next is ChatMessage.Assistant) {
                val imagePaths = curr.processedImagePaths?.filter { File(it).exists() }
                    ?.ifEmpty { null }
                entries.add(HistoryEntry(
                    imagePaths = imagePaths,
                    userText = curr.text ?: "",
                    assistantText = next.text ?: ""
                ))
                i += 2
            } else {
                i += 1
            }
        }
        return entries
    }

    fun buildHistoryPairs(messages: List<ChatMessage>): List<Pair<String, String>> {
        val pairs = mutableListOf<Pair<String, String>>()
        var i = 0
        while (i < messages.size - 1) {
            val curr = messages[i]
            val next = messages[i + 1]
            if (curr is ChatMessage.User && next is ChatMessage.Assistant) {
                pairs.add((curr.text ?: "") to (next.text ?: ""))
                i += 2
            } else {
                i += 1
            }
        }
        return pairs
    }

    suspend fun resetSession() = withContext(Dispatchers.IO) {
        DebugLogger.d("resetSession() called")
        try {
            conversation?.close()
        } catch (_: Exception) { }
        conversation = null
    }

    fun clearCachedModel(context: Context) {
        DebugLogger.d("clearCachedModel() called")
        close()
        modelPath = null
        modelUri = null
        ready = false
        File(context.cacheDir, "model.litertlm").delete()
    }

    private fun close() {
        try {
            DebugLogger.d("Closing conversation...")
            conversation?.close()
            conversation = null
        } catch (_: Exception) { }

        try {
            DebugLogger.d("Closing engine...")
            engine?.close()
            engine = null
        } catch (_: Exception) { }

        // Force garbage collection to release native memory held by the engine
        System.gc()
        System.runFinalization()
        System.gc()
    }
}
