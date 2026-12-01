package com.example

import androidx.room.InvalidationTracker
import com.example.agent.SafeMathEvaluator
import com.example.ai.CloudGeminiService
import com.example.ai.ModelCatalog
import com.example.data.local.AgentRunEntity
import com.example.data.local.AgentWorkspaceDao
import com.example.data.local.AppDatabase
import com.example.data.local.ChatRepository
import com.example.data.local.ConversationDao
import com.example.data.local.ConversationEntity
import com.example.data.local.KnowledgeChunkEntity
import com.example.data.local.KnowledgeDao
import com.example.data.local.KnowledgeDocumentEntity
import com.example.data.local.KnowledgePackEntity
import com.example.data.local.LocalNoteEntity
import com.example.data.local.LocalTaskEntity
import com.example.data.local.MessageDao
import com.example.data.local.MessageEntity
import com.example.data.model.AgentToolStep
import com.example.data.model.AttachmentType
import com.example.data.model.ChatAttachment
import com.example.data.model.FewShotExample
import com.example.data.model.MessageRole
import com.example.data.model.RetrievedSource
import com.example.data.model.WebGroundingSource
import com.example.rag.LocalKnowledgeTrainer
import com.example.voice.AudioRecorderHelper
import com.example.voice.LiveVoiceController
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalMindQaTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setupMain() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDownMain() {
        Dispatchers.resetMain()
    }

    @Test
    fun chatRepository_saveMessage_preservesConversationHistoryAndTouchesTimestamp() = runTest {
        val db = InMemoryAppDatabase()
        val repo = ChatRepository(db)

        val conv = repo.createConversation(
            title = "Gemma Offline QA",
            searchGroundingEnabled = true,
            modelName = "Gemma 4 E2B"
        )

        val userMsg = repo.saveMessage(
            conversationId = conv.id,
            role = MessageRole.USER.value,
            content = "Summarize Android on-device AI",
            attachments = listOf(
                ChatAttachment(
                    id = "att-1",
                    type = AttachmentType.DOCUMENT,
                    displayName = "notes.txt",
                    mimeType = "text/plain",
                    extractedText = "LiteRT-LM supports Gemma 4.",
                    sizeBytes = 128L
                )
            ),
            timestamp = 1000L
        )

        val assistantMsg = repo.saveMessage(
            conversationId = conv.id,
            role = MessageRole.ASSISTANT.value,
            content = "LiteRT-LM runs Gemma 4 E2B locally with streaming.",
            thinkingContent = "Check on-device context.",
            toolSteps = listOf(
                AgentToolStep("search_knowledge_vault", "query=Gemma", "Found 1 excerpt", 12L, true)
            ),
            retrievedSources = listOf(
                RetrievedSource("notes.txt", 0, "LiteRT-LM supports Gemma 4.", 1.9)
            ),
            webSources = listOf(
                WebGroundingSource("Android AI Docs", "https://developer.android.com/ai", "developer.android.com")
            ),
            searchQueries = listOf("Android LiteRT-LM Gemma 4"),
            timestamp = 2000L,
            latencyMs = 420L,
            tokenEstimate = 12
        )

        // Critical regression check: saving assistant response must NOT cascade-delete prior messages
        assertEquals(0, db.fakeConversationDao.destructiveReplaceCount)
        assertEquals(2, db.fakeConversationDao.touchCount)

        val persistedMessages = repo.observeMessages(conv.id).first()
        assertEquals(2, persistedMessages.size)
        assertEquals(userMsg.id, persistedMessages[0].id)
        assertEquals(assistantMsg.id, persistedMessages[1].id)
        assertEquals("LiteRT-LM runs Gemma 4 E2B locally with streaming.", persistedMessages[1].content)

        // Verify conversation appears in history drawer flow
        val allConversations = repo.conversations.first()
        assertEquals(1, allConversations.size)
        assertEquals(conv.id, allConversations.first().id)

        // Verify JSON payloads round-trip cleanly
        val decodedAttachments = repo.decodeAttachments(persistedMessages[0].attachmentsJson)
        assertEquals(1, decodedAttachments.size)
        assertEquals("notes.txt", decodedAttachments.first().displayName)

        val decodedTools = repo.decodeToolSteps(persistedMessages[1].toolStepsJson)
        assertEquals(1, decodedTools.size)
        assertEquals("search_knowledge_vault", decodedTools.first().toolName)

        val decodedWeb = repo.decodeWebSources(persistedMessages[1].webSourcesJson)
        assertEquals(1, decodedWeb.size)
        assertEquals("https://developer.android.com/ai", decodedWeb.first().uri)
    }

    @Test
    fun chatRepository_deleteMessagesAfter_supportsCleanRegeneration() = runTest {
        val db = InMemoryAppDatabase()
        val repo = ChatRepository(db)
        val conv = repo.createConversation(title = "Regenerate Check")

        repo.saveMessage(conversationId = conv.id, role = MessageRole.USER.value, content = "First question", timestamp = 100L)
        repo.saveMessage(conversationId = conv.id, role = MessageRole.ASSISTANT.value, content = "Old answer", timestamp = 200L)

        repo.deleteMessagesAfter(conv.id, 100L)
        val remaining = repo.getMessagesOnce(conv.id)
        assertEquals(1, remaining.size)
        assertEquals("First question", remaining.first().content)
    }

    @Test
    fun knowledgeTrainer_indexesDocumentsAndRetrievesRankedContextWithoutLosingDocs() = runTest {
        val db = InMemoryAppDatabase()
        val repo = ChatRepository(db)
        val trainer = LocalKnowledgeTrainer(repo)

        val pack = KnowledgePackEntity(
            id = "pack-1",
            name = "Robotics Manual",
            description = "On-device field diagnostics",
            systemInstruction = "Cite maintenance steps precisely."
        )
        repo.upsertPack(pack)

        trainer.addDocumentToPack(
            packId = pack.id,
            fileName = "battery_guide.md",
            mimeType = "text/markdown",
            fileSizeBytes = 512L,
            rawText = "Lithium cells must stay between 20C and 45C during fast charging. Always inspect thermal sensors before calibration."
        )
        trainer.addDocumentToPack(
            packId = pack.id,
            fileName = "motor_specs.txt",
            mimeType = "text/plain",
            fileSizeBytes = 256L,
            rawText = "Brushless servo torque peak is 12 Nm at 48V."
        )

        val updatedPack = repo.getPackById(pack.id)
        assertNotNull(updatedPack)
        assertTrue(updatedPack!!.isTrained)
        assertEquals(2, updatedPack.documentCount)
        assertTrue(updatedPack.chunkCount >= 2)
        assertEquals(2, repo.getDocumentsOnce(pack.id).size)

        val results = trainer.retrieveRelevant(pack.id, "thermal sensors fast charging", topK = 2)
        assertTrue(results.isNotEmpty())
        assertEquals("battery_guide.md", results.first().docName)

        val prompt = trainer.buildAugmentedSystemInstruction(
            baseInstruction = ConversationEntity.DEFAULT_SYSTEM_PROMPT,
            pack = updatedPack,
            fewShots = listOf(FewShotExample("Safe temp?", "20C to 45C.")),
            retrievedSources = results,
            agentModeEnabled = true
        )
        assertTrue(prompt.contains("Robotics Manual"))
        assertTrue(prompt.contains("battery_guide.md"))
        assertTrue(prompt.contains("[Local Agent Mode Active]"))
    }

    @Test
    fun liveVoiceController_mergesTranscriptChunksAndMaintainsTurns() {
        assertEquals("Hello world", LiveVoiceController.mergeTranscriptText("Hello", "world"))
        assertEquals("Hello world!", LiveVoiceController.mergeTranscriptText("Hello world", "!"))
        assertEquals("Hello world", LiveVoiceController.mergeTranscriptText("Hello", "Hello world"))

        val controller = LiveVoiceController(CloudGeminiService())
        controller.selectVoice("Puck")
        assertEquals("Puck", controller.state.value.voiceName)

        controller.appendTurnChunk(isUser = true, chunk = "Hey")
        controller.appendTurnChunk(isUser = true, chunk = "LocalMind")
        controller.appendTurnChunk(isUser = false, chunk = "Hi there,")
        controller.appendTurnChunk(isUser = false, chunk = "how can I help?")

        val turns = controller.state.value.turns
        assertEquals(2, turns.size)
        assertTrue(turns[0].isUser)
        assertEquals("Hey LocalMind", turns[0].text)
        assertFalse(turns[1].isUser)
        assertEquals("Hi there, how can I help?", turns[1].text)

        controller.clearTranscript()
        assertTrue(controller.state.value.turns.isEmpty())
    }

    @Test
    fun audioRecorderHelper_buildsValid16kHzMonoWavHeader() {
        val helper = AudioRecorderHelper()
        val pcm = ByteArray(320) { 0x1A }
        val wav = helper.buildWavBytes(pcm)

        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcm.size, buf.getInt(4))
        assertEquals(1.toShort(), buf.getShort(20)) // PCM format
        assertEquals(1.toShort(), buf.getShort(22)) // Mono
        assertEquals(16_000, buf.getInt(24)) // Sample rate
        assertEquals(pcm.size, buf.getInt(40)) // Data chunk size
    }

    @Test
    fun safeMathEvaluator_evaluatesComplexExpressionsAndRejectsDivideByZero() {
        assertEquals(25.0, SafeMathEvaluator.evaluate("5 + 4 * 5"), 1e-6)
        assertEquals(15.0, SafeMathEvaluator.evaluate("(5 + 4) * 5 / 3"), 1e-6)
        assertEquals(12.0, SafeMathEvaluator.evaluate("sqrt(144)"), 1e-6)
        assertEquals(8.0, SafeMathEvaluator.evaluate("2^3"), 1e-6)
        assertEquals(-7.5, SafeMathEvaluator.evaluate("-3 * 2.5"), 1e-6)

        try {
            SafeMathEvaluator.evaluate("10 / 0")
            fail("Expected ArithmeticException for division by zero")
        } catch (_: ArithmeticException) {
            // Expected
        }
    }

    @Test
    fun cloudAndLocalModelCatalog_useSupportedFreeTierModels() {
        assertEquals("gemini-3.8-flash", CloudGeminiService.SEARCH_MODEL_ID)
        assertEquals("gemini-3.8-flash", CloudGeminiService.TRANSCRIBE_MODEL_ID)
        assertEquals("gemini-3.1-flash-live-preview", CloudGeminiService.LIVE_MODEL_ID)

        val gemma = ModelCatalog.findById("gemma-4-e2b")
        val qwen = ModelCatalog.findById("qwen3-0.6b")
        assertNotNull(gemma)
        assertNotNull(qwen)
        assertTrue(gemma!!.supportsVision)
        assertFalse(qwen!!.supportsVision)
    }

    // --- In-memory Room AppDatabase double simulating CASCADE deletes accurately ---
    private class InMemoryAppDatabase : AppDatabase() {
        val fakeConversationDao = FakeConversationDao()
        val fakeMessageDao = FakeMessageDao(fakeConversationDao)
        val fakeKnowledgeDao = FakeKnowledgeDao()
        val fakeAgentDao = FakeAgentDao()

        init {
            fakeConversationDao.onDeleteCascade = { convId ->
                fakeMessageDao.deleteAllForConversation(convId)
            }
        }

        override fun conversationDao(): ConversationDao = fakeConversationDao
        override fun messageDao(): MessageDao = fakeMessageDao
        override fun knowledgeDao(): KnowledgeDao = fakeKnowledgeDao
        override fun agentWorkspaceDao(): AgentWorkspaceDao = fakeAgentDao

        override fun createInvalidationTracker(): InvalidationTracker {
            return InvalidationTracker(
                this,
                emptyMap(),
                emptyMap(),
                "conversations",
                "messages",
                "knowledge_packs",
                "knowledge_documents",
                "knowledge_chunks",
                "local_notes",
                "local_tasks",
                "agent_runs"
            )
        }

        override fun clearAllTables() {
            fakeConversationDao.clear()
            fakeMessageDao.clear()
            fakeKnowledgeDao.clear()
            fakeAgentDao.clear()
        }
    }

    private class FakeConversationDao : ConversationDao {
        private val items = MutableStateFlow<Map<String, ConversationEntity>>(emptyMap())
        var onDeleteCascade: ((String) -> Unit)? = null
        var destructiveReplaceCount = 0
        var touchCount = 0

        fun clear() {
            items.value = emptyMap()
        }

        private fun sorted(map: Map<String, ConversationEntity>): List<ConversationEntity> =
            map.values.sortedWith(
                compareByDescending<ConversationEntity> { it.isPinned }
                    .thenByDescending { it.updatedAt }
            )

        override fun observeAllConversations(): Flow<List<ConversationEntity>> =
            items.map(::sorted)

        override fun observeConversation(id: String): Flow<ConversationEntity?> =
            items.map { it[id] }

        override suspend fun getConversationById(id: String): ConversationEntity? = items.value[id]

        override suspend fun upsertConversation(conversation: ConversationEntity) {
            // @Upsert updates in place without deleting parent row
            items.value = items.value + (conversation.id to conversation)
        }

        override suspend fun deleteConversationById(id: String) {
            items.value = items.value - id
            onDeleteCascade?.invoke(id)
        }

        override suspend fun updateTitle(id: String, title: String, updatedAt: Long) {
            items.value[id]?.let {
                items.value = items.value + (id to it.copy(title = title, updatedAt = updatedAt))
            }
        }

        override suspend fun touchConversation(id: String, updatedAt: Long) {
            touchCount++
            items.value[id]?.let {
                items.value = items.value + (id to it.copy(updatedAt = updatedAt))
            }
        }

        override suspend fun updatePinned(id: String, pinned: Boolean) {
            items.value[id]?.let {
                items.value = items.value + (id to it.copy(isPinned = pinned))
            }
        }

        override suspend fun updateKnowledgePack(id: String, packId: String?, updatedAt: Long) {
            items.value[id]?.let {
                items.value = items.value + (id to it.copy(activeKnowledgePackId = packId, updatedAt = updatedAt))
            }
        }

        override suspend fun updateAgentMode(id: String, enabled: Boolean, updatedAt: Long) {
            items.value[id]?.let {
                items.value = items.value + (id to it.copy(agentModeEnabled = enabled, updatedAt = updatedAt))
            }
        }

        override suspend fun updateSearchGrounding(id: String, enabled: Boolean, updatedAt: Long) {
            items.value[id]?.let {
                items.value = items.value + (id to it.copy(searchGroundingEnabled = enabled, updatedAt = updatedAt))
            }
        }
    }

    private class FakeMessageDao(
        private val convDao: FakeConversationDao
    ) : MessageDao {
        private val items = MutableStateFlow<Map<String, MessageEntity>>(emptyMap())

        fun clear() {
            items.value = emptyMap()
        }

        fun deleteAllForConversation(conversationId: String) {
            items.value = items.value.filterValues { it.conversationId != conversationId }
        }

        override fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
            items.map { map ->
                map.values.filter { it.conversationId == conversationId }.sortedBy { it.timestamp }
            }

        override suspend fun getMessagesOnce(conversationId: String): List<MessageEntity> =
            items.value.values.filter { it.conversationId == conversationId }.sortedBy { it.timestamp }

        override suspend fun upsertMessage(message: MessageEntity) {
            checkNotNull(convDao.getConversationById(message.conversationId)) {
                "Foreign key constraint failed for conversation ${message.conversationId}"
            }
            items.value = items.value + (message.id to message)
        }

        override suspend fun deleteMessageById(id: String) {
            items.value = items.value - id
        }

        override suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long) {
            items.value = items.value.filterValues {
                !(it.conversationId == conversationId && it.timestamp > afterTimestamp)
            }
        }
    }

    private class FakeKnowledgeDao : KnowledgeDao {
        private val packs = MutableStateFlow<Map<String, KnowledgePackEntity>>(emptyMap())
        private val docs = MutableStateFlow<Map<String, KnowledgeDocumentEntity>>(emptyMap())
        private val chunks = MutableStateFlow<Map<String, KnowledgeChunkEntity>>(emptyMap())

        fun clear() {
            packs.value = emptyMap()
            docs.value = emptyMap()
            chunks.value = emptyMap()
        }

        override fun observePacks(): Flow<List<KnowledgePackEntity>> =
            packs.map { it.values.sortedByDescending { p -> p.createdAt } }

        override suspend fun getPackById(packId: String): KnowledgePackEntity? = packs.value[packId]

        override suspend fun upsertPack(pack: KnowledgePackEntity) {
            packs.value = packs.value + (pack.id to pack)
        }

        override suspend fun deletePack(packId: String) {
            packs.value = packs.value - packId
            docs.value = docs.value.filterValues { it.packId != packId }
            chunks.value = chunks.value.filterValues { it.packId != packId }
        }

        override fun observeDocuments(packId: String): Flow<List<KnowledgeDocumentEntity>> =
            docs.map { it.values.filter { d -> d.packId == packId }.sortedByDescending { d -> d.addedAt } }

        override suspend fun getDocumentsOnce(packId: String): List<KnowledgeDocumentEntity> =
            docs.value.values.filter { it.packId == packId }.sortedByDescending { it.addedAt }

        override suspend fun upsertDocument(doc: KnowledgeDocumentEntity) {
            docs.value = docs.value + (doc.id to doc)
        }

        override suspend fun deleteDocument(docId: String) {
            docs.value = docs.value - docId
            chunks.value = chunks.value.filterValues { it.docId != docId }
        }

        override suspend fun insertChunks(chunks: List<KnowledgeChunkEntity>) {
            this.chunks.value = this.chunks.value + chunks.associateBy { it.id }
        }

        override suspend fun deleteChunksForPack(packId: String) {
            chunks.value = chunks.value.filterValues { it.packId != packId }
        }

        override suspend fun getChunksForPack(packId: String): List<KnowledgeChunkEntity> =
            chunks.value.values.filter { it.packId == packId }

        override suspend fun getAllChunks(): List<KnowledgeChunkEntity> =
            chunks.value.values.toList()
    }

    private class FakeAgentDao : AgentWorkspaceDao {
        private val notes = MutableStateFlow<Map<String, LocalNoteEntity>>(emptyMap())
        private val tasks = MutableStateFlow<Map<String, LocalTaskEntity>>(emptyMap())
        private val runs = MutableStateFlow<Map<String, AgentRunEntity>>(emptyMap())

        fun clear() {
            notes.value = emptyMap()
            tasks.value = emptyMap()
            runs.value = emptyMap()
        }

        override fun observeNotes(): Flow<List<LocalNoteEntity>> =
            notes.map { it.values.sortedByDescending { n -> n.updatedAt } }

        override suspend fun getNotesOnce(): List<LocalNoteEntity> =
            notes.value.values.sortedByDescending { it.updatedAt }

        override suspend fun upsertNote(note: LocalNoteEntity) {
            notes.value = notes.value + (note.id to note)
        }

        override suspend fun deleteNote(id: String) {
            notes.value = notes.value - id
        }

        override fun observeTasks(): Flow<List<LocalTaskEntity>> =
            tasks.map { it.values.sortedWith(compareBy<LocalTaskEntity> { t -> t.isCompleted }.thenByDescending { t -> t.createdAt }) }

        override suspend fun getTasksOnce(): List<LocalTaskEntity> =
            tasks.value.values.sortedWith(compareBy<LocalTaskEntity> { it.isCompleted }.thenByDescending { it.createdAt })

        override suspend fun upsertTask(task: LocalTaskEntity) {
            tasks.value = tasks.value + (task.id to task)
        }

        override suspend fun updateTask(task: LocalTaskEntity) {
            tasks.value = tasks.value + (task.id to task)
        }

        override suspend fun deleteTask(id: String) {
            tasks.value = tasks.value - id
        }

        override fun observeAgentRuns(): Flow<List<AgentRunEntity>> =
            runs.map { it.values.sortedByDescending { r -> r.startedAt } }

        override suspend fun upsertAgentRun(run: AgentRunEntity) {
            runs.value = runs.value + (run.id to run)
        }

        override suspend fun deleteAgentRun(id: String) {
            runs.value = runs.value - id
        }
    }
}
