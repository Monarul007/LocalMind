package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.LocalAgentTools
import com.example.ai.CloudGeminiService
import com.example.ai.DownloadProgressState
import com.example.ai.EngineRuntimeState
import com.example.ai.LiteRtEngineManager
import com.example.ai.ModelCatalog
import com.example.ai.ModelDownloadManager
import com.example.data.local.AgentRunEntity
import com.example.data.local.AppDatabase
import com.example.data.local.ChatRepository
import com.example.data.local.ConversationEntity
import com.example.data.local.KnowledgeDocumentEntity
import com.example.data.local.KnowledgePackEntity
import com.example.data.local.LocalNoteEntity
import com.example.data.local.LocalTaskEntity
import com.example.data.local.MessageEntity
import com.example.data.media.DocumentProcessor
import com.example.data.model.AgentToolStep
import com.example.data.model.ChatAttachment
import com.example.data.model.FewShotExample
import com.example.data.model.InferenceBackend
import com.example.data.model.LocalModelStatus
import com.example.data.model.MessageRole
import com.example.data.model.ModelSpec
import com.example.data.model.RetrievedSource
import com.example.data.model.WebGroundingSource
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.UserSettings
import com.example.rag.LocalKnowledgeTrainer
import com.example.ui.theme.ThemePreference
import com.example.voice.AudioRecorderHelper
import com.example.voice.AudioRecordingState
import com.example.voice.LiveTranscriptTurn
import com.example.voice.LiveVoiceController
import com.example.voice.LiveVoiceStatus
import com.example.voice.LiveVoiceUiState
import com.example.voice.VoiceController
import com.example.voice.VoiceState
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class StreamingMessageUi(
    val conversationId: String,
    val messageId: String,
    val content: String,
    val thinkingContent: String,
    val toolSteps: List<AgentToolStep>,
    val retrievedSources: List<RetrievedSource>,
    val webSources: List<WebGroundingSource> = emptyList(),
    val searchQueries: List<String> = emptyList(),
    val searchEntryPointHtml: String? = null,
    val isSearchGrounded: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val database = AppDatabase.getInstance(app)
    val repository = ChatRepository(database)
    private val preferences = AppPreferences(app)
    private val documentProcessor = DocumentProcessor(app)
    private val knowledgeTrainer = LocalKnowledgeTrainer(repository)
    val modelManager = ModelDownloadManager(app)
    private val engineManager = LiteRtEngineManager(app)
    val voiceController = VoiceController(app)
    private val cloudGeminiService = CloudGeminiService()
    private val audioRecorderHelper = AudioRecorderHelper()
    val liveVoiceController = LiveVoiceController(cloudGeminiService)

    private val json = Json { ignoreUnknownKeys = true }

    val settings: StateFlow<UserSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    val conversations: StateFlow<List<ConversationEntity>> = repository.conversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val knowledgePacks: StateFlow<List<KnowledgePackEntity>> = repository.knowledgePacks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<LocalNoteEntity>> = repository.notes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<LocalTaskEntity>> = repository.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val agentRuns: StateFlow<List<AgentRunEntity>> = repository.agentRuns
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val engineState: StateFlow<EngineRuntimeState> = engineManager.state
    val downloadState: StateFlow<DownloadProgressState> = modelManager.downloadState
    val localModels: StateFlow<List<LocalModelStatus>> = modelManager.localModels
    val importedFiles: StateFlow<List<File>> = modelManager.importedFiles
    val voiceState: StateFlow<VoiceState> = voiceController.state
    val audioRecordingState: StateFlow<AudioRecordingState> = audioRecorderHelper.state
    val liveVoiceState: StateFlow<LiveVoiceUiState> = liveVoiceController.state

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val activeConversation: StateFlow<ConversationEntity?> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedPackId = MutableStateFlow<String?>(null)
    val selectedPackId: StateFlow<String?> = _selectedPackId.asStateFlow()

    val selectedPackDocuments: StateFlow<List<KnowledgeDocumentEntity>> = _selectedPackId
        .flatMapLatest { packId ->
            if (packId == null) flowOf(emptyList()) else repository.observeDocuments(packId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachment>> = _pendingAttachments.asStateFlow()

    private val _streamingMessage = MutableStateFlow<StreamingMessageUi?>(null)
    val streamingMessage: StateFlow<StreamingMessageUi?> = _streamingMessage.asStateFlow()

    private val _composerText = MutableStateFlow("")
    val composerText: StateFlow<String> = _composerText.asStateFlow()

    private val _transientNotice = MutableStateFlow<String?>(null)
    val transientNotice: StateFlow<String?> = _transientNotice.asStateFlow()

    private val _isTrainingPack = MutableStateFlow(false)
    val isTrainingPack: StateFlow<Boolean> = _isTrainingPack.asStateFlow()

    private val _agentGoalRunning = MutableStateFlow(false)
    val agentGoalRunning: StateFlow<Boolean> = _agentGoalRunning.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _draftAgentMode = MutableStateFlow(false)
    val draftAgentMode: StateFlow<Boolean> = _draftAgentMode.asStateFlow()

    private val _draftSearchGrounding = MutableStateFlow(false)
    val draftSearchGrounding: StateFlow<Boolean> = _draftSearchGrounding.asStateFlow()

    private val _draftKnowledgePackId = MutableStateFlow<String?>(null)
    val draftKnowledgePackId: StateFlow<String?> = _draftKnowledgePackId.asStateFlow()

    private val _isCloudGenerating = MutableStateFlow(false)
    val isCloudGenerating: StateFlow<Boolean> = _isCloudGenerating.asStateFlow()

    private var downloadJob: Job? = null
    private var cloudGenerationJob: Job? = null
    private var activeLiveConversationId: String? = null
    private var previousLiveStatus: LiveVoiceStatus = LiveVoiceStatus.IDLE

    val filteredConversations: StateFlow<List<ConversationEntity>> =
        combine(conversations, _searchQuery) { list, query ->
            if (query.isBlank()) list
            else list.filter { it.title.contains(query.trim(), ignoreCase = true) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            settings.collect { userSettings ->
                val path = modelManager.resolveModelPath(
                    userSettings.selectedModelId,
                    userSettings.customModelPath
                )
                if (path != null) {
                    val spec = ModelCatalog.findById(userSettings.selectedModelId)
                    engineManager.ensureLoaded(
                        modelPath = path,
                        requestedBackend = userSettings.backend,
                        supportsVision = spec?.supportsVision ?: true,
                        maxTokens = userSettings.maxTokens
                    )
                }
            }
        }
        viewModelScope.launch {
            liveVoiceController.state.collect { state ->
                val wasActive = previousLiveStatus == LiveVoiceStatus.ACTIVE
                previousLiveStatus = state.status
                if (wasActive &&
                    (state.status == LiveVoiceStatus.IDLE || state.status == LiveVoiceStatus.ERROR) &&
                    state.turns.isNotEmpty()
                ) {
                    persistLiveTurns(state.turns, showNotice = true)
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateComposerText(text: String) {
        _composerText.value = text
    }

    fun dismissNotice() {
        _transientNotice.value = null
    }

    fun selectConversation(conversationId: String?) {
        if (_activeConversationId.value != conversationId) {
            stopGenerating()
            _streamingMessage.value = null
        }
        _activeConversationId.value = conversationId
        _pendingAttachments.value = emptyList()
        engineManager.resetConversation()
    }

    fun startNewChat() {
        stopGenerating()
        _streamingMessage.value = null
        _activeConversationId.value = null
        _pendingAttachments.value = emptyList()
        engineManager.resetConversation()
    }

    fun renameConversation(id: String, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            repository.renameConversation(id, newTitle.trim())
        }
    }

    fun togglePinConversation(conversation: ConversationEntity) {
        viewModelScope.launch {
            repository.togglePinConversation(conversation.id, !conversation.isPinned)
        }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            repository.deleteConversation(id)
            if (_activeConversationId.value == id) {
                _activeConversationId.value = null
                engineManager.resetConversation()
            }
        }
    }

    fun toggleConversationAgentMode(enabled: Boolean) {
        val convId = _activeConversationId.value
        if (convId == null) {
            _draftAgentMode.value = enabled
        } else {
            viewModelScope.launch {
                repository.setConversationAgentMode(convId, enabled)
            }
        }
    }

    fun toggleConversationSearchGrounding(enabled: Boolean) {
        val convId = _activeConversationId.value
        if (convId == null) {
            _draftSearchGrounding.value = enabled
        } else {
            viewModelScope.launch {
                repository.setConversationSearchGrounding(convId, enabled)
            }
        }
    }

    fun attachConversationKnowledgePack(packId: String?) {
        val convId = _activeConversationId.value
        if (convId == null) {
            _draftKnowledgePackId.value = packId
        } else {
            viewModelScope.launch {
                repository.setConversationKnowledgePack(convId, packId)
            }
        }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            documentProcessor.processImageUri(uri)
                .onSuccess { attachment ->
                    _pendingAttachments.update { it + attachment }
                }
                .onFailure { err ->
                    _transientNotice.value = err.message ?: "Failed to attach image"
                }
        }
    }

    fun attachDocument(uri: Uri) {
        viewModelScope.launch {
            documentProcessor.processDocumentUri(uri)
                .onSuccess { attachment ->
                    _pendingAttachments.update { it + attachment }
                }
                .onFailure { err ->
                    _transientNotice.value = err.message ?: "Failed to process document"
                }
        }
    }

    fun removePendingAttachment(id: String) {
        _pendingAttachments.update { list -> list.filterNot { it.id == id } }
    }

    fun startVoiceInput() {
        voiceController.startListening { transcript ->
            val current = _composerText.value
            _composerText.value = if (current.isBlank()) transcript else "$current $transcript"
        }
    }

    fun stopVoiceInput() {
        voiceController.stopListening()
    }

    // --- Audio Recording + Gemini 3.5 Transcribe ---
    fun startAudioTranscriptionRecording() {
        voiceController.stopSpeaking()
        if (!audioRecorderHelper.startRecording()) {
            _transientNotice.value = audioRecorderHelper.state.value.error ?: "Unable to start recording"
        }
    }

    fun cancelAudioTranscriptionRecording() {
        audioRecorderHelper.cancelRecording()
    }

    fun stopAndTranscribeAudio(autoSend: Boolean = false) {
        viewModelScope.launch {
            val wavBytes = audioRecorderHelper.stopAndBuildWav()
            if (wavBytes.size <= 44) {
                audioRecorderHelper.setError("No audio captured.")
                return@launch
            }
            audioRecorderHelper.setTranscribing(true)
            cloudGeminiService.transcribeAudio(wavBytes)
                .onSuccess { transcript ->
                    audioRecorderHelper.setTranscribing(false)
                    val current = _composerText.value
                    _composerText.value = if (current.isBlank()) transcript else "$current $transcript"
                    if (autoSend) {
                        sendChatMessage()
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Audio transcription failed"
                    audioRecorderHelper.setError(msg)
                    _transientNotice.value = msg
                }
        }
    }

    // --- Live Voice Conversations (Gemini 3.8 Live) ---
    fun selectLiveVoice(voiceName: String) {
        liveVoiceController.selectVoice(voiceName)
    }

    fun startLiveVoiceConversation() {
        voiceController.stopSpeaking()
        viewModelScope.launch {
            val packId = activeConversation.value?.activeKnowledgePackId ?: _draftKnowledgePackId.value
            val pack = packId?.let { repository.getPackById(it) }
            val contextHint = pack?.let {
                "Active Knowledge Pack '${it.name}': ${it.description}. ${it.systemInstruction}"
            }
            liveVoiceController.startConversation(contextHint)
        }
    }

    fun stopLiveVoiceConversation() {
        liveVoiceController.stopConversation()
    }

    fun sendLiveTextNudge(prompt: String) {
        liveVoiceController.sendTextContext(prompt)
    }

    fun clearLiveTranscript() {
        activeLiveConversationId = null
        liveVoiceController.clearTranscript()
    }

    fun saveLiveTranscriptToChat(onSaved: () -> Unit) {
        val turns = liveVoiceState.value.turns
        if (turns.isEmpty()) return

        viewModelScope.launch {
            val convId = persistLiveTurns(turns, showNotice = false)
            _activeConversationId.value = convId
            activeLiveConversationId = null
            liveVoiceController.clearTranscript()
            _transientNotice.value = "Saved live conversation to Room history"
            onSaved()
        }
    }

    private suspend fun persistLiveTurns(
        turns: List<LiveTranscriptTurn>,
        showNotice: Boolean
    ): String {
        val firstUserText = turns.firstOrNull { it.isUser }?.text ?: "Live Voice Session"
        val title = buildConversationTitle(firstUserText, emptyList())
        val existing = activeLiveConversationId?.let { repository.getConversation(it) }
        val conv = existing ?: repository.createConversation(
            title = title,
            modelName = "Gemini Live"
        ).also { created ->
            activeLiveConversationId = created.id
        }
        if (conv.title == "Live Voice Session" && firstUserText != "Live Voice Session") {
            repository.renameConversation(conv.id, title)
        }
        turns.forEachIndexed { idx, turn ->
            repository.saveMessage(
                id = turn.id,
                conversationId = conv.id,
                role = if (turn.isUser) MessageRole.USER.value else MessageRole.ASSISTANT.value,
                content = turn.text,
                timestamp = turn.timestamp + idx
            )
        }
        if (showNotice) {
            _transientNotice.value = "Live conversation saved to Room history"
        }
        return conv.id
    }

    fun sendChatMessage(
        overridePrompt: String? = null,
        agentModeOverride: Boolean? = null,
        knowledgePackIdOverride: String? = null,
        searchGroundingOverride: Boolean? = null
    ) {
        sendChatMessageInternal(
            overridePrompt = overridePrompt,
            agentModeOverride = agentModeOverride,
            knowledgePackIdOverride = knowledgePackIdOverride,
            searchGroundingOverride = searchGroundingOverride,
            reuseUserMessage = null
        )
    }

    private fun sendChatMessageInternal(
        overridePrompt: String? = null,
        agentModeOverride: Boolean? = null,
        knowledgePackIdOverride: String? = null,
        searchGroundingOverride: Boolean? = null,
        reuseUserMessage: MessageEntity? = null
    ) {
        val rawInput = (reuseUserMessage?.content ?: overridePrompt ?: _composerText.value).trim()
        val attachments = if (reuseUserMessage != null) {
            repository.decodeAttachments(reuseUserMessage.attachmentsJson)
        } else {
            _pendingAttachments.value
        }
        if (rawInput.isEmpty() && attachments.isEmpty()) return
        if (engineState.value.isGenerating || _isCloudGenerating.value) return

        val promptText = rawInput.ifEmpty {
            "Analyze the attached ${if (attachments.any { it.type.name == "IMAGE" }) "image(s)" else "document(s)"} in detail."
        }

        if (overridePrompt == null && reuseUserMessage == null) {
            _composerText.value = ""
            _pendingAttachments.value = emptyList()
        }

        viewModelScope.launch {
            val currentSettings = settings.value
            val activeModelName = ModelCatalog.findById(currentSettings.selectedModelId)?.displayName
                ?: File(currentSettings.customModelPath ?: "").nameWithoutExtension.ifBlank { "Gemma 4 E2B" }

            val conv = _activeConversationId.value?.let { repository.getConversation(it) }
                ?: repository.createConversation(
                    title = buildConversationTitle(promptText, attachments),
                    activeKnowledgePackId = knowledgePackIdOverride ?: _draftKnowledgePackId.value,
                    agentModeEnabled = agentModeOverride ?: _draftAgentMode.value,
                    searchGroundingEnabled = searchGroundingOverride ?: _draftSearchGrounding.value,
                    modelName = activeModelName
                ).also { created ->
                    _activeConversationId.value = created.id
                    _draftAgentMode.value = false
                    _draftSearchGrounding.value = false
                    _draftKnowledgePackId.value = null
                }

            if (conv.title == "New Chat") {
                repository.renameConversation(conv.id, buildConversationTitle(promptText, attachments))
            }

            val historyBeforeSend = if (reuseUserMessage != null) {
                repository.getMessagesOnce(conv.id).filter { it.id != reuseUserMessage.id }
            } else {
                repository.getMessagesOnce(conv.id)
            }

            if (reuseUserMessage == null) {
                // Save User message immediately in Room
                repository.saveMessage(
                    conversationId = conv.id,
                    role = MessageRole.USER.value,
                    content = promptText,
                    attachments = attachments
                )
            }

            val searchGrounded = searchGroundingOverride ?: conv.searchGroundingEnabled

            // Check if LiteRT-LM engine is loaded when running offline mode
            if (!searchGrounded && !engineState.value.isInitialized) {
                val hint = "No on-device `.litertlm` model is loaded yet. Open the **Model Hub** (top bar pill) to download **Gemma 4 E2B** or import a local `.litertlm` file, or toggle **Google Search** below for live web-grounded answers.\n\nYour message and attachments are safely saved in your local Room database."
                repository.saveMessage(
                    conversationId = conv.id,
                    role = MessageRole.ASSISTANT.value,
                    content = hint
                )
                return@launch
            }

            // Retrieve local RAG context if a Knowledge Pack is active or user trained custom data
            val effectivePackId = knowledgePackIdOverride ?: conv.activeKnowledgePackId
            val activePack = effectivePackId?.let { repository.getPackById(it) }
            val fewShots = activePack?.let { repository.decodeFewShotExamples(it.fewShotExamplesJson) }
                ?: emptyList()
            val retrieved = if (effectivePackId != null) {
                knowledgeTrainer.retrieveRelevant(effectivePackId, promptText, topK = 4)
            } else {
                emptyList()
            }

            val agentMode = agentModeOverride ?: conv.agentModeEnabled
            val augmentedSystem = knowledgeTrainer.buildAugmentedSystemInstruction(
                baseInstruction = conv.systemPrompt,
                pack = activePack,
                fewShots = fewShots,
                retrievedSources = retrieved,
                agentModeEnabled = agentMode
            )

            // Prepare multimodal image bytes/paths + document extracted text
            val imageBytes = mutableListOf<ByteArray>()
            val imagePaths = mutableListOf<String>()
            val docContextBuilder = StringBuilder()

            for (att in attachments) {
                if (att.localImagePath != null) {
                    imagePaths.add(att.localImagePath)
                    documentProcessor.loadImageBytes(att.localImagePath)?.let { imageBytes.add(it) }
                }
                for (pagePath in att.pageImagePaths) {
                    imagePaths.add(pagePath)
                    documentProcessor.loadImageBytes(pagePath)?.let { imageBytes.add(it) }
                }
                if (!att.extractedText.isNullOrBlank()) {
                    docContextBuilder.append("\n\n[Attached Document: ${att.displayName}]\n")
                    docContextBuilder.append(att.extractedText)
                }
            }

            val finalPrompt = if (docContextBuilder.isNotEmpty()) {
                "$promptText\n$docContextBuilder"
            } else {
                promptText
            }

            val assistantMsgId = UUID.randomUUID().toString()
            val recordedSteps = mutableListOf<AgentToolStep>()

            if (searchGrounded) {
                _isCloudGenerating.value = true
                _streamingMessage.value = StreamingMessageUi(
                    conversationId = conv.id,
                    messageId = assistantMsgId,
                    content = "",
                    thinkingContent = "",
                    toolSteps = emptyList(),
                    retrievedSources = retrieved,
                    isSearchGrounded = true
                )

                cloudGenerationJob?.cancel()
                cloudGenerationJob = viewModelScope.launch {
                    try {
                        val result = cloudGeminiService.streamSearchGroundedChat(
                            systemInstruction = augmentedSystem,
                            history = historyBeforeSend,
                            userPrompt = finalPrompt,
                            imagePaths = imagePaths,
                            temperature = currentSettings.temperature,
                            topP = currentSettings.topP,
                            topK = currentSettings.topK,
                            onTextDelta = { delta ->
                                _streamingMessage.update { current ->
                                    current?.copy(content = current.content + delta)
                                }
                            },
                            onGroundingUpdate = { webSources, queries, html ->
                                _streamingMessage.update { current ->
                                    current?.copy(
                                        webSources = webSources,
                                        searchQueries = queries,
                                        searchEntryPointHtml = html
                                    )
                                }
                            }
                        )

                        result.onSuccess { grounded ->
                            val finalStream = _streamingMessage.value
                            val answer = finalStream?.content?.trim().orEmpty()
                                .ifBlank { "(No answer returned)" }
                            val tokenEst = (answer.length / 4).coerceAtLeast(1)

                            repository.saveMessage(
                                id = assistantMsgId,
                                conversationId = conv.id,
                                role = MessageRole.ASSISTANT.value,
                                content = answer,
                                retrievedSources = retrieved,
                                webSources = grounded.webSources,
                                searchQueries = grounded.searchQueries,
                                searchEntryPointHtml = grounded.searchEntryPointHtml,
                                latencyMs = grounded.latencyMs,
                                tokenEstimate = tokenEst
                            )
                            if (_streamingMessage.value?.messageId == assistantMsgId) {
                                _streamingMessage.value = null
                            }

                            if (currentSettings.speakResponses && answer.isNotBlank()) {
                                voiceController.speak(answer)
                            }
                        }.onFailure { err ->
                            val partial = _streamingMessage.value?.content?.trim().orEmpty()
                            val errMsg = err.message ?: "Google Search request failed"
                            val fullText = if (partial.isNotEmpty()) {
                                "$partial\n\n[Interrupted: $errMsg]"
                            } else {
                                "Google Search error: $errMsg"
                            }
                            repository.saveMessage(
                                id = assistantMsgId,
                                conversationId = conv.id,
                                role = MessageRole.ASSISTANT.value,
                                content = fullText,
                                retrievedSources = retrieved,
                                webSources = _streamingMessage.value?.webSources.orEmpty(),
                                searchQueries = _streamingMessage.value?.searchQueries.orEmpty(),
                                searchEntryPointHtml = _streamingMessage.value?.searchEntryPointHtml
                            )
                            if (_streamingMessage.value?.messageId == assistantMsgId) {
                                _streamingMessage.value = null
                            }
                            _transientNotice.value = errMsg
                        }
                    } catch (e: CancellationException) {
                        val partial = _streamingMessage.value?.content?.trim().orEmpty()
                        if (partial.isNotEmpty()) {
                            repository.saveMessage(
                                id = assistantMsgId,
                                conversationId = conv.id,
                                role = MessageRole.ASSISTANT.value,
                                content = "$partial\n\n[Stopped]",
                                retrievedSources = retrieved,
                                webSources = _streamingMessage.value?.webSources.orEmpty(),
                                searchQueries = _streamingMessage.value?.searchQueries.orEmpty(),
                                searchEntryPointHtml = _streamingMessage.value?.searchEntryPointHtml
                            )
                        }
                        if (_streamingMessage.value?.messageId == assistantMsgId) {
                            _streamingMessage.value = null
                        }
                        throw e
                    } finally {
                        _isCloudGenerating.value = false
                    }
                }
                return@launch
            }

            _streamingMessage.value = StreamingMessageUi(
                conversationId = conv.id,
                messageId = assistantMsgId,
                content = "",
                thinkingContent = "",
                toolSteps = emptyList(),
                retrievedSources = retrieved,
                isSearchGrounded = false
            )

            val agentTools = LocalAgentTools(
                context = getApplication(),
                repository = repository,
                knowledgeTrainer = knowledgeTrainer,
                activePackIdProvider = { effectivePackId },
                onStepRecorded = { step ->
                    recordedSteps.add(step)
                    _streamingMessage.update { current ->
                        if (current?.messageId == assistantMsgId) {
                            current.copy(toolSteps = recordedSteps.toList())
                        } else {
                            current
                        }
                    }
                }
            )

            engineManager.streamPrompt(
                conversationKey = conv.id,
                systemInstruction = augmentedSystem,
                history = historyBeforeSend,
                userPrompt = finalPrompt,
                imageBytesList = imageBytes,
                enableTools = agentMode,
                agentTools = agentTools,
                topK = currentSettings.topK,
                topP = currentSettings.topP,
                temperature = currentSettings.temperature,
                onChunk = { textDelta, thoughtDelta ->
                    _streamingMessage.update { current ->
                        if (current?.messageId == assistantMsgId) {
                            current.copy(
                                content = current.content + textDelta,
                                thinkingContent = current.thinkingContent + thoughtDelta
                            )
                        } else {
                            current
                        }
                    }
                },
                onComplete = { latencyMs ->
                    viewModelScope.launch {
                        val finalStream = _streamingMessage.value
                        val answer = finalStream?.content?.trim().orEmpty()
                            .ifBlank { "(Generation stopped)" }
                        val thinking = finalStream?.thinkingContent?.trim()?.takeIf { it.isNotEmpty() }
                        val tokenEst = (answer.length / 4).coerceAtLeast(1)

                        repository.saveMessage(
                            id = assistantMsgId,
                            conversationId = conv.id,
                            role = MessageRole.ASSISTANT.value,
                            content = answer,
                            thinkingContent = thinking,
                            toolSteps = recordedSteps.toList(),
                            retrievedSources = retrieved,
                            latencyMs = latencyMs,
                            tokenEstimate = tokenEst
                        )
                        if (_streamingMessage.value?.messageId == assistantMsgId) {
                            _streamingMessage.value = null
                        }

                        if (currentSettings.speakResponses && answer.isNotBlank()) {
                            voiceController.speak(answer)
                        }
                    }
                },
                onError = { errMsg ->
                    viewModelScope.launch {
                        val partial = _streamingMessage.value?.content?.trim().orEmpty()
                        val fullText = if (partial.isNotEmpty()) {
                            "$partial\n\n[Interrupted: $errMsg]"
                        } else {
                            "Inference error: $errMsg"
                        }
                        repository.saveMessage(
                            id = assistantMsgId,
                            conversationId = conv.id,
                            role = MessageRole.ASSISTANT.value,
                            content = fullText,
                            toolSteps = recordedSteps.toList(),
                            retrievedSources = retrieved
                        )
                        if (_streamingMessage.value?.messageId == assistantMsgId) {
                            _streamingMessage.value = null
                        }
                    }
                }
            )
        }
    }

    fun regenerateLastResponse() {
        val convId = _activeConversationId.value ?: return
        val msgs = activeMessages.value
        val lastUser = msgs.lastOrNull { it.role == MessageRole.USER.value } ?: return
        viewModelScope.launch {
            repository.deleteMessagesAfter(convId, lastUser.timestamp)
            sendChatMessageInternal(reuseUserMessage = lastUser)
        }
    }

    fun stopGenerating() {
        cloudGenerationJob?.cancel()
        cloudGenerationJob = null
        _isCloudGenerating.value = false
        engineManager.cancelGeneration()
    }

    // --- Knowledge Vault / Custom Training ---
    fun selectKnowledgePack(packId: String?) {
        _selectedPackId.value = packId
    }

    fun createKnowledgePack(name: String, description: String, systemInstruction: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val pack = KnowledgePackEntity(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                description = description.trim(),
                systemInstruction = systemInstruction.trim()
            )
            repository.upsertPack(pack)
            _selectedPackId.value = pack.id
        }
    }

    fun updateKnowledgePackConfig(
        pack: KnowledgePackEntity,
        systemInstruction: String,
        fewShots: List<FewShotExample>
    ) {
        viewModelScope.launch {
            repository.upsertPack(
                pack.copy(
                    systemInstruction = systemInstruction.trim(),
                    fewShotExamplesJson = repository.encodeFewShotExamples(fewShots)
                )
            )
            _transientNotice.value = "Saved custom training profile"
        }
    }

    fun uploadTrainingFileToPack(packId: String, uri: Uri) {
        viewModelScope.launch {
            _isTrainingPack.value = true
            documentProcessor.processDocumentUri(uri)
                .onSuccess { attachment ->
                    val text = attachment.extractedText.orEmpty()
                    if (text.isNotBlank()) {
                        knowledgeTrainer.addDocumentToPack(
                            packId = packId,
                            fileName = attachment.displayName,
                            mimeType = attachment.mimeType,
                            fileSizeBytes = attachment.sizeBytes,
                            rawText = text
                        )
                        _transientNotice.value = "Indexed ${attachment.displayName} into local pack"
                    } else {
                        _transientNotice.value = "No extractable text in ${attachment.displayName}"
                    }
                }
                .onFailure {
                    _transientNotice.value = it.message ?: "Failed to import training file"
                }
            _isTrainingPack.value = false
        }
    }

    fun retrainKnowledgePack(packId: String) {
        viewModelScope.launch {
            _isTrainingPack.value = true
            val updated = knowledgeTrainer.trainKnowledgePack(packId)
            _isTrainingPack.value = false
            if (updated != null) {
                _transientNotice.value = "Trained ${updated.chunkCount} chunks across ${updated.documentCount} files"
            }
        }
    }

    fun deleteTrainingDocument(packId: String, docId: String) {
        viewModelScope.launch {
            repository.deleteDocument(docId)
            knowledgeTrainer.trainKnowledgePack(packId)
        }
    }

    fun deleteKnowledgePack(packId: String) {
        viewModelScope.launch {
            repository.deletePack(packId)
            if (_selectedPackId.value == packId) {
                _selectedPackId.value = null
            }
        }
    }

    // --- Autonomous Local Agent Workspace ---
    fun runAutonomousAgentGoal(goal: String) {
        if (goal.isBlank() || _agentGoalRunning.value) return
        if (!engineState.value.isInitialized) {
            _transientNotice.value = "Load a local LiteRT-LM model in Model Hub to run autonomous agent goals."
            return
        }

        _agentGoalRunning.value = true
        val runId = UUID.randomUUID().toString()
        val startedAt = System.currentTimeMillis()
        val steps = mutableListOf<AgentToolStep>()

        viewModelScope.launch {
            repository.upsertAgentRun(
                AgentRunEntity(
                    id = runId,
                    goal = goal.trim(),
                    status = "Running",
                    startedAt = startedAt
                )
            )

            val tools = LocalAgentTools(
                context = getApplication(),
                repository = repository,
                knowledgeTrainer = knowledgeTrainer,
                activePackIdProvider = { _selectedPackId.value },
                onStepRecorded = { step ->
                    steps.add(step)
                    viewModelScope.launch {
                        repository.upsertAgentRun(
                            AgentRunEntity(
                                id = runId,
                                goal = goal.trim(),
                                status = "Running",
                                stepsJson = json.encodeToString(steps.toList()),
                                startedAt = startedAt
                            )
                        )
                    }
                }
            )

            val outputBuilder = StringBuilder()
            val currentSettings = settings.value
            val agentPrompt =
                "Execute this autonomous goal step-by-step using your local on-device tools as needed, " +
                    "then provide a concise summary of actions taken and findings:\n\nGoal: ${goal.trim()}"

            engineManager.streamPrompt(
                conversationKey = "agent_run_$runId",
                systemInstruction = "You are an autonomous local Android agent. Use your registered tools proactively to inspect data, create tasks/notes, compute math, or search the Knowledge Vault.",
                history = emptyList(),
                userPrompt = agentPrompt,
                imageBytesList = emptyList(),
                enableTools = true,
                agentTools = tools,
                topK = currentSettings.topK,
                topP = currentSettings.topP,
                temperature = 0.4,
                onChunk = { text, _ -> outputBuilder.append(text) },
                onComplete = {
                    viewModelScope.launch {
                        repository.upsertAgentRun(
                            AgentRunEntity(
                                id = runId,
                                goal = goal.trim(),
                                status = "Completed",
                                stepsJson = json.encodeToString(steps.toList()),
                                finalSummary = outputBuilder.toString().trim(),
                                startedAt = startedAt,
                                finishedAt = System.currentTimeMillis()
                            )
                        )
                        _agentGoalRunning.value = false
                    }
                },
                onError = { err ->
                    viewModelScope.launch {
                        repository.upsertAgentRun(
                            AgentRunEntity(
                                id = runId,
                                goal = goal.trim(),
                                status = "Failed",
                                stepsJson = json.encodeToString(steps.toList()),
                                finalSummary = err,
                                startedAt = startedAt,
                                finishedAt = System.currentTimeMillis()
                            )
                        )
                        _agentGoalRunning.value = false
                    }
                }
            )
        }
    }

    fun addManualTask(title: String, details: String, priority: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.upsertTask(
                LocalTaskEntity(
                    id = UUID.randomUUID().toString(),
                    title = title.trim(),
                    details = details.trim(),
                    priority = priority,
                    createdByAgent = false
                )
            )
        }
    }

    fun toggleTask(task: LocalTaskEntity) {
        viewModelScope.launch { repository.toggleTaskCompleted(task) }
    }

    fun deleteTask(id: String) {
        viewModelScope.launch { repository.deleteTask(id) }
    }

    fun addManualNote(title: String, content: String, tags: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.upsertNote(
                LocalNoteEntity(
                    id = UUID.randomUUID().toString(),
                    title = title.trim(),
                    content = content.trim(),
                    tags = tags.trim(),
                    createdByAgent = false
                )
            )
        }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    // --- Model Hub & Settings ---
    fun downloadBuiltInModel(spec: ModelSpec) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            modelManager.downloadModel(spec).onSuccess { path ->
                preferences.setSelectedModel(spec.id)
                _transientNotice.value = "${spec.displayName} ready locally"
                engineManager.ensureLoaded(
                    modelPath = path,
                    requestedBackend = settings.value.backend,
                    supportsVision = spec.supportsVision,
                    maxTokens = settings.value.maxTokens
                )
            }
        }
    }

    fun cancelActiveDownload() {
        downloadJob?.cancel()
        downloadJob = null
        modelManager.cancelActiveTransfer()
    }

    fun importCustomModel(uri: Uri) {
        viewModelScope.launch {
            modelManager.importLocalModelUri(uri).onSuccess { file ->
                preferences.setSelectedModel("custom", file.absolutePath)
                _transientNotice.value = "Imported ${file.name}"
                engineManager.ensureLoaded(
                    modelPath = file.absolutePath,
                    requestedBackend = settings.value.backend,
                    supportsVision = true,
                    maxTokens = settings.value.maxTokens
                )
            }
        }
    }

    fun activateModel(modelId: String, path: String) {
        viewModelScope.launch {
            preferences.setSelectedModel(modelId, if (modelId == "custom") path else null)
            val spec = ModelCatalog.findById(modelId)
            engineManager.ensureLoaded(
                modelPath = path,
                requestedBackend = settings.value.backend,
                supportsVision = spec?.supportsVision ?: true,
                maxTokens = settings.value.maxTokens
            )
        }
    }

    fun deleteDownloadedModel(path: String) {
        viewModelScope.launch {
            if (engineState.value.loadedModelPath == path) {
                engineManager.unload()
            }
            withContext(Dispatchers.IO) {
                modelManager.deleteModelFile(path)
            }
        }
    }

    fun setBackend(backend: InferenceBackend) {
        viewModelScope.launch { preferences.setBackend(backend) }
    }

    fun setSampling(temperature: Double, topP: Double, topK: Int, maxTokens: Int) {
        viewModelScope.launch { preferences.setSampling(temperature, topP, topK, maxTokens) }
    }

    fun setEnableThinking(enabled: Boolean) {
        viewModelScope.launch { preferences.setEnableThinking(enabled) }
    }

    fun setSpeakResponses(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSpeakResponses(enabled)
            if (!enabled) voiceController.stopSpeaking()
        }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch { preferences.setThemePreference(theme) }
    }

    private fun buildConversationTitle(prompt: String, attachments: List<ChatAttachment>): String {
        val clean = prompt.replace("\n", " ").trim()
        return when {
            clean.length > 36 -> clean.take(36).trimEnd() + "…"
            clean.isNotEmpty() -> clean
            attachments.isNotEmpty() -> attachments.first().displayName.take(32)
            else -> "New Chat"
        }
    }

    override fun onCleared() {
        cloudGenerationJob?.cancel()
        audioRecorderHelper.release()
        liveVoiceController.release()
        engineManager.shutdown()
        voiceController.release()
        super.onCleared()
    }
}
