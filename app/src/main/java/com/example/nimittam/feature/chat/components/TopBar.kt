package com.example.nimittam.feature.chat.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.example.nimittam.util.ModelStorage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
    title: String,
    isDark: Boolean,
    onHamburgerClick: () -> Unit,
    onToggleTheme: (Boolean) -> Unit,
    onPickModel: (Uri?, String?) -> Unit,
    onClearChat: () -> Unit,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var modelDropdownExpanded by remember { mutableStateOf(false) }
    var savedModels by remember { mutableStateOf(ModelStorage.getSavedModels(context)) }

    // Picker for model files
    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: SecurityException) {
                    e.printStackTrace()
                }

                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Unnamed.task"
                ModelStorage.saveModel(context, name, uri.toString())
                savedModels = ModelStorage.getSavedModels(context)
                onPickModel(uri, name)
            }
        }
    )

    TopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { modelDropdownExpanded = true }
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = "Select Model"
                )

                DropdownMenu(
                    expanded = modelDropdownExpanded,
                    onDismissRequest = { modelDropdownExpanded = false }
                ) {
                    val availableModels = savedModels.filter { (name, uriStr) ->
                        val uri = uriStr.toUri()
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.close()
                            true
                        }.getOrElse {
                            ModelStorage.removeModel(context, name)
                            false
                        }
                    }

                    if (availableModels.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No saved models") },
                            onClick = { modelDropdownExpanded = false },
                            enabled = false
                        )
                    } else {
                        availableModels.forEach { (name, uriStr) ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = {
                                    modelDropdownExpanded = false
                                    onPickModel(uriStr.toUri(), name)
                                }
                            )
                        }
                    }

                    Divider()

                    DropdownMenuItem(
                        text = { Text("Download Gemma 3n") },
                        onClick = {
                            modelDropdownExpanded = false
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://www.kaggle.com/models/google/gemma-3n")
                            )
                            context.startActivity(intent)
                        }
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onHamburgerClick) {
                Icon(Icons.Default.Menu, contentDescription = "Open menu")
            }
        },
        actions = {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "More options")
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text(if (isDark) "Switch to Light" else "Switch to Dark") },
                    onClick = {
                        expanded = false
                        onToggleTheme(!isDark)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Select model from storage") },
                    onClick = {
                        expanded = false
                        modelPicker.launch(arrayOf("application/octet-stream", "*/*"))
                    }
                )
                DropdownMenuItem(
                    text = { Text("Clear Chat") },
                    onClick = {
                        expanded = false
                        onClearChat()
                    }
                )
            }
        }
    )
}
