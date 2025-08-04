package com.example.nimittam.data.llm

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.ContentProviderCompat.requireContext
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
import com.example.nimittam.util.ModelStorage.getFileNameFromUri

object ChatApi {

    private var engine: LlmInference? = null
    private var session: LlmInferenceSession? = null
    private var lastVisionEnabled = false

    private var modelPath: String? = null
    private var modelUri: Uri? = null

    private val isGenerating = AtomicBoolean(false)
    private val mutex = Mutex()
    @Volatile private var currentJob: Job? = null
    @Volatile private var ready = false

    private const val MAX_TOKENS = 1024
    private const val TOP_K = 64
    private const val TOP_P = 0.9f
    private const val TEMPERATURE = 1.0f
    private const val MAX_NUM_IMAGES = 1

    suspend fun setModelUri(uri: Uri) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (modelUri == uri) return@withContext

            modelPath?.let { path ->
                runCatching { File(path).delete() }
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
            ensureSessionLocked(enableVision)
            ready = true
        }
    }

    fun isReady(): Boolean = ready

    fun getModelUri(): Uri? = modelUri

    private fun isVisionModel(context: Context): Boolean {
        val filename = getFileNameFromUri(context = context, uri = modelUri!!)
        return filename.contains("Gemma-3n", ignoreCase = true) == true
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

        currentJob = coroutineContext[Job]

        try {
            if (imageUri != null && !isVisionModel(context)) {
                onChunk("🚫 Error: The selected model does not support image input.")
                return@withContext
            }

            val mpImage: MPImage? = imageUri?.let { uri ->
                context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream)
                    ?.let { BitmapImageBuilder(it).build() }
            }

            prepare(context, enableVision = mpImage != null)

            val currentSession = session ?: error("LLM session not initialized")

            currentSession.addQueryChunk("You are a helpful assistant running entirely on the user's local device, completely offline. Provide short, concise and relevant responses.")
            if (prompt.isNotBlank()) currentSession.addQueryChunk(prompt)
            mpImage?.let { currentSession.addImage(it) }

            val doneSignal = CompletableDeferred<Unit>()

            currentSession.generateResponseAsync { chunk, done ->
                onChunk(chunk)
                if (done && !doneSignal.isCompleted) doneSignal.complete(Unit)
            }

            doneSignal.await()
        } catch (_: CancellationException) {
            session?.cancelGenerateResponseAsync()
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
        runCatching { session?.cancelGenerateResponseAsync() }
        isGenerating.set(false)
    }

    suspend fun resetSession() = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeSessionLocked()
            ensureSessionLocked(enableVision = false)
        }
    }


    fun clearCachedModel(context: Context) {
        closeSessionLocked()
        closeEngineLocked()
        modelUri = null
        modelPath = null
        ready = false
        context.cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun ensureEngineLoadedLocked(context: Context) {
        if (engine != null) return

        val path = modelPath ?: modelUri?.let {
            val file = copyModelToCache(context, it)
            modelPath = file.absolutePath
            file.absolutePath
        } ?: error("No model selected.")

        val options = LlmInferenceOptions.builder()
            .setModelPath(path)
            .setMaxTokens(MAX_TOKENS)
            .setMaxNumImages(MAX_NUM_IMAGES)
            .build()

        engine = LlmInference.createFromOptions(context, options)
    }


    private fun ensureSessionLocked(enableVision: Boolean) {
        val requiresNewSession = session == null || (enableVision && !lastVisionEnabled)
        if (!requiresNewSession) return

        val eng = engine ?: error("LLM engine not initialized")
        closeSessionLocked()

        val graphOptions = GraphOptions.builder()
            .setEnableVisionModality(enableVision)
            .build()

        session = LlmInferenceSession.createFromOptions(
            eng,
            LlmInferenceSessionOptions.builder()
                .setTopK(TOP_K)
                .setTopP(TOP_P)
                .setTemperature(TEMPERATURE)
                .setGraphOptions(graphOptions)
                .build()
        )
        lastVisionEnabled = enableVision
    }

    private fun copyModelToCache(context: Context, uri: Uri): File {
        val file = File(context.cacheDir, "custom_model.task")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(file).use { output -> input.copyTo(output) }
        } ?: error("Failed to read model URI.")
        return file
    }

    private fun closeSessionLocked() {
        runCatching { session?.close() }
        session = null
        lastVisionEnabled = false
    }

    private fun closeEngineLocked() {
        runCatching { engine?.close() }
        engine = null
    }
}
