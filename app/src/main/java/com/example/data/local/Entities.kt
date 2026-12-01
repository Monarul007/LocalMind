package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val activeKnowledgePackId: String? = null,
    val agentModeEnabled: Boolean = false,
    val searchGroundingEnabled: Boolean = false,
    val isPinned: Boolean = false,
    val modelName: String = "Gemma 4 E2B"
) {
    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "You are LocalMind, an intelligent AI assistant. Be clear, accurate, concise, and helpful."
    }
}

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId"), Index("timestamp")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val thinkingContent: String? = null,
    val attachmentsJson: String = "[]",
    val toolStepsJson: String = "[]",
    val retrievedSourcesJson: String = "[]",
    val webSourcesJson: String = "[]",
    val searchQueriesJson: String = "[]",
    val searchEntryPointHtml: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val latencyMs: Long = 0L,
    val tokenEstimate: Int = 0
)

@Entity(tableName = "knowledge_packs")
data class KnowledgePackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val systemInstruction: String,
    val fewShotExamplesJson: String = "[]",
    val documentCount: Int = 0,
    val chunkCount: Int = 0,
    val isTrained: Boolean = false,
    val topKeywordsSummary: String = "",
    val lastTrainedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "knowledge_documents",
    foreignKeys = [
        ForeignKey(
            entity = KnowledgePackEntity::class,
            parentColumns = ["id"],
            childColumns = ["packId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("packId")]
)
data class KnowledgeDocumentEntity(
    @PrimaryKey val id: String,
    val packId: String,
    val fileName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val chunkCount: Int,
    val rawText: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "knowledge_chunks",
    foreignKeys = [
        ForeignKey(
            entity = KnowledgePackEntity::class,
            parentColumns = ["id"],
            childColumns = ["packId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = KnowledgeDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["docId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("packId"), Index("docId")]
)
data class KnowledgeChunkEntity(
    @PrimaryKey val id: String,
    val packId: String,
    val docId: String,
    val docName: String,
    val chunkIndex: Int,
    val content: String,
    val termFreqJson: String
)

@Entity(tableName = "local_notes")
data class LocalNoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val tags: String = "",
    val createdByAgent: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_tasks")
data class LocalTaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val details: String = "",
    val dueDateLabel: String = "Anytime",
    val priority: String = "Normal",
    val isCompleted: Boolean = false,
    val createdByAgent: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_runs")
data class AgentRunEntity(
    @PrimaryKey val id: String,
    val goal: String,
    val status: String,
    val stepsJson: String = "[]",
    val finalSummary: String = "",
    val startedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null
)
