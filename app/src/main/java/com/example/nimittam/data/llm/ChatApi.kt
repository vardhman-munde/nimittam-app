package com.example.nimittam.data.llm

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.genai.llminference.GraphOptions
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInference.LlmInferenceOptions
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession.LlmInferenceSessionOptions
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

object ChatApi {

    // Engine and session state
    private var engine: LlmInference? = null
    private var session: LlmInferenceSession? = null
    private var lastVisionEnabled: Boolean = false

    // Model info
    private var modelPath: String? = null
    private var modelUri: Uri? = null

    // Flags
    private val isGenerating = AtomicBoolean(false)
    private val mutex = Mutex()
    @Volatile private var currentJob: Job? = null
    @Volatile private var ready = false

    // Generation settings
    private const val MAX_TOKENS = 1024
    private const val TOP_K = 64
    private const val TOP_P = 0.9f
    private const val TEMPERATURE = 1.0f
    private const val MAX_NUM_IMAGES = 1

    // Public API ------------------------------------------

    suspend fun setModelUri(uri: Uri, context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (modelUri == uri) return@withContext // Avoid redundant loading

            // Delete previous model file if it exists
            modelPath?.let {
                try {
                    File(it).takeIf { f -> f.exists() }?.delete()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            modelUri = uri
            modelPath = null
            ready = false
            closeSessionLocked()
            closeEngineLocked()
        }
    }

    suspend fun prepare(context: Context, enableVision: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureEngineLoadedLocked(context)
            ensureSessionLocked(context, enableVision)
            ready = true
        }
    }

    fun isReady(): Boolean = ready

    fun getModelUri(): Uri? = modelUri

    private fun isVisionModel(): Boolean {
        return modelUri?.toString()?.contains("Gemma-3n", ignoreCase = true) == true
    }

    suspend fun streamPromptResponse(
        context: Context,
        prompt: String,
        imageUri: Uri? = null,
        onChunk: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (!isGenerating.compareAndSet(false, true)) {
            onChunk("Error: Already generating. Please wait.")
            return@withContext
        }

        currentJob = currentCoroutineContext()[Job]

        try {
            // Prevent image use on non-vision models
            if (imageUri != null && !isVisionModel()) {
                onChunk("🚫 Error: The selected model does not support image input.")
                return@withContext
            }

            val mpImage: MPImage? = imageUri?.let { uri ->
                context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
                    ?.let { BitmapImageBuilder(it).build() }
            }

            prepare(context, enableVision = mpImage != null)

            val s = session ?: throw IllegalStateException("LLM session not initialized")

            // Add system prompt first
            val systemPrompt = "You are a helpful assistant. Keep responses short and concise."
            s.addQueryChunk(systemPrompt)

            // Then add user prompt
            if (prompt.isNotBlank()) s.addQueryChunk(prompt)

            // Add image if present
            mpImage?.let { s.addImage(it) }

            val doneSignal = CompletableDeferred<Unit>()

            s.generateResponseAsync { chunk, done ->
                onChunk(chunk)
                if (done && !doneSignal.isCompleted) {
                    doneSignal.complete(Unit)
                }
            }

            try {
                doneSignal.await()
            } catch (ce: CancellationException) {
                s.cancelGenerateResponseAsync()
                throw ce
            }

        } catch (e: CancellationException) {
            onChunk("Error: Cancelled.")
        } catch (e: Exception) {
            onChunk("Error: ${e.message ?: "Unknown"}")
        } finally {
            isGenerating.set(false)
            currentJob = null
        }
    }


    fun stop() {
        currentJob?.cancel()
        try {
            session?.cancelGenerateResponseAsync()
        } catch (_: Exception) { }
        isGenerating.set(false)
    }

    suspend fun resetSession(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeSessionLocked()
            ensureSessionLocked(context, enableVision = false)
        }
    }

    fun clearCachedModel(context: Context) {
        try {
            closeSessionLocked()
            closeEngineLocked()
            modelUri = null
            modelPath = null
            ready = false
            context.cacheDir.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Internal Helpers -------------------------------------

    private suspend fun ensureEngineLoadedLocked(context: Context) {
        if (engine != null) return

        val filePath = modelPath ?: modelUri?.let {
            val file = copyModelToCache(context, it)
            modelPath = file.absolutePath
            file.absolutePath
        } ?: throw IllegalStateException("No model selected.")

        val options = LlmInferenceOptions.builder()
            .setModelPath(filePath)
            .setMaxTokens(MAX_TOKENS)
            .setMaxNumImages(MAX_NUM_IMAGES)
            .build()

        engine = LlmInference.createFromOptions(context, options)
    }

    private fun ensureSessionLocked(context: Context, enableVision: Boolean) {
        val needsNewSession = session == null || (enableVision && !lastVisionEnabled)
        if (!needsNewSession) return

        val eng = engine ?: throw IllegalStateException("LLM engine not initialized")
        closeSessionLocked()

        session = LlmInferenceSession.createFromOptions(
            eng,
            LlmInferenceSessionOptions.builder()
                .setTopK(TOP_K)
                .setTopP(TOP_P)
                .setTemperature(TEMPERATURE)
                .setGraphOptions(
                    GraphOptions.builder()
                        .setEnableVisionModality(enableVision)
                        .build()
                )
                .build()
        )
        lastVisionEnabled = enableVision
    }

    private fun copyModelToCache(context: Context, uri: Uri): File {
        val file = File(context.cacheDir, "custom_model.task")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(file).use { output -> input.copyTo(output) }
        } ?: throw IllegalArgumentException("Failed to read model URI.")
        return file
    }

    private fun closeSessionLocked() {
        try {
            session?.close()
        } catch (_: Exception) {}
        session = null
        lastVisionEnabled = false
    }

    private fun closeEngineLocked() {
        try {
            engine?.close()
        } catch (_: Exception) {}
        engine = null
    }
}
