package com.example.data.local

import com.example.data.model.AgentToolStep
import com.example.data.model.ChatAttachment
import com.example.data.model.FewShotExample
import com.example.data.model.RetrievedSource
import com.example.data.model.WebGroundingSource
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ChatRepository(
    private val db: AppDatabase
) {
    private val conversationDao = db.conversationDao()
    private val messageDao = db.messageDao()
    private val knowledgeDao = db.knowledgeDao()
    private val agentDao = db.agentWorkspaceDao()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val conversations: Flow<List<ConversationEntity>> = conversationDao.observeAllConversations()
    val knowledgePacks: Flow<List<KnowledgePackEntity>> = knowledgeDao.observePacks()
    val notes: Flow<List<LocalNoteEntity>> = agentDao.observeNotes()
    val tasks: Flow<List<LocalTaskEntity>> = agentDao.observeTasks()
    val agentRuns: Flow<List<AgentRunEntity>> = agentDao.observeAgentRuns()

    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        conversationDao.observeConversation(conversationId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessages(conversationId)

    fun observeDocuments(packId: String): Flow<List<KnowledgeDocumentEntity>> =
        knowledgeDao.observeDocuments(packId)

    suspend fun getConversation(id: String): ConversationEntity? =
        conversationDao.getConversationById(id)

    suspend fun getMessagesOnce(conversationId: String): List<MessageEntity> =
        messageDao.getMessagesOnce(conversationId)

    suspend fun createConversation(
        title: String = "New Chat",
        systemPrompt: String = ConversationEntity.DEFAULT_SYSTEM_PROMPT,
        activeKnowledgePackId: String? = null,
        agentModeEnabled: Boolean = false,
        searchGroundingEnabled: Boolean = false,
        modelName: String = "Gemma 4 E2B"
    ): ConversationEntity {
        val now = System.currentTimeMillis()
        val entity = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
            systemPrompt = systemPrompt,
            activeKnowledgePackId = activeKnowledgePackId,
            agentModeEnabled = agentModeEnabled,
            searchGroundingEnabled = searchGroundingEnabled,
            modelName = modelName
        )
        conversationDao.upsertConversation(entity)
        return entity
    }

    suspend fun upsertConversation(conversation: ConversationEntity) {
        conversationDao.upsertConversation(conversation)
    }

    suspend fun renameConversation(id: String, title: String) {
        conversationDao.updateTitle(id, title)
    }

    suspend fun togglePinConversation(id: String, pinned: Boolean) {
        conversationDao.updatePinned(id, pinned)
    }

    suspend fun deleteConversation(id: String) {
        conversationDao.deleteConversationById(id)
    }

    suspend fun setConversationKnowledgePack(id: String, packId: String?) {
        conversationDao.updateKnowledgePack(id, packId)
    }

    suspend fun setConversationAgentMode(id: String, enabled: Boolean) {
        conversationDao.updateAgentMode(id, enabled)
    }

    suspend fun setConversationSearchGrounding(id: String, enabled: Boolean) {
        conversationDao.updateSearchGrounding(id, enabled)
    }

    suspend fun saveMessage(
        id: String = UUID.randomUUID().toString(),
        conversationId: String,
        role: String,
        content: String,
        thinkingContent: String? = null,
        attachments: List<ChatAttachment> = emptyList(),
        toolSteps: List<AgentToolStep> = emptyList(),
        retrievedSources: List<RetrievedSource> = emptyList(),
        webSources: List<WebGroundingSource> = emptyList(),
        searchQueries: List<String> = emptyList(),
        searchEntryPointHtml: String? = null,
        timestamp: Long = System.currentTimeMillis(),
        latencyMs: Long = 0L,
        tokenEstimate: Int = 0
    ): MessageEntity {
        val msg = MessageEntity(
            id = id,
            conversationId = conversationId,
            role = role,
            content = content,
            thinkingContent = thinkingContent,
            attachmentsJson = json.encodeToString(attachments),
            toolStepsJson = json.encodeToString(toolSteps),
            retrievedSourcesJson = json.encodeToString(retrievedSources),
            webSourcesJson = json.encodeToString(webSources),
            searchQueriesJson = json.encodeToString(searchQueries),
            searchEntryPointHtml = searchEntryPointHtml,
            timestamp = timestamp,
            latencyMs = latencyMs,
            tokenEstimate = tokenEstimate
        )
        messageDao.upsertMessage(msg)
        conversationDao.getConversationById(conversationId)?.let { conv ->
            conversationDao.upsertConversation(conv.copy(updatedAt = System.currentTimeMillis()))
        }
        return msg
    }

    suspend fun deleteMessagesAfter(conversationId: String, timestamp: Long) {
        messageDao.deleteMessagesAfter(conversationId, timestamp)
    }

    fun decodeAttachments(raw: String): List<ChatAttachment> =
        runCatching { json.decodeFromString<List<ChatAttachment>>(raw) }.getOrDefault(emptyList())

    fun decodeToolSteps(raw: String): List<AgentToolStep> =
        runCatching { json.decodeFromString<List<AgentToolStep>>(raw) }.getOrDefault(emptyList())

    fun decodeSources(raw: String): List<RetrievedSource> =
        runCatching { json.decodeFromString<List<RetrievedSource>>(raw) }.getOrDefault(emptyList())

    fun decodeWebSources(raw: String): List<WebGroundingSource> =
        runCatching { json.decodeFromString<List<WebGroundingSource>>(raw) }.getOrDefault(emptyList())

    fun decodeSearchQueries(raw: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())

    fun decodeFewShotExamples(raw: String): List<FewShotExample> =
        runCatching { json.decodeFromString<List<FewShotExample>>(raw) }.getOrDefault(emptyList())

    fun encodeFewShotExamples(examples: List<FewShotExample>): String =
        json.encodeToString(examples)

    suspend fun getPackById(packId: String): KnowledgePackEntity? =
        knowledgeDao.getPackById(packId)

    suspend fun upsertPack(pack: KnowledgePackEntity) = knowledgeDao.upsertPack(pack)

    suspend fun deletePack(packId: String) = knowledgeDao.deletePack(packId)

    suspend fun getDocumentsOnce(packId: String): List<KnowledgeDocumentEntity> =
        knowledgeDao.getDocumentsOnce(packId)

    suspend fun upsertDocument(doc: KnowledgeDocumentEntity) = knowledgeDao.upsertDocument(doc)

    suspend fun deleteDocument(docId: String) = knowledgeDao.deleteDocument(docId)

    suspend fun replaceChunksForPack(packId: String, chunks: List<KnowledgeChunkEntity>) {
        knowledgeDao.deleteChunksForPack(packId)
        if (chunks.isNotEmpty()) {
            knowledgeDao.insertChunks(chunks)
        }
    }

    suspend fun getChunksForPack(packId: String): List<KnowledgeChunkEntity> =
        knowledgeDao.getChunksForPack(packId)

    suspend fun getAllChunks(): List<KnowledgeChunkEntity> = knowledgeDao.getAllChunks()

    // Agent workspace CRUD
    suspend fun getNotesOnce(): List<LocalNoteEntity> = agentDao.getNotesOnce()
    suspend fun upsertNote(note: LocalNoteEntity) = agentDao.upsertNote(note)
    suspend fun deleteNote(id: String) = agentDao.deleteNote(id)

    suspend fun getTasksOnce(): List<LocalTaskEntity> = agentDao.getTasksOnce()
    suspend fun upsertTask(task: LocalTaskEntity) = agentDao.upsertTask(task)
    suspend fun toggleTaskCompleted(task: LocalTaskEntity) =
        agentDao.updateTask(task.copy(isCompleted = !task.isCompleted))
    suspend fun deleteTask(id: String) = agentDao.deleteTask(id)

    suspend fun upsertAgentRun(run: AgentRunEntity) = agentDao.upsertAgentRun(run)
    suspend fun deleteAgentRun(id: String) = agentDao.deleteAgentRun(id)
}
