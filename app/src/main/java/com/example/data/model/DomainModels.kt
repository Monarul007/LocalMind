package com.example.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class AttachmentType {
    IMAGE,
    DOCUMENT
}

@Serializable
data class ChatAttachment(
    val id: String,
    val type: AttachmentType,
    val displayName: String,
    val mimeType: String,
    val localImagePath: String? = null,
    val extractedText: String? = null,
    val pageImagePaths: List<String> = emptyList(),
    val sizeBytes: Long = 0L
)

@Serializable
data class AgentToolStep(
    val toolName: String,
    val argumentsSummary: String,
    val resultSummary: String,
    val durationMs: Long = 0L,
    val success: Boolean = true
)

@Serializable
data class RetrievedSource(
    val docName: String,
    val chunkIndex: Int,
    val snippet: String,
    val score: Double
)

@Serializable
data class WebGroundingSource(
    val title: String,
    val uri: String,
    val domain: String? = null
)

@Serializable
data class FewShotExample(
    val userPrompt: String,
    val idealResponse: String
)

enum class MessageRole(val value: String) {
    USER("USER"),
    ASSISTANT("ASSISTANT"),
    SYSTEM("SYSTEM");

    companion object {
        fun fromValue(value: String): MessageRole =
            entries.firstOrNull { it.value == value } ?: USER
    }
}

enum class InferenceBackend(val label: String) {
    GPU("GPU (OpenCL)"),
    CPU("CPU")
}

data class ModelSpec(
    val id: String,
    val displayName: String,
    val family: String,
    val fileName: String,
    val huggingFaceRepo: String?,
    val approximateSizeBytes: Long,
    val sizeLabel: String,
    val supportsVision: Boolean,
    val supportsTools: Boolean,
    val supportsThinking: Boolean,
    val description: String
) {
    val downloadUrl: String?
        get() = huggingFaceRepo?.let { "https://huggingface.co/$it/resolve/main/$fileName" }
}

data class LocalModelStatus(
    val spec: ModelSpec,
    val isDownloaded: Boolean,
    val localPath: String?,
    val actualSizeBytes: Long = 0L
)
