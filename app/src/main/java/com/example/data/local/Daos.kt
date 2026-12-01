package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAllConversations(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    fun observeConversation(id: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversationById(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversationById(id: String)

    @Query("UPDATE conversations SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE conversations SET isPinned = :pinned WHERE id = :id")
    suspend fun updatePinned(id: String, pinned: Boolean)

    @Query("UPDATE conversations SET activeKnowledgePackId = :packId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateKnowledgePack(id: String, packId: String?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE conversations SET agentModeEnabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateAgentMode(id: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE conversations SET searchGroundingEnabled = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateSearchGrounding(id: String, enabled: Boolean, updatedAt: Long = System.currentTimeMillis())
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeMessages(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    suspend fun getMessagesOnce(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessageById(id: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND timestamp > :afterTimestamp")
    suspend fun deleteMessagesAfter(conversationId: String, afterTimestamp: Long)
}

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM knowledge_packs ORDER BY createdAt DESC")
    fun observePacks(): Flow<List<KnowledgePackEntity>>

    @Query("SELECT * FROM knowledge_packs WHERE id = :packId LIMIT 1")
    suspend fun getPackById(packId: String): KnowledgePackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPack(pack: KnowledgePackEntity)

    @Query("DELETE FROM knowledge_packs WHERE id = :packId")
    suspend fun deletePack(packId: String)

    @Query("SELECT * FROM knowledge_documents WHERE packId = :packId ORDER BY addedAt DESC")
    fun observeDocuments(packId: String): Flow<List<KnowledgeDocumentEntity>>

    @Query("SELECT * FROM knowledge_documents WHERE packId = :packId ORDER BY addedAt DESC")
    suspend fun getDocumentsOnce(packId: String): List<KnowledgeDocumentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: KnowledgeDocumentEntity)

    @Query("DELETE FROM knowledge_documents WHERE id = :docId")
    suspend fun deleteDocument(docId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<KnowledgeChunkEntity>)

    @Query("DELETE FROM knowledge_chunks WHERE packId = :packId")
    suspend fun deleteChunksForPack(packId: String)

    @Query("SELECT * FROM knowledge_chunks WHERE packId = :packId")
    suspend fun getChunksForPack(packId: String): List<KnowledgeChunkEntity>

    @Query("SELECT * FROM knowledge_chunks")
    suspend fun getAllChunks(): List<KnowledgeChunkEntity>
}

@Dao
interface AgentWorkspaceDao {
    @Query("SELECT * FROM local_notes ORDER BY updatedAt DESC")
    fun observeNotes(): Flow<List<LocalNoteEntity>>

    @Query("SELECT * FROM local_notes ORDER BY updatedAt DESC")
    suspend fun getNotesOnce(): List<LocalNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: LocalNoteEntity)

    @Query("DELETE FROM local_notes WHERE id = :id")
    suspend fun deleteNote(id: String)

    @Query("SELECT * FROM local_tasks ORDER BY isCompleted ASC, createdAt DESC")
    fun observeTasks(): Flow<List<LocalTaskEntity>>

    @Query("SELECT * FROM local_tasks ORDER BY isCompleted ASC, createdAt DESC")
    suspend fun getTasksOnce(): List<LocalTaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: LocalTaskEntity)

    @Update
    suspend fun updateTask(task: LocalTaskEntity)

    @Query("DELETE FROM local_tasks WHERE id = :id")
    suspend fun deleteTask(id: String)

    @Query("SELECT * FROM agent_runs ORDER BY startedAt DESC")
    fun observeAgentRuns(): Flow<List<AgentRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgentRun(run: AgentRunEntity)

    @Query("DELETE FROM agent_runs WHERE id = :id")
    suspend fun deleteAgentRun(id: String)
}
