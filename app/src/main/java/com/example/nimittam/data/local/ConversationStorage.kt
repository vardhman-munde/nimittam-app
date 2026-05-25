package com.example.nimittam.data.local

import android.content.Context
import android.net.Uri
import com.example.nimittam.model.ChatMessage
import com.example.nimittam.util.DebugLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object ConversationStorage {

    private const val FILE_NAME = "conversation_history.json"
    private const val MEMORIES_FILE = "extracted_memories.json"
    private const val TAG = "ConversationStorage"

    fun save(context: Context, messages: List<ChatMessage>) {
        try {
            val jsonArray = JSONArray()
            for (msg in messages) {
                val obj = JSONObject()
                obj.put("id", msg.id)
                obj.put("timestamp", msg.timestamp)
                when (msg) {
                    is ChatMessage.User -> {
                        obj.put("role", "user")
                        obj.put("text", msg.text ?: "")
                        if (msg.imageUri != null) {
                            obj.put("image_uri", msg.imageUri.toString())
                        }
                        if (!msg.processedImagePaths.isNullOrEmpty()) {
                            obj.put("processed_image_paths", JSONArray(msg.processedImagePaths))
                        }
                    }
                    is ChatMessage.Assistant -> {
                        obj.put("role", "assistant")
                        obj.put("text", msg.text ?: "")
                    }
                }
                jsonArray.put(obj)
            }

            context.openFileOutput(FILE_NAME, Context.MODE_PRIVATE).use { stream ->
                stream.write(jsonArray.toString(2).encodeToByteArray())
            }
            DebugLogger.d("$TAG: Saved ${messages.size} messages")
        } catch (e: Exception) {
            DebugLogger.e("$TAG: Failed to save: ${e.message}", e)
        }
    }

    fun load(context: Context): List<ChatMessage> {
        try {
            val file = File(context.filesDir, FILE_NAME)
            if (!file.exists()) return emptyList()

            val jsonString = file.readText()
            val jsonArray = JSONArray(jsonString)
            val messages = mutableListOf<ChatMessage>()

            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val id = obj.getLong("id")
                val timestamp = obj.getLong("timestamp")
                val role = obj.getString("role")
                val text = if (obj.has("text")) obj.getString("text") else null

                val msg = when (role) {
                    "user" -> {
                        val imageUriStr = if (obj.has("image_uri")) obj.optString("image_uri", "") else null
                        val imageUri = imageUriStr?.let { Uri.parse(it) }
                        val pathsArray = obj.optJSONArray("processed_image_paths")
                        val processedPaths = if (pathsArray != null) {
                            (0 until pathsArray.length()).map { pathsArray.getString(it) }
                        } else null
                        ChatMessage.User(
                            id = id, timestamp = timestamp, text = text,
                            imageUri = imageUri,
                            processedImagePaths = processedPaths?.ifEmpty { null }
                        )
                    }
                    "assistant" -> ChatMessage.Assistant(id = id, timestamp = timestamp, text = text)
                    else -> continue
                }
                messages.add(msg)
            }

            DebugLogger.d("$TAG: Loaded ${messages.size} messages")
            return messages
        } catch (e: Exception) {
            DebugLogger.e("$TAG: Failed to load: ${e.message}", e)
            return emptyList()
        }
    }

    fun saveMemories(context: Context, memories: List<String>) {
        try {
            val jsonArray = JSONArray(memories)
            context.openFileOutput(MEMORIES_FILE, Context.MODE_PRIVATE).use { stream ->
                stream.write(jsonArray.toString(2).encodeToByteArray())
            }
            if (memories.isNotEmpty()) {
                DebugLogger.d("$TAG: Saved ${memories.size} memory items")
            }
        } catch (e: Exception) {
            DebugLogger.e("$TAG: Failed to save memories: ${e.message}", e)
        }
    }

    fun loadMemories(context: Context): List<String> {
        try {
            val file = File(context.filesDir, MEMORIES_FILE)
            if (!file.exists()) return emptyList()
            val jsonString = file.readText()
            val jsonArray = JSONArray(jsonString)
            val memories = (0 until jsonArray.length()).map { jsonArray.getString(it) }
            if (memories.isNotEmpty()) {
                DebugLogger.d("$TAG: Loaded ${memories.size} memory items")
            }
            return memories
        } catch (e: Exception) {
            DebugLogger.e("$TAG: Failed to load memories: ${e.message}", e)
            return emptyList()
        }
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
        File(context.filesDir, MEMORIES_FILE).delete()
        DebugLogger.d("$TAG: Cleared all stored data")
    }

    fun clearMemories(context: Context) {
        File(context.filesDir, MEMORIES_FILE).delete()
    }

    fun exists(context: Context): Boolean =
        File(context.filesDir, FILE_NAME).exists()
}
