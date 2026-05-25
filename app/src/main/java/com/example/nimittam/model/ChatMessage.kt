package com.example.nimittam.model

import android.net.Uri

sealed interface ChatMessage {
    val id: Long
    val timestamp: Long

    data class User(
        override val id: Long = System.nanoTime(),
        override val timestamp: Long = System.currentTimeMillis(),
        val text: String? = null,
        val imageUri: Uri? = null,
        val processedImagePaths: List<String>? = null
    ) : ChatMessage

    data class Assistant(
        override val id: Long = System.nanoTime(),
        override val timestamp: Long = System.currentTimeMillis(),
        val text: String? = null,
        val imageUri: Uri? = null
    ) : ChatMessage
}
