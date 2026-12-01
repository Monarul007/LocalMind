package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.ModelCatalog
import com.example.ai.configureAppCheck
import com.example.ui.MainViewModel
import com.example.ui.components.ChatDrawerContent
import com.example.ui.components.WorkspaceSection
import com.example.ui.screens.AgentWorkspaceScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.KnowledgeVaultScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.screens.ModelHubScreen
import com.example.ui.theme.LocalMindTheme
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            LocalMindTheme(themePreference = settings.themePreference) {
                LocalMindApp(viewModel = viewModel)
            }
        }
    }
}

@Composable
fun LocalMindApp(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val conversations by viewModel.filteredConversations.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeConversation by viewModel.activeConversation.collectAsStateWithLifecycle()
    val messages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val streamingMessage by viewModel.streamingMessage.collectAsStateWithLifecycle()
    val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val localModels by viewModel.localModels.collectAsStateWithLifecycle()
    val importedFiles by viewModel.importedFiles.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val audioRecordingState by viewModel.audioRecordingState.collectAsStateWithLifecycle()
    val liveVoiceState by viewModel.liveVoiceState.collectAsStateWithLifecycle()
    val isCloudGenerating by viewModel.isCloudGenerating.collectAsStateWithLifecycle()
    val knowledgePacks by viewModel.knowledgePacks.collectAsStateWithLifecycle()
    val selectedPackId by viewModel.selectedPackId.collectAsStateWithLifecycle()
    val selectedPackDocs by viewModel.selectedPackDocuments.collectAsStateWithLifecycle()
    val isTrainingPack by viewModel.isTrainingPack.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val agentRuns by viewModel.agentRuns.collectAsStateWithLifecycle()
    val isRunningGoal by viewModel.agentGoalRunning.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val transientNotice by viewModel.transientNotice.collectAsStateWithLifecycle()
    val draftAgentMode by viewModel.draftAgentMode.collectAsStateWithLifecycle()
    val draftSearchGrounding by viewModel.draftSearchGrounding.collectAsStateWithLifecycle()
    val draftKnowledgePackId by viewModel.draftKnowledgePackId.collectAsStateWithLifecycle()

    var currentSection by rememberSaveable { mutableStateOf(WorkspaceSection.CHAT) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(transientNotice) {
        val msg = transientNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissNotice()
    }

    // BackHandler returns from secondary workspace screens back to Chat Studio
    BackHandler(enabled = currentSection != WorkspaceSection.CHAT) {
        currentSection = WorkspaceSection.CHAT
    }

    val activeModelDisplayName = remember(engineState.loadedModelPath, settings.selectedModelId) {
        val loadedPath = engineState.loadedModelPath
        if (loadedPath != null) {
            val fileName = File(loadedPath).name
            ModelCatalog.builtInModels.firstOrNull { it.fileName.equals(fileName, true) }?.displayName
                ?: File(loadedPath).nameWithoutExtension
        } else {
            ModelCatalog.findById(settings.selectedModelId)?.displayName ?: "Gemma 4 E2B"
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpandedScreen = maxWidth >= 840.dp

        val drawerContent: @Composable (Boolean) -> Unit = { closeOnAction ->
            ChatDrawerContent(
                currentSection = currentSection,
                conversations = conversations,
                activeConversationId = activeConversationId,
                searchQuery = searchQuery,
                activeModelLabel = activeModelDisplayName,
                isEngineReady = engineState.isInitialized,
                onSearchChange = viewModel::updateSearchQuery,
                onNewChat = {
                    viewModel.startNewChat()
                    currentSection = WorkspaceSection.CHAT
                    if (closeOnAction) coroutineScope.launch { drawerState.close() }
                },
                onSelectConversation = { id ->
                    viewModel.selectConversation(id)
                    currentSection = WorkspaceSection.CHAT
                    if (closeOnAction) coroutineScope.launch { drawerState.close() }
                },
                onTogglePin = viewModel::togglePinConversation,
                onDeleteConversation = viewModel::deleteConversation,
                onNavigateSection = { section ->
                    currentSection = section
                    if (closeOnAction) coroutineScope.launch { drawerState.close() }
                }
            )
        }

        val mainWorkspace: @Composable (Boolean) -> Unit = { showDrawerBtn ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (currentSection) {
                    WorkspaceSection.CHAT -> {
                        ChatScreen(
                            repository = viewModel.repository,
                            conversation = activeConversation,
                            messages = messages,
                            streamingMessage = streamingMessage,
                            pendingAttachments = pendingAttachments,
                            composerText = composerText,
                            engineState = engineState,
                            voiceState = voiceState,
                            audioRecordingState = audioRecordingState,
                            isCloudGenerating = isCloudGenerating,
                            knowledgePacks = knowledgePacks,
                            draftAgentMode = draftAgentMode,
                            draftSearchGrounding = draftSearchGrounding,
                            draftKnowledgePackId = draftKnowledgePackId,
                            activeModelDisplayName = activeModelDisplayName,
                            showDrawerButton = showDrawerBtn,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onOpenModelHub = { currentSection = WorkspaceSection.MODEL_HUB },
                            onOpenKnowledgeVault = { currentSection = WorkspaceSection.KNOWLEDGE_VAULT },
                            onOpenLiveVoice = { currentSection = WorkspaceSection.LIVE_VOICE },
                            onNewChat = { viewModel.startNewChat() },
                            onComposerChange = viewModel::updateComposerText,
                            onAttachImage = viewModel::attachImage,
                            onAttachDocument = viewModel::attachDocument,
                            onRemoveAttachment = viewModel::removePendingAttachment,
                            onToggleAgentMode = viewModel::toggleConversationAgentMode,
                            onToggleSearchGrounding = viewModel::toggleConversationSearchGrounding,
                            onSelectKnowledgePack = viewModel::attachConversationKnowledgePack,
                            onStartVoice = viewModel::startVoiceInput,
                            onStopVoice = viewModel::stopVoiceInput,
                            onStartAudioTranscribe = viewModel::startAudioTranscriptionRecording,
                            onStopAndTranscribeAudio = { viewModel.stopAndTranscribeAudio(autoSend = false) },
                            onCancelAudioTranscribe = viewModel::cancelAudioTranscriptionRecording,
                            onSpeakText = { viewModel.voiceController.speak(it) },
                            onStopSpeaking = { viewModel.voiceController.stopSpeaking() },
                            onSend = { viewModel.sendChatMessage() },
                            onStopGenerating = viewModel::stopGenerating,
                            onRegenerate = viewModel::regenerateLastResponse
                        )
                    }

                    WorkspaceSection.LIVE_VOICE -> {
                        LiveVoiceScreen(
                            state = liveVoiceState,
                            showDrawerButton = showDrawerBtn,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onSelectVoice = viewModel::selectLiveVoice,
                            onStartLive = viewModel::startLiveVoiceConversation,
                            onStopLive = viewModel::stopLiveVoiceConversation,
                            onSendTextNudge = viewModel::sendLiveTextNudge,
                            onClearTranscript = viewModel::clearLiveTranscript,
                            onSaveTranscriptToChat = {
                                viewModel.saveLiveTranscriptToChat {
                                    currentSection = WorkspaceSection.CHAT
                                }
                            }
                        )
                    }

                    WorkspaceSection.KNOWLEDGE_VAULT -> {
                        KnowledgeVaultScreen(
                            repository = viewModel.repository,
                            packs = knowledgePacks,
                            selectedPackId = selectedPackId,
                            documents = selectedPackDocs,
                            isTraining = isTrainingPack,
                            showDrawerButton = showDrawerBtn,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onSelectPack = viewModel::selectKnowledgePack,
                            onCreatePack = viewModel::createKnowledgePack,
                            onUpdatePackConfig = viewModel::updateKnowledgePackConfig,
                            onUploadFile = viewModel::uploadTrainingFileToPack,
                            onRetrainPack = viewModel::retrainKnowledgePack,
                            onDeleteDocument = viewModel::deleteTrainingDocument,
                            onDeletePack = viewModel::deleteKnowledgePack,
                            onStartChatWithPack = { packId ->
                                viewModel.startNewChat()
                                currentSection = WorkspaceSection.CHAT
                                viewModel.sendChatMessage(
                                    overridePrompt = "I've activated my trained Knowledge Pack. Briefly confirm what topics you can answer from it.",
                                    knowledgePackIdOverride = packId
                                )
                            }
                        )
                    }

                    WorkspaceSection.AGENT_WORKSPACE -> {
                        AgentWorkspaceScreen(
                            repository = viewModel.repository,
                            tasks = tasks,
                            notes = notes,
                            agentRuns = agentRuns,
                            isRunningGoal = isRunningGoal,
                            showDrawerButton = showDrawerBtn,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onRunGoal = viewModel::runAutonomousAgentGoal,
                            onAddTask = viewModel::addManualTask,
                            onToggleTask = viewModel::toggleTask,
                            onDeleteTask = viewModel::deleteTask,
                            onAddNote = viewModel::addManualNote,
                            onDeleteNote = viewModel::deleteNote
                        )
                    }

                    WorkspaceSection.MODEL_HUB -> {
                        ModelHubScreen(
                            settings = settings,
                            engineState = engineState,
                            downloadState = downloadState,
                            localModels = localModels,
                            importedFiles = importedFiles,
                            showDrawerButton = showDrawerBtn,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            onDownloadModel = viewModel::downloadBuiltInModel,
                            onImportCustomModel = viewModel::importCustomModel,
                            onActivateModel = viewModel::activateModel,
                            onDeleteModel = viewModel::deleteDownloadedModel,
                            onCancelDownload = viewModel::cancelActiveDownload,
                            onSetBackend = viewModel::setBackend,
                            onSetSampling = viewModel::setSampling,
                            onSetEnableThinking = viewModel::setEnableThinking,
                            onSetSpeakResponses = viewModel::setSpeakResponses,
                            onSetTheme = viewModel::setThemePreference
                        )
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 84.dp)
                )
            }
        }

        if (isExpandedScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .width(300.dp)
                        .fillMaxHeight()
                ) {
                    drawerContent(false)
                }
                VerticalDivider()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    mainWorkspace(false)
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(310.dp)) {
                        drawerContent(true)
                    }
                }
            ) {
                mainWorkspace(true)
            }
        }
    }
}
