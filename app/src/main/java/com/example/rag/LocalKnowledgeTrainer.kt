package com.example.rag

import com.example.data.local.ChatRepository
import com.example.data.local.KnowledgeChunkEntity
import com.example.data.local.KnowledgeDocumentEntity
import com.example.data.local.KnowledgePackEntity
import com.example.data.model.FewShotExample
import com.example.data.model.RetrievedSource
import java.util.UUID
import kotlin.math.ln
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LocalKnowledgeTrainer(
    private val repository: ChatRepository
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
        "have", "has", "had", "not", "but", "you", "your", "can", "will", "into",
        "about", "which", "when", "where", "what", "who", "how", "why", "all",
        "any", "each", "more", "most", "other", "some", "such", "only", "own",
        "same", "than", "too", "very", "just", "also", "been", "being", "their",
        "there", "these", "those", "then", "them", "they", "our", "out", "use"
    )

    suspend fun addDocumentToPack(
        packId: String,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        rawText: String
    ): KnowledgeDocumentEntity = withContext(Dispatchers.Default) {
        val docId = UUID.randomUUID().toString()
        val chunks = chunkText(rawText)
        val doc = KnowledgeDocumentEntity(
            id = docId,
            packId = packId,
            fileName = fileName,
            mimeType = mimeType,
            fileSizeBytes = fileSizeBytes,
            chunkCount = chunks.size,
            rawText = rawText
        )
        repository.upsertDocument(doc)
        // Re-index pack automatically so newly added files are ready
        trainKnowledgePack(packId)
        doc
    }

    suspend fun trainKnowledgePack(packId: String): KnowledgePackEntity? =
        withContext(Dispatchers.Default) {
            val pack = repository.getPackById(packId) ?: return@withContext null
            val docs = repository.getDocumentsOnce(packId)

            val allChunks = mutableListOf<KnowledgeChunkEntity>()
            val globalTermCounts = mutableMapOf<String, Int>()

            for (doc in docs) {
                val pieces = chunkText(doc.rawText)
                pieces.forEachIndexed { index, text ->
                    val tf = computeTermFreq(text)
                    tf.forEach { (term, count) ->
                        globalTermCounts[term] = (globalTermCounts[term] ?: 0) + count
                    }
                    allChunks.add(
                        KnowledgeChunkEntity(
                            id = UUID.randomUUID().toString(),
                            packId = packId,
                            docId = doc.id,
                            docName = doc.fileName,
                            chunkIndex = index,
                            content = text,
                            termFreqJson = json.encodeToString(tf)
                        )
                    )
                }
            }

            repository.replaceChunksForPack(packId, allChunks)

            val topKeywords = globalTermCounts.entries
                .sortedByDescending { it.value }
                .take(10)
                .joinToString(", ") { it.key }

            val updated = pack.copy(
                documentCount = docs.size,
                chunkCount = allChunks.size,
                isTrained = allChunks.isNotEmpty(),
                topKeywordsSummary = topKeywords,
                lastTrainedAt = System.currentTimeMillis()
            )
            repository.upsertPack(updated)
            updated
        }

    suspend fun retrieveRelevant(
        packId: String?,
        query: String,
        topK: Int = 4
    ): List<RetrievedSource> = withContext(Dispatchers.Default) {
        val chunks = if (packId != null) {
            repository.getChunksForPack(packId)
        } else {
            repository.getAllChunks()
        }
        if (chunks.isEmpty() || query.isBlank()) return@withContext emptyList()

        val queryTerms = tokenize(query)
        if (queryTerms.isEmpty()) return@withContext emptyList()

        val totalDocs = chunks.size.toDouble()
        val avgLen = chunks.map { it.content.length.toDouble() }.average().coerceAtLeast(1.0)

        val decodedTfs = chunks.map { chunk ->
            chunk to runCatching { json.decodeFromString<Map<String, Int>>(chunk.termFreqJson) }
                .getOrDefault(emptyMap())
        }

        // Document frequency per query term
        val dfMap = queryTerms.distinct().associateWith { term ->
            decodedTfs.count { (_, tf) -> tf.containsKey(term) }.coerceAtLeast(1)
        }

        val k1 = 1.5
        val b = 0.75

        val scored = decodedTfs.mapNotNull { (chunk, tf) ->
            var score = 0.0
            val docLen = chunk.content.length.toDouble()
            for (term in queryTerms) {
                val freq = (tf[term] ?: 0).toDouble()
                if (freq > 0.0) {
                    val df = (dfMap[term] ?: 1).toDouble()
                    val idf = ln((totalDocs - df + 0.5) / (df + 0.5) + 1.0)
                    val num = freq * (k1 + 1.0)
                    val den = freq + k1 * (1.0 - b + b * (docLen / avgLen))
                    score += idf * (num / den)
                }
            }
            // Boost exact phrase matches
            if (chunk.content.contains(query.trim(), ignoreCase = true)) {
                score += 2.5
            }
            if (score > 0.05) {
                RetrievedSource(
                    docName = chunk.docName,
                    chunkIndex = chunk.chunkIndex,
                    snippet = chunk.content,
                    score = score
                )
            } else {
                null
            }
        }

        scored.sortedByDescending { it.score }.take(topK)
    }

    fun buildAugmentedSystemInstruction(
        baseInstruction: String,
        pack: KnowledgePackEntity?,
        fewShots: List<FewShotExample>,
        retrievedSources: List<RetrievedSource>,
        agentModeEnabled: Boolean
    ): String {
        val sb = StringBuilder(baseInstruction.trim())

        if (pack != null) {
            sb.append("\n\n[Custom Trained Knowledge Profile: ${pack.name}]")
            if (pack.systemInstruction.isNotBlank()) {
                sb.append("\nDomain Guidance: ${pack.systemInstruction.trim()}")
            }
            if (pack.topKeywordsSummary.isNotBlank()) {
                sb.append("\nIndexed Domain Concepts: ${pack.topKeywordsSummary}")
            }
            if (fewShots.isNotEmpty()) {
                sb.append("\n\n[Style & Domain Calibration Examples]")
                fewShots.take(3).forEachIndexed { idx, ex ->
                    sb.append("\nExample ${idx + 1} User: ${ex.userPrompt}")
                    sb.append("\nExample ${idx + 1} Ideal Assistant: ${ex.idealResponse}")
                }
            }
        }

        if (retrievedSources.isNotEmpty()) {
            sb.append("\n\n[Retrieved Local Knowledge Context — Ground your answer in these excerpts and cite filenames when relevant:]")
            retrievedSources.forEach { src ->
                sb.append("\n--- Source: ${src.docName} (Chunk #${src.chunkIndex + 1}) ---\n")
                sb.append(src.snippet)
            }
        }

        if (agentModeEnabled) {
            sb.append(
                "\n\n[Local Agent Mode Active] You have access to local on-device tools " +
                    "(knowledge vault search, local tasks, local notes, math evaluator, device telemetry, current clock). " +
                    "Use tools autonomously whenever the user asks to organize tasks, save notes, calculate, inspect device state, or look up trained files."
            )
        }

        return sb.toString()
    }

    private fun chunkText(raw: String, maxChars: Int = 450, overlap: Int = 60): List<String> {
        val cleaned = raw.replace("\r\n", "\n").replace(Regex("\\n{3,}"), "\n\n").trim()
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.length <= maxChars) return listOf(cleaned)

        val chunks = mutableListOf<String>()
        var start = 0
        while (start < cleaned.length) {
            val roughEnd = (start + maxChars).coerceAtMost(cleaned.length)
            val end = if (roughEnd < cleaned.length) {
                val breakIdx = cleaned.lastIndexOfAny(charArrayOf('.', '\n', ' '), roughEnd)
                if (breakIdx > start + maxChars / 2) breakIdx + 1 else roughEnd
            } else {
                roughEnd
            }
            val slice = cleaned.substring(start, end).trim()
            if (slice.isNotEmpty()) chunks.add(slice)
            if (end >= cleaned.length) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return chunks
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase()
            .split(Regex("[^a-z0-9_]+"))
            .filter { it.length >= 2 && it !in stopWords }
    }

    private fun computeTermFreq(text: String): Map<String, Int> {
        val map = mutableMapOf<String, Int>()
        for (token in tokenize(text)) {
            map[token] = (map[token] ?: 0) + 1
        }
        return map
    }
}
