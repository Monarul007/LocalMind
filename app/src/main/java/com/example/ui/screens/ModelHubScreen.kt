package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.DownloadProgressState
import com.example.ai.EngineRuntimeState
import com.example.data.model.InferenceBackend
import com.example.data.model.LocalModelStatus
import com.example.data.model.ModelSpec
import com.example.data.preferences.UserSettings
import com.example.ui.theme.ThemePreference
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelHubScreen(
    settings: UserSettings,
    engineState: EngineRuntimeState,
    downloadState: DownloadProgressState,
    localModels: List<LocalModelStatus>,
    importedFiles: List<File>,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    onDownloadModel: (ModelSpec) -> Unit,
    onImportCustomModel: (Uri) -> Unit,
    onActivateModel: (modelId: String, path: String) -> Unit,
    onDeleteModel: (path: String) -> Unit,
    onCancelDownload: () -> Unit,
    onSetBackend: (InferenceBackend) -> Unit,
    onSetSampling: (temp: Double, topP: Double, topK: Int, maxTokens: Int) -> Unit,
    onSetEnableThinking: (Boolean) -> Unit,
    onSetSpeakResponses: (Boolean) -> Unit,
    onSetTheme: (ThemePreference) -> Unit
) {
    val modelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onImportCustomModel) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (showDrawerButton) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                        }
                    }
                },
                title = {
                    Column {
                        Text("Model & Privacy Hub", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "LiteRT-LM On-Device Inference Runtime",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Privacy Status Card
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                        ),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Shield, null, tint = MaterialTheme.colorScheme.secondary)
                                Text("Air-Gapped On-Device Inference", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "All prompts, images, documents, trained Knowledge Packs, and Room chat history stay 100% on your device. No third-party LLM APIs or cloud analytics are used.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            engineState.error?.let { err ->
                                Text(
                                    text = "Engine notice: $err",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                // Active transfer banner
                if (downloadState.activeModelId != null) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (downloadState.isImporting) "Importing ${downloadState.fileName}…"
                                    else "Downloading ${downloadState.fileName}…",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                if (downloadState.isImporting) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                } else {
                                    LinearProgressIndicator(
                                        progress = { downloadState.progress },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    val mbDown = downloadState.bytesDownloaded / (1024 * 1024)
                                    val mbTotal = (downloadState.totalBytes / (1024 * 1024)).coerceAtLeast(1)
                                    Text(
                                        text = "$mbDown MB / $mbTotal MB (${(downloadState.progress * 100).toInt()}%)",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                OutlinedButton(onClick = onCancelDownload) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }

                downloadState.error?.let { err ->
                    item {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                item {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("LiteRT-LM Models", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(
                            onClick = { modelPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.testTag("import_litertlm_button")
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import .litertlm")
                        }
                    }
                }

                items(localModels, key = { it.spec.id }) { status ->
                    val isLoaded = engineState.loadedModelPath != null &&
                        engineState.loadedModelPath == status.localPath
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(status.spec.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${status.spec.family} • ${status.spec.sizeLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (isLoaded) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.CheckCircle,
                                            null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            "Active",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                }
                            }
                            Text(
                                text = status.spec.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (status.isDownloaded && status.localPath != null) {
                                    if (!isLoaded) {
                                        Button(
                                            onClick = { onActivateModel(status.spec.id, status.localPath) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Load Model")
                                        }
                                    }
                                    OutlinedButton(onClick = { onDeleteModel(status.localPath) }) {
                                        Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Delete")
                                    }
                                } else {
                                    Button(
                                        onClick = { onDownloadModel(status.spec) },
                                        enabled = downloadState.activeModelId == null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("download_${status.spec.id}_button")
                                    ) {
                                        Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Download ${status.spec.displayName} (${status.spec.sizeLabel})")
                                    }
                                }
                            }
                        }
                    }
                }

                if (importedFiles.isNotEmpty()) {
                    item {
                        Text("Custom Imported Models", style = MaterialTheme.typography.titleMedium)
                    }
                    items(importedFiles, key = { it.absolutePath }) { file ->
                        val isLoaded = engineState.loadedModelPath == file.absolutePath
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${file.length() / (1024 * 1024)} MB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!isLoaded) {
                                    Button(onClick = { onActivateModel("custom", file.absolutePath) }) {
                                        Text("Load")
                                    }
                                } else {
                                    Text("Active", color = MaterialTheme.colorScheme.secondary)
                                }
                                IconButton(onClick = { onDeleteModel(file.absolutePath) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete model")
                                }
                            }
                        }
                    }
                }

                // Runtime & Acceleration Settings
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Hardware Acceleration & Decoding", style = MaterialTheme.typography.titleMedium)

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                InferenceBackend.entries.forEach { backend ->
                                    FilterChip(
                                        selected = settings.backend == backend,
                                        onClick = { onSetBackend(backend) },
                                        label = { Text(backend.label) }
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show Reasoning Trace", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Display thought channel when supported by model",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.enableThinking,
                                    onCheckedChange = onSetEnableThinking
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Hands-Free Voice Readout", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Automatically read replies aloud via Android TTS",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.speakResponses,
                                    onCheckedChange = onSetSpeakResponses
                                )
                            }

                            Text(
                                text = "Temperature: ${"%.2f".format(settings.temperature)}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = settings.temperature.toFloat(),
                                onValueChange = {
                                    onSetSampling(it.toDouble(), settings.topP, settings.topK, settings.maxTokens)
                                },
                                valueRange = 0.0f..1.5f
                            )

                            Text(
                                text = "Context / Max Tokens: ${settings.maxTokens}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = settings.maxTokens.toFloat(),
                                onValueChange = {
                                    onSetSampling(settings.temperature, settings.topP, settings.topK, it.toInt())
                                },
                                valueRange = 512f..4096f,
                                steps = 6
                            )

                            Text("Appearance", style = MaterialTheme.typography.labelMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ThemePreference.entries.forEach { theme ->
                                    FilterChip(
                                        selected = settings.themePreference == theme,
                                        onClick = { onSetTheme(theme) },
                                        label = { Text(theme.name.lowercase().replaceFirstChar { it.uppercase() }) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
