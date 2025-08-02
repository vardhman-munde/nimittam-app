package com.example.nimittam.feature.chat

import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.media.MediaScannerConnection
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.nimittam.feature.chat.components.MessageBubble
import com.example.nimittam.feature.chat.components.MessageInputBar
import com.example.nimittam.feature.chat.components.TopBar
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

@Composable
fun ChatRoute(viewModel: ChatViewModel) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    var showClearDialog by remember { mutableStateOf(false) }
    var showModelSwitchDialog by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    LaunchedEffect(Unit) {
        launch {
            viewModel.confirmSwitchModel.collect { (uri, name) ->
                showModelSwitchDialog = uri to name
            }
        }
        launch {
            viewModel.snackbar.collect { msg ->
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    showModelSwitchDialog?.let { (uri, name) ->
        ConfirmDialog(
            title = "Switch Model?",
            text = "Unload current model and load \"$name\"?",
            confirmText = "Switch",
            onConfirm = {
                viewModel.onEvent(ChatEvent.ConfirmModelSwitch(uri, name))
                showModelSwitchDialog = null
            },
            onDismiss = { showModelSwitchDialog = null }
        )
    }

    if (showClearDialog) {
        ConfirmDialog(
            title = "Clear Chat?",
            text = "This will reset the model session and remove all messages.",
            confirmText = "Clear",
            onConfirm = {
                showClearDialog = false
                viewModel.resetChat()
            },
            onDismiss = { showClearDialog = false }
        )
    }

    ChatScreen(
        state = state,
        onEvent = viewModel::onEvent,
        snackbarHostState = snackbarHostState,
        onShowClearDialog = { showClearDialog = true }
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    snackbarHostState: SnackbarHostState,
    onShowClearDialog: () -> Unit
) {
    val context = LocalContext.current

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { it?.let { uri -> onEvent(ChatEvent.SetPendingImage(uri)) } }
    )

    val captureImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview(),
        onResult = { bitmap: Bitmap? ->
            bitmap?.let {
                val filename = "captured_${System.currentTimeMillis()}.png"
                val cacheFile = File(context.cacheDir, filename).apply {
                    FileOutputStream(this).use { out ->
                        it.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    cacheFile
                )
                onEvent(ChatEvent.SetPendingImage(uri))

                val galleryFile = File(
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Nimittam"),
                    filename
                ).apply {
                    parentFile?.mkdirs()
                    cacheFile.copyTo(this, overwrite = true)
                }

                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(galleryFile.absolutePath),
                    arrayOf("image/png"),
                    null
                )
            }
        }
    )

    Scaffold(
        topBar = {
            TopBar(
                title = "Nimittam",
                isDark = state.isDarkTheme,
                onToggleTheme = { onEvent(ChatEvent.ToggleTheme(it)) },
                onPickModel = { uri, name -> onEvent(ChatEvent.PickModel(uri, name)) },
                onClearChat = onShowClearDialog,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            MessageInputBar(
                pendingImage = state.pendingImage,
                isGenerating = state.isGenerating,
                onRemovePending = { onEvent(ChatEvent.ClearPendingImage) },
                onSend = { onEvent(ChatEvent.SendText(it)) },
                onStop = { onEvent(ChatEvent.StopGeneration) },
                onAddImage = {
                    if (!state.isGenerating) pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onCamera = {
                    if (!state.isGenerating) captureImageLauncher.launch(null)
                }
            )
        },
        modifier = Modifier.padding(WindowInsets.systemBars.asPaddingValues())
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(12.dp),
        ) {
            items(state.messages, key = { it.id }) {
                MessageBubble(message = it)
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}