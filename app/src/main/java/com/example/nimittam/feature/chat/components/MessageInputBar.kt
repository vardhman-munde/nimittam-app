package com.example.nimittam.feature.chat.components

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter

@Composable
fun MessageInputBar(
    pendingImage: Uri?,
    isGenerating: Boolean,
    onRemovePending: () -> Unit,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onAddImage: () -> Unit,
    onCamera: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var value by remember { mutableStateOf(TextFieldValue("")) }

    Surface(tonalElevation = 2.dp) {
        Column {
            // Image preview chip
            pendingImage?.let {
                AssistChip(
                    onClick = {}, // No action on click
                    label = { Text("Image attached") },
                    leadingIcon = {
                        Image(
                            painter = rememberAsyncImagePainter(it),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = onRemovePending) {
                            Icon(Icons.Default.Close, contentDescription = "Remove image")
                        }
                    },
                    modifier = Modifier.padding(start = 12.dp, top = 8.dp)
                )
            }

            // Input row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onAddImage, enabled = !isGenerating) {
                    Icon(Icons.Default.Add, contentDescription = "Add image")
                }

                IconButton(onClick = onCamera, enabled = !isGenerating) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Camera")
                }

                TextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = { Text("Message Nimittam…") },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    maxLines = 5,
                    enabled = !isGenerating,
                    keyboardActions = KeyboardActions(onDone = {
                        val text = value.text.trim()
                        if (text.isNotBlank()) {
                            onSend(text)
                            value = TextFieldValue("")
                            focusManager.clearFocus()
                        }
                    })
                )

                IconButton(
                    onClick = {
                        if (isGenerating) {
                            onStop()
                        } else {
                            val text = value.text.trim()
                            if (text.isNotBlank()) {
                                onSend(text)
                                value = TextFieldValue("")
                                focusManager.clearFocus()
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (isGenerating) Icons.Default.Stop else Icons.Default.Send,
                        contentDescription = if (isGenerating) "Stop" else "Send"
                    )
                }
            }
        }
    }
}
