package com.example.nimittam.feature.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.nimittam.model.ChatMessage
import com.example.nimittam.ui.theme.BubbleAssistantDark
import com.example.nimittam.ui.theme.BubbleAssistantLight
import com.example.nimittam.ui.theme.BubbleUserDark
import com.example.nimittam.ui.theme.BubbleUserLight
import com.example.nimittam.ui.theme.OnBubbleAssistantDark
import com.example.nimittam.ui.theme.OnBubbleAssistantLight
import com.example.nimittam.ui.theme.OnBubbleUserDark
import com.example.nimittam.ui.theme.OnBubbleUserLight

private val userCorner = RoundedCornerShape(
    topStart = 4.dp, topEnd = 18.dp,
    bottomStart = 18.dp, bottomEnd = 4.dp
)
private val assistantCorner = RoundedCornerShape(
    topStart = 18.dp, topEnd = 4.dp,
    bottomStart = 4.dp, bottomEnd = 18.dp
)

@Composable
fun MessageBubble(message: ChatMessage, isDark: Boolean, isStreaming: Boolean = false) {
    val isUser = message is ChatMessage.User

    val bubbleColor = if (isUser) {
        if (isDark) BubbleUserDark else BubbleUserLight
    } else {
        if (isDark) BubbleAssistantDark else BubbleAssistantLight
    }
    val textColorResolved = if (isUser) {
        if (isDark) OnBubbleUserDark else OnBubbleUserLight
    } else {
        if (isDark) OnBubbleAssistantDark else OnBubbleAssistantLight
    }

    val text = when (message) {
        is ChatMessage.User -> message.text
        is ChatMessage.Assistant -> message.text
    }
    val imageUri = if (message is ChatMessage.User) message.imageUri else null

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        val shape = if (isUser) userCorner else assistantCorner
        Column(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .shadow(
                    elevation = if (isUser) 0.dp else 1.dp,
                    shape = shape,
                    ambientColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.06f),
                    spotColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.08f)
                )
                .clip(shape)
                .background(bubbleColor)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (!text.isNullOrBlank()) {
                val msgIsStreaming = isStreaming && !isUser
                MarkdownMathText(
                    text = text,
                    isDark = isDark,
                    isStreaming = msgIsStreaming,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (imageUri != null) {
                if (!text.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                }
                AsyncImage(
                    model = imageUri,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop
                )
            }
        }
    }
}
