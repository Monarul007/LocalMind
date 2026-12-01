package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ModelTraining
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatRepository
import com.example.data.local.KnowledgeDocumentEntity
import com.example.data.local.KnowledgePackEntity
import com.example.data.model.FewShotExample

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeVaultScreen(
    repository: ChatRepository,
    packs: List<KnowledgePackEntity>,
    selectedPackId: String?,
    documents: List<KnowledgeDocumentEntity>,
    isTraining: Boolean,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    onSelectPack: (String?) -> Unit,
    onCreatePack: (name: String, description: String, systemInstruction: String) -> Unit,
    onUpdatePackConfig: (KnowledgePackEntity, String, List<FewShotExample>) -> Unit,
    onUploadFile: (packId: String, uri: Uri) -> Unit,
    onRetrainPack: (packId: String) -> Unit,
    onDeleteDocument: (packId: String, docId: String) -> Unit,
    onDeletePack: (packId: String) -> Unit,
    onStartChatWithPack: (packId: String) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showExampleDialog by remember { mutableStateOf(false) }

    val selectedPack = packs.firstOrNull { it.id == selectedPackId }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && selectedPack != null) {
            onUploadFile(selectedPack.id, uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (selectedPack != null) {
                        IconButton(onClick = { onSelectPack(null) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to packs")
                        }
                    } else if (showDrawerButton) {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = selectedPack?.name ?: "Knowledge Vault",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "On-Device Custom Data Training & RAG",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                },
                actions = {
                    if (selectedPack == null) {
                        IconButton(
                            onClick = { showCreateDialog = true },
                            modifier = Modifier.testTag("create_pack_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "New knowledge pack")
                        }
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
            if (selectedPack == null) {
                PackListContent(
                    packs = packs,
                    onCreateClick = { showCreateDialog = true },
                    onSelectPack = { onSelectPack(it) },
                    onDeletePack = onDeletePack
                )
            } else {
                var instructionText by remember(selectedPack.id, selectedPack.systemInstruction) {
                    mutableStateOf(selectedPack.systemInstruction)
                }
                val examples = remember(selectedPack.id, selectedPack.fewShotExamplesJson) {
                    repository.decodeFewShotExamples(selectedPack.fewShotExamplesJson)
                }

                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (selectedPack.isTrained) "Trained & Indexed Locally" else "Awaiting Files",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selectedPack.isTrained) {
                                            MaterialTheme.colorScheme.secondary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Text(
                                        text = "${selectedPack.documentCount} files • ${selectedPack.chunkCount} chunks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (selectedPack.topKeywordsSummary.isNotBlank()) {
                                    Text(
                                        text = "Top concepts: ${selectedPack.topKeywordsSummary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Button(
                                        onClick = {
                                            filePicker.launch(
                                                arrayOf("application/pdf", "text/*", "application/json")
                                            )
                                        },
                                        enabled = !isTraining,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("upload_training_file_button")
                                    ) {
                                        Icon(Icons.Outlined.UploadFile, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Upload File")
                                    }
                                    OutlinedButton(
                                        onClick = { onRetrainPack(selectedPack.id) },
                                        enabled = !isTraining && documents.isNotEmpty(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("retrain_pack_button")
                                    ) {
                                        if (isTraining) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Outlined.ModelTraining, null, modifier = Modifier.size(18.dp))
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text("Train Index")
                                    }
                                }
                                Button(
                                    onClick = { onStartChatWithPack(selectedPack.id) },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.ChatBubbleOutline, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Chat Using This Trained Pack")
                                }
                            }
                        }
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Custom Domain Instructions", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(
                                    value = instructionText,
                                    onValueChange = { instructionText = it },
                                    label = { Text("Persona / Domain Rules") },
                                    minLines = 3,
                                    maxLines = 5,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Few-Shot Examples (${examples.size})",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    TextButton(onClick = { showExampleDialog = true }) {
                                        Text("+ Add Example")
                                    }
                                }
                                examples.forEachIndexed { idx, ex ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text("Q: ${ex.userPrompt}", style = MaterialTheme.typography.labelMedium)
                                                Text(
                                                    "A: ${ex.idealResponse}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(onClick = {
                                                val updated = examples.toMutableList().apply { removeAt(idx) }
                                                onUpdatePackConfig(selectedPack, instructionText, updated)
                                            }) {
                                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove example")
                                            }
                                        }
                                    }
                                }
                                OutlinedButton(
                                    onClick = { onUpdatePackConfig(selectedPack, instructionText, examples) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Save Calibration Profile")
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            text = "Uploaded Training Documents (${documents.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    if (documents.isEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Upload .txt, .md, .csv, .json, or .pdf files to chunk and index locally into Room. Zero data leaves your device.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(documents, key = { it.id }) { doc ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Outlined.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(doc.fileName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${doc.chunkCount} chunks • ${(doc.fileSizeBytes / 1024).coerceAtLeast(1)} KB",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onDeleteDocument(selectedPack.id, doc.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete document")
                                    }
                                }
                            }
                        }
                    }
                }

                if (showExampleDialog) {
                    var q by remember { mutableStateOf("") }
                    var a by remember { mutableStateOf("") }
                    AlertDialog(
                        onDismissRequest = { showExampleDialog = false },
                        title = { Text("Add Training Example") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = q,
                                    onValueChange = { q = it },
                                    label = { Text("Sample User Prompt") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = a,
                                    onValueChange = { a = it },
                                    label = { Text("Ideal Assistant Response") },
                                    minLines = 3,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (q.isNotBlank() && a.isNotBlank()) {
                                        onUpdatePackConfig(
                                            selectedPack,
                                            instructionText,
                                            examples + FewShotExample(q.trim(), a.trim())
                                        )
                                        showExampleDialog = false
                                    }
                                }
                            ) { Text("Add") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showExampleDialog = false }) { Text("Cancel") }
                        }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var instr by remember { mutableStateOf("Answer using grounded excerpts from my uploaded files and explain step-by-step.") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Knowledge Pack") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Pack Name (e.g. Project Docs)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Short Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = instr,
                        onValueChange = { instr = it },
                        label = { Text("Custom System Instruction") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreatePack(name, desc, instr)
                            showCreateDialog = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PackListContent(
    packs: List<KnowledgePackEntity>,
    onCreateClick: () -> Unit,
    onSelectPack: (String) -> Unit,
    onDeletePack: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Custom Local Model Training", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "Upload your own documents, PDFs, notes, or codebases. LocalMind chunks, indexes (BM25 + TF-IDF), and calibrates Gemma 4 E2B with custom domain instructions & few-shot examples—all inside local Room storage.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onCreateClick) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Knowledge Pack")
                    }
                }
            }
        }

        if (packs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoStories,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("No Knowledge Packs Yet", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Tap 'Create Knowledge Pack' to upload custom files and train Gemma 4 context locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(packs, key = { it.id }) { pack ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectPack(pack.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoStories,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pack.name, style = MaterialTheme.typography.titleMedium)
                            if (pack.description.isNotBlank()) {
                                Text(
                                    pack.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${pack.documentCount} docs • ${pack.chunkCount} chunks • " +
                                    if (pack.isTrained) "Trained" else "Needs files",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        IconButton(onClick = { onDeletePack(pack.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete pack")
                        }
                    }
                }
            }
        }
    }
}
