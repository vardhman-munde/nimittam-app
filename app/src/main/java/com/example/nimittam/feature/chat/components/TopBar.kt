package com.example.nimittam.feature.chat.components

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.nimittam.util.ModelStorage


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
    title: String,
    isDark: Boolean,
    contextUsagePercent: Int,
    prunedMessageCount: Int,
    memoryCount: Int,
    onToggleTheme: (Boolean) -> Unit,
    onPickModel: (Uri?, String?) -> Unit,
    onClearChat: () -> Unit,
    onManualPrune: () -> Unit,
) {
    val context = LocalContext.current
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var savedModels by remember { mutableStateOf(ModelStorage.getSavedModels(context)) }

    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        it, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val name = it.lastPathSegment?.substringAfterLast('/') ?: "Unnamed.task"
                ModelStorage.saveModel(context, it.toString())
                savedModels = ModelStorage.getSavedModels(context)
                onPickModel(it, name)
            }
        }
    )

    TopAppBar(
        title = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { modelMenuExpanded = true },
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                    )

                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Select Model"
                    )
                }

                if (contextUsagePercent > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { contextUsagePercent / 100f },
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp),
                            color = when {
                                contextUsagePercent > 85 -> MaterialTheme.colorScheme.error
                                contextUsagePercent > 65 -> MaterialTheme.colorScheme.tertiary
                                else -> MaterialTheme.colorScheme.primary
                            },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${contextUsagePercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            DropdownMenu(
                expanded = modelMenuExpanded,
                onDismissRequest = { modelMenuExpanded = false }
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
                        onClick = {},
                        enabled = false
                    )
                } else {
                    availableModels.forEach { (name, uriStr) ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                modelMenuExpanded = false
                                onPickModel(uriStr.toUri(), name)
                            }
                        )
                    }
                }

                HorizontalDivider(thickness = 2.dp, color = Color.Gray)

                DropdownMenuItem(
                    text = { Text("Download Gemma 4") },
                    onClick = {
                        modelMenuExpanded = false
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm".toUri()
                        )
                        context.startActivity(intent)
                    }
                )
            }
        },
        actions = {
            IconButton(onClick = { moreMenuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "More options")
            }

            DropdownMenu(
                expanded = moreMenuExpanded,
                onDismissRequest = { moreMenuExpanded = false }
            ) {
                fun closeMenuAnd(action: () -> Unit) {
                    moreMenuExpanded = false
                    action()
                }

                DropdownMenuItem(
                    text = { Text(if (isDark) "Switch to Light" else "Switch to Dark") },
                    onClick = { closeMenuAnd { onToggleTheme(!isDark) } }
                )

                if (contextUsagePercent > 10) {
                    DropdownMenuItem(
                        text = {
                            Text("Prune context ($contextUsagePercent%)")
                        },
                        onClick = { closeMenuAnd(onManualPrune) }
                    )
                }

                if (memoryCount > 0) {
                    DropdownMenuItem(
                        text = { Text("Memories: $memoryCount") },
                        onClick = {},
                        enabled = false
                    )
                }

                if (prunedMessageCount > 0) {
                    DropdownMenuItem(
                        text = { Text("Pruned: $prunedMessageCount msgs") },
                        onClick = {},
                        enabled = false
                    )
                }

                DropdownMenuItem(
                    text = { Text("Select model from storage") },
                    onClick = {
                        closeMenuAnd {
                            modelPicker.launch(arrayOf("*/*"))
                        }
                    }
                )

                DropdownMenuItem(
                    text = { Text("Clear Chat") },
                    onClick = { closeMenuAnd(onClearChat) }
                )
            }
        }
    )
}
