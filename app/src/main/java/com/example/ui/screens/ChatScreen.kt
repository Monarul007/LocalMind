package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.ai.EngineRuntimeState
import com.example.data.local.ChatRepository
import com.example.data.local.ConversationEntity
import com.example.data.local.KnowledgePackEntity
import com.example.data.local.MessageEntity
import com.example.data.model.AttachmentType
import com.example.data.model.ChatAttachment
import com.example.data.model.MessageRole
import com.example.ui.StreamingMessageUi
import com.example.ui.components.AssistantMessageBlock
import com.example.ui.components.UserMessageBubble
import com.example.voice.AudioRecordingState
import com.example.voice.VoiceState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    repository: ChatRepository,
    conversation: ConversationEntity?,
    messages: List<MessageEntity>,
    streamingMessage: StreamingMessageUi?,
    pendingAttachments: List<ChatAttachment>,
    composerText: String,
    engineState: EngineRuntimeState,
    voiceState: VoiceState,
    audioRecordingState: AudioRecordingState,
    isCloudGenerating: Boolean,
    knowledgePacks: List<KnowledgePackEntity>,
    draftAgentMode: Boolean,
    draftSearchGrounding: Boolean,
    draftKnowledgePackId: String?,
    activeModelDisplayName: String,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    onOpenModelHub: () -> Unit,
    onOpenKnowledgeVault: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    onNewChat: () -> Unit,
    onComposerChange: (String) -> Unit,
    onAttachImage: (Uri) -> Unit,
    onAttachDocument: (Uri) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onToggleAgentMode: (Boolean) -> Unit,
    onToggleSearchGrounding: (Boolean) -> Unit,
    onSelectKnowledgePack: (String?) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onStartAudioTranscribe: () -> Unit,
    onStopAndTranscribeAudio: () -> Unit,
    onCancelAudioTranscribe: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onSend: () -> Unit,
    onStopGenerating: () -> Unit,
    onRegenerate: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showAttachMenu by remember { mutableStateOf(false) }
    var showPackPicker by remember { mutableStateOf(false) }
    var showMicRationale by remember { mutableStateOf(false) }
    var pendingMicAction by remember { mutableStateOf("transcribe") }
    var cameraTempUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(onAttachImage) }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onAttachDocument) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            cameraTempUri?.let(onAttachImage)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingMicAction == "dictate") onStartVoice() else onStartAudioTranscribe()
        } else {
            showMicRationale = true
        }
    }

    fun handleTranscribeMicTap() {
        if (audioRecordingState.isRecording) {
            onStopAndTranscribeAudio()
            return
        }
        if (audioRecordingState.isTranscribing) return
        pendingMicAction = "transcribe"
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onStartAudioTranscribe()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun handleOfflineVoiceTap() {
        if (voiceState.isListening) {
            onStopVoice()
            return
        }
        pendingMicAction = "dictate"
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onStartVoice()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun launchCamera() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        cameraTempUri = uri
        cameraLauncher.launch(uri)
    }

    LaunchedEffect(messages.size, streamingMessage?.content?.length) {
        val targetIndex = (messages.size + if (streamingMessage != null) 1 else 0) - 1
        if (targetIndex >= 0) {
            listState.animateScrollToItem(targetIndex)
        }
    }

    val agentEnabled = conversation?.agentModeEnabled ?: draftAgentMode
    val searchGroundingEnabled = conversation?.searchGroundingEnabled ?: draftSearchGrounding
    val effectivePackId = conversation?.activeKnowledgePackId ?: draftKnowledgePackId
    val activePack = knowledgePacks.firstOrNull { it.id == effectivePackId }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (showDrawerButton) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open_drawer_button")
                        ) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                        }
                    }
                },
                title = {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .clickable(onClick = onOpenModelHub)
                            .testTag("model_pill_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            searchGroundingEnabled -> MaterialTheme.colorScheme.primary
                                            engineState.isLoading -> MaterialTheme.colorScheme.primary
                                            engineState.isInitialized -> MaterialTheme.colorScheme.secondary
                                            else -> MaterialTheme.colorScheme.outline
                                        }
                                    )
                            )
                            Text(
                                text = if (searchGroundingEnabled) "Gemini 3.8 Search" else activeModelDisplayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    searchGroundingEnabled -> "Web"
                                    engineState.isInitialized -> engineState.activeBackend.name
                                    else -> "Setup"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                actions = {
                    if (voiceState.isSpeaking) {
                        IconButton(onClick = onStopSpeaking) {
                            Icon(
                                imageVector = Icons.Outlined.StopCircle,
                                contentDescription = "Stop speaking",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenLiveVoice,
                        modifier = Modifier.testTag("topbar_live_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = "Live voice conversation",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onNewChat,
                        modifier = Modifier.testTag("topbar_new_chat_button")
                    ) {
                        Icon(Icons.Outlined.AddComment, contentDescription = stringResource(R.string.new_chat))
                    }
                }
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Optional engine loading indicator
            if (engineState.isLoading) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Initializing LiteRT-LM on-device runtime…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            if (messages.isEmpty() && streamingMessage == null) {
                EmptyChatWelcome(
                    engineState = engineState,
                    knowledgePacks = knowledgePacks,
                    activePack = activePack,
                    onOpenModelHub = onOpenModelHub,
                    onOpenKnowledgeVault = onOpenKnowledgeVault,
                    onOpenLiveVoice = onOpenLiveVoice,
                    onSelectPackClick = { showPackPicker = true },
                    onPromptPicked = { starter, useAgent, useSearch ->
                        if (useAgent) onToggleAgentMode(true)
                        if (useSearch) onToggleSearchGrounding(true)
                        onComposerChange(starter)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    itemsIndexed(messages, key = { _, m -> m.id }) { index, msg ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                                when (MessageRole.fromValue(msg.role)) {
                                    MessageRole.USER -> {
                                        UserMessageBubble(
                                            content = msg.content,
                                            attachments = repository.decodeAttachments(msg.attachmentsJson)
                                        )
                                    }
                                    MessageRole.ASSISTANT -> {
                                        val webSources = repository.decodeWebSources(msg.webSourcesJson)
                                        val queries = repository.decodeSearchQueries(msg.searchQueriesJson)
                                        AssistantMessageBlock(
                                            content = msg.content,
                                            thinkingContent = msg.thinkingContent,
                                            toolSteps = repository.decodeToolSteps(msg.toolStepsJson),
                                            retrievedSources = repository.decodeSources(msg.retrievedSourcesJson),
                                            webSources = webSources,
                                            searchQueries = queries,
                                            searchEntryPointHtml = msg.searchEntryPointHtml,
                                            isSearchGrounded = webSources.isNotEmpty() || queries.isNotEmpty(),
                                            latencyMs = msg.latencyMs,
                                            tokenEstimate = msg.tokenEstimate,
                                            isStreaming = false,
                                            isLastMessage = index == messages.lastIndex && streamingMessage == null,
                                            onSpeak = onSpeakText,
                                            onRegenerate = onRegenerate
                                        )
                                    }
                                    MessageRole.SYSTEM -> {}
                                }
                            }
                        }
                    }

                    streamingMessage?.let { stream ->
                        item(key = "streaming_${stream.messageId}") {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                                    AssistantMessageBlock(
                                        content = stream.content,
                                        thinkingContent = stream.thinkingContent,
                                        toolSteps = stream.toolSteps,
                                        retrievedSources = stream.retrievedSources,
                                        webSources = stream.webSources,
                                        searchQueries = stream.searchQueries,
                                        searchEntryPointHtml = stream.searchEntryPointHtml,
                                        isSearchGrounded = stream.isSearchGrounded,
                                        latencyMs = 0L,
                                        tokenEstimate = 0,
                                        isStreaming = true,
                                        isLastMessage = true,
                                        onSpeak = {},
                                        onRegenerate = {}
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Gemini 3.5 Audio Recording / Transcription Banner
            AnimatedVisibility(visible = audioRecordingState.isRecording || audioRecordingState.isTranscribing) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (audioRecordingState.isTranscribing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.transcribing_audio_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.error)
                                    )
                                    Text(
                                        text = "${stringResource(R.string.transcribe_recording_label)} (${audioRecordingState.elapsedSeconds}s)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            if (audioRecordingState.isRecording) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(onClick = onCancelAudioTranscribe) {
                                        Text("Cancel")
                                    }
                                    FilledTonalButton(
                                        onClick = onStopAndTranscribeAudio,
                                        modifier = Modifier.testTag("finish_transcribe_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Transcribe")
                                    }
                                }
                            }
                        }
                        if (audioRecordingState.isRecording) {
                            LinearProgressIndicator(
                                progress = { audioRecordingState.amplitude.coerceIn(0.05f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                        }
                    }
                }
            }

            // On-device Voice live listening banner
            AnimatedVisibility(visible = voiceState.isListening || voiceState.error != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (voiceState.isListening) {
                                    if (voiceState.isOnDeviceAvailable) "Listening (On-Device Speech)…"
                                    else stringResource(R.string.voice_listening)
                                } else {
                                    voiceState.error.orEmpty()
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            if (voiceState.partialTranscript.isNotBlank()) {
                                Text(
                                    text = voiceState.partialTranscript,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        if (voiceState.isListening) {
                            IconButton(onClick = onStopVoice) {
                                Icon(Icons.Filled.Stop, contentDescription = "Stop listening")
                            }
                        }
                    }
                }
            }

            // Composer Container
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 780.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Quick Mode & Knowledge Context Chips
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = searchGroundingEnabled,
                                onClick = { onToggleSearchGrounding(!searchGroundingEnabled) },
                                label = { Text(stringResource(R.string.google_search_label)) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("google_search_chip")
                            )
                        }
                        item {
                            FilterChip(
                                selected = agentEnabled,
                                onClick = { onToggleAgentMode(!agentEnabled) },
                                label = { Text(stringResource(R.string.agent_mode_label)) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Hub,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("agent_mode_chip")
                            )
                        }
                        item {
                            FilterChip(
                                selected = activePack != null,
                                onClick = { showPackPicker = true },
                                label = {
                                    Text(activePack?.name ?: "Knowledge Vault")
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.AutoStories,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("knowledge_pack_chip")
                            )
                        }
                    }

                    // Pending Attachments Strip
                    if (pendingAttachments.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pendingAttachments, key = { it.id }) { att ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(6.dp)
                                    ) {
                                        if (att.type == AttachmentType.IMAGE && att.localImagePath != null) {
                                            AsyncImage(
                                                model = File(att.localImagePath),
                                                contentDescription = att.displayName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.Description,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier
                                                    .padding(start = 4.dp)
                                                    .size(20.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = att.displayName,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.widthIn(max = 120.dp)
                                        )
                                        IconButton(
                                            onClick = { onRemoveAttachment(att.id) },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = "Remove attachment",
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Input Row
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("attach_button")
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = "Attach image or document"
                                )
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Photo Library") },
                                    leadingIcon = { Icon(Icons.Outlined.Image, null) },
                                    onClick = {
                                        showAttachMenu = false
                                        photoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Take Photo") },
                                    leadingIcon = { Icon(Icons.Outlined.CameraAlt, null) },
                                    onClick = {
                                        showAttachMenu = false
                                        launchCamera()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Document (PDF, TXT, MD, CSV)") },
                                    leadingIcon = { Icon(Icons.Outlined.Description, null) },
                                    onClick = {
                                        showAttachMenu = false
                                        documentPickerLauncher.launch(
                                            arrayOf("application/pdf", "text/*", "application/json")
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Offline Voice Dictation") },
                                    leadingIcon = { Icon(Icons.Outlined.RecordVoiceOver, null) },
                                    onClick = {
                                        showAttachMenu = false
                                        handleOfflineVoiceTap()
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = composerText,
                            onValueChange = onComposerChange,
                            placeholder = {
                                Text(
                                    if (searchGroundingEnabled) "Ask with live Google Search…"
                                    else stringResource(R.string.message_placeholder)
                                )
                            },
                            maxLines = 5,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_input_field")
                        )

                        IconButton(
                            onClick = { handleTranscribeMicTap() },
                            enabled = !audioRecordingState.isTranscribing,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (audioRecordingState.isRecording) MaterialTheme.colorScheme.errorContainer
                                    else Color.Transparent
                                )
                                .testTag("voice_input_button")
                        ) {
                            Icon(
                                imageVector = if (audioRecordingState.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = "Record & transcribe audio",
                                tint = if (audioRecordingState.isRecording) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        val isGenerating = engineState.isGenerating || isCloudGenerating
                        val canSend = composerText.isNotBlank() || pendingAttachments.isNotEmpty()
                        IconButton(
                            onClick = { if (isGenerating) onStopGenerating() else onSend() },
                            enabled = isGenerating || canSend,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isGenerating -> MaterialTheme.colorScheme.errorContainer
                                        canSend -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                )
                                .testTag("send_stop_button")
                        ) {
                            Icon(
                                imageVector = if (isGenerating) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                                contentDescription = if (isGenerating) "Stop generating" else "Send message",
                                tint = when {
                                    isGenerating -> MaterialTheme.colorScheme.error
                                    canSend -> MaterialTheme.colorScheme.onPrimary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPackPicker) {
        AlertDialog(
            onDismissRequest = { showPackPicker = false },
            title = { Text("Ground Chat in Knowledge Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (activePack == null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectKnowledgePack(null)
                                showPackPicker = false
                            }
                    ) {
                        Text(
                            text = "None (General Gemma 4 Mode)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    knowledgePacks.forEach { pack ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (activePack?.id == pack.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectKnowledgePack(pack.id)
                                    showPackPicker = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(pack.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${pack.documentCount} docs • ${pack.chunkCount} trained chunks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showPackPicker = false
                    onOpenKnowledgeVault()
                }) {
                    Text("Manage Vaults")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPackPicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showMicRationale) {
        AlertDialog(
            onDismissRequest = { showMicRationale = false },
            title = { Text("Microphone Permission") },
            text = { Text(stringResource(R.string.mic_permission_rationale)) },
            confirmButton = {
                TextButton(onClick = {
                    showMicRationale = false
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) {
                    Text("Allow")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicRationale = false }) {
                    Text("Not now")
                }
            }
        )
    }
}

@Composable
private fun EmptyChatWelcome(
    engineState: EngineRuntimeState,
    knowledgePacks: List<KnowledgePackEntity>,
    activePack: KnowledgePackEntity?,
    onOpenModelHub: () -> Unit,
    onOpenKnowledgeVault: () -> Unit,
    onOpenLiveVoice: () -> Unit,
    onSelectPackClick: () -> Unit,
    onPromptPicked: (prompt: String, enableAgent: Boolean, enableSearch: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .height(155.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_neural_core_hero),
                    contentDescription = "LocalMind neural core",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.88f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Hybrid: Offline LiteRT-LM • Gemini Live & Search",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "How can I help today?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        if (!engineState.isInitialized && !engineState.isLoading) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Offline Gemma 4 E2B or Instant Cloud",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = "Download Gemma 4 E2B in Model Hub for 100% offline inference, or toggle Google Search / tap Live Voice in the top bar right away.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onOpenModelHub,
                                modifier = Modifier.testTag("setup_model_hub_button")
                            ) {
                                Text("Model Hub")
                            }
                            OutlinedButton(onClick = onOpenLiveVoice) {
                                Icon(
                                    Icons.Outlined.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Live Voice")
                            }
                            if (knowledgePacks.isEmpty()) {
                                OutlinedButton(onClick = onOpenKnowledgeVault) {
                                    Text("Train Docs")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (knowledgePacks.isNotEmpty()) {
            item {
                OutlinedButton(
                    onClick = onSelectPackClick,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Outlined.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (activePack != null) "Grounded in: ${activePack.name}"
                        else "Ground chat in Knowledge Vault (${knowledgePacks.size} packs)"
                    )
                }
            }
        }

        item {
            data class StarterItem(
                val title: String,
                val prompt: String,
                val isAgent: Boolean,
                val isSearch: Boolean
            )
            val starters = listOf(
                StarterItem(
                    title = "Search the Web (Gemini 3.8)",
                    prompt = "What are the latest updates on Android on-device AI and Gemma models?",
                    isAgent = false,
                    isSearch = true
                ),
                StarterItem(
                    title = "Autonomous Agent Task",
                    prompt = "Check my device storage & battery, then create 3 focused productivity tasks for today.",
                    isAgent = true,
                    isSearch = false
                ),
                StarterItem(
                    title = "Analyze Image or PDF",
                    prompt = "Attach a photo or PDF using + and summarize key insights, diagrams, and action items.",
                    isAgent = false,
                    isSearch = false
                ),
                StarterItem(
                    title = "Query Trained Knowledge",
                    prompt = "Search my local Knowledge Vault for key concepts and synthesize an executive brief.",
                    isAgent = true,
                    isSearch = false
                )
            )
            Column(
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                starters.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPromptPicked(item.prompt, item.isAgent, item.isSearch) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (item.isSearch) {
                                    Icon(
                                        Icons.Outlined.Public,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else if (item.isAgent) {
                                    Icon(
                                        Icons.Outlined.Hub,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(item.title, style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = item.prompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
