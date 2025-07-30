package com.example.nimittam.feature.chat

import android.graphics.Bitmap
import android.net.Uri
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

@Composable
fun ChatRoute(viewModel: ChatViewModel) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showClearDialog by remember { mutableStateOf(false) }
    var showModelSwitchDialog by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    // Collect confirm model switch signal
    LaunchedEffect(Unit) {
        viewModel.confirmSwitchModel.collect { (uri, name) ->
            showModelSwitchDialog = uri to name
        }
    }

    // Collect snackbar messages
    LaunchedEffect(Unit) {
        viewModel.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Model switch confirmation dialog
    showModelSwitchDialog?.let { (uri, name) ->
        AlertDialog(
            onDismissRequest = { showModelSwitchDialog = null },
            title = { Text("Switch Model?") },
            text = { Text("Unload current model and load \"$name\"?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.onEvent(ChatEvent.ConfirmModelSwitch(uri, name))
                    showModelSwitchDialog = null
                }) { Text("Switch") }
            },
            dismissButton = {
                TextButton(onClick = { showModelSwitchDialog = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Chat clear confirmation dialog
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Chat?") },
            text = { Text("This will reset the model session and remove all messages.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    viewModel.resetChat()
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    ChatScreen(
        state = state,
        onEvent = viewModel::onEvent,
        snackbarHostState = snackbarHostState,
        drawerState = drawerState,
        onHamburgerClick = { scope.launch { drawerState.open() } },
        onShowClearDialog = { showClearDialog = true }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    state: ChatUiState,
    onEvent: (ChatEvent) -> Unit,
    snackbarHostState: SnackbarHostState,
    drawerState: DrawerState,
    onHamburgerClick: () -> Unit,
    onShowClearDialog: () -> Unit
) {
    val context = LocalContext.current

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let { onEvent(ChatEvent.SetPendingImage(it)) } }
    )

    val captureImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview(),
        onResult = { bitmap: Bitmap? ->
            bitmap?.let {
                val file = File(context.cacheDir, "captured_${System.currentTimeMillis()}.png")
                file.outputStream().use { output ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    file
                )
                onEvent(ChatEvent.SetPendingImage(uri))
            }
        }
    )

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Spacer(Modifier.height(48.dp))
                Text(
                    text = "Nimittam",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopBar(
                    title = "Nimittam",
                    isDark = state.isDarkTheme,
                    onHamburgerClick = onHamburgerClick,
                    onToggleTheme = { onEvent(ChatEvent.ToggleTheme(it)) },
                    onPickModel = { uri, name ->
                        onEvent(ChatEvent.PickModel(uri, name))
                    },
                    onClearChat = onShowClearDialog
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
                        if (!state.isGenerating) {
                            pickImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    },
                    onCamera = {
                        if (!state.isGenerating) {
                            captureImageLauncher.launch(null)
                        }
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
                items(state.messages, key = { it.id }) { msg ->
                    MessageBubble(message = msg)
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
