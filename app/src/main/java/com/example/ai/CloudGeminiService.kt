package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.data.local.MessageEntity
import com.example.data.model.MessageRole
import com.example.data.model.WebGroundingSource
import com.google.firebase.Firebase
import com.google.firebase.ai.FirebaseAI
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class GroundedChatResult(
    val webSources: List<WebGroundingSource>,
    val searchQueries: List<String>,
    val searchEntryPointHtml: String?,
    val latencyMs: Long
)

class CloudGeminiService {

    companion object {
        private const val TAG = "CloudGeminiService"
        const val SEARCH_MODEL_ID = "gemini-3.8-flash"
        const val TRANSCRIBE_MODEL_ID = "gemini-3.8-flash"
        const val LIVE_MODEL_ID = "gemini-3.1-flash-live-preview"
        private const val REQUEST_TIMEOUT_MS = 60_000L
    }

    // Lazy initialization ensures Firebase.ai is only accessed after App Check is configured
    // and only when cloud features are invoked.
    private val firebaseAi: FirebaseAI by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }

    private val transcriptionModel by lazy {
        firebaseAi.generativeModel(modelName = TRANSCRIBE_MODEL_ID)
    }

    suspend fun streamSearchGroundedChat(
        systemInstruction: String,
        history: List<MessageEntity>,
        userPrompt: String,
        imagePaths: List<String>,
        temperature: Double,
        topP: Double,
        topK: Int,
        onTextDelta: (String) -> Unit,
        onGroundingUpdate: (List<WebGroundingSource>, List<String>, String?) -> Unit
    ): Result<GroundedChatResult> {
        val startedAt = System.currentTimeMillis()
        return try {
            val model = firebaseAi.generativeModel(
                modelName = SEARCH_MODEL_ID,
                generationConfig = generationConfig {
                    this.temperature = temperature.toFloat().coerceIn(0f, 2f)
                    this.topP = topP.toFloat().coerceIn(0.05f, 1f)
                    this.topK = topK.coerceAtLeast(1)
                },
                tools = listOf(Tool.googleSearch()),
                systemInstruction = content { text(systemInstruction) }
            )

            val chatHistory: List<Content> = history
                .filter {
                    it.role == MessageRole.USER.value || it.role == MessageRole.ASSISTANT.value
                }
                .takeLast(12)
                .map { msg ->
                    val role = if (msg.role == MessageRole.USER.value) "user" else "model"
                    content(role = role) { text(msg.content) }
                }

            val bitmaps = withContext(Dispatchers.IO) {
                imagePaths.take(4).mapNotNull { loadScaledBitmap(it, 1024) }
            }

            val userContent = content(role = "user") {
                for (bmp in bitmaps) {
                    image(bmp)
                }
                text(userPrompt)
            }

            val sourcesByUri = LinkedHashMap<String, WebGroundingSource>()
            val querySet = LinkedHashSet<String>()
            var entryPointHtml: String? = null

            withTimeout(REQUEST_TIMEOUT_MS) {
                val chat = model.startChat(history = chatHistory)
                chat.sendMessageStream(userContent).collect { response ->
                    val delta = response.text
                    if (!delta.isNullOrEmpty()) {
                        onTextDelta(delta)
                    }

                    val grounding = response.candidates.firstOrNull()?.groundingMetadata
                    if (grounding != null) {
                        grounding.webSearchQueries.forEach { q ->
                            if (q.isNotBlank()) querySet.add(q.trim())
                        }
                        grounding.groundingChunks.forEach { chunk ->
                            val web = chunk.web
                            val uri = web?.uri
                            if (!uri.isNullOrBlank()) {
                                val title = web.title?.takeIf { it.isNotBlank() }
                                    ?: web.domain?.takeIf { it.isNotBlank() }
                                    ?: uri
                                sourcesByUri[uri] = WebGroundingSource(
                                    title = title,
                                    uri = uri,
                                    domain = web.domain
                                )
                            }
                        }
                        val rendered = grounding.searchEntryPoint?.renderedContent
                        if (!rendered.isNullOrBlank()) {
                            entryPointHtml = rendered
                        }
                        onGroundingUpdate(
                            sourcesByUri.values.toList(),
                            querySet.toList(),
                            entryPointHtml
                        )
                    }
                }
            }

            Result.success(
                GroundedChatResult(
                    webSources = sourcesByUri.values.toList(),
                    searchQueries = querySet.toList(),
                    searchEntryPointHtml = entryPointHtml,
                    latencyMs = System.currentTimeMillis() - startedAt
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Search-grounded chat timed out after ${REQUEST_TIMEOUT_MS}ms", e)
            Result.failure(IllegalStateException("Google Search response timed out. Please try again."))
        } catch (e: Exception) {
            Log.e(TAG, "Search-grounded chat failed", e)
            Result.failure(e)
        }
    }

    suspend fun transcribeAudio(wavBytes: ByteArray): Result<String> {
        if (wavBytes.size <= 44) {
            return Result.failure(IllegalArgumentException("Recorded audio is empty."))
        }
        return try {
            val transcript = withTimeout(REQUEST_TIMEOUT_MS) {
                val promptContent = content(role = "user") {
                    inlineData(wavBytes, "audio/wav")
                    text(
                        "Transcribe the spoken audio accurately into clean text. " +
                            "Preserve punctuation and capitalization, and output only the transcript."
                    )
                }
                val response = transcriptionModel.generateContent(promptContent)
                response.text?.trim().orEmpty()
            }
            if (transcript.isBlank()) {
                Result.failure(IllegalStateException("No speech could be transcribed from the recording."))
            } else {
                Result.success(transcript)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Audio transcription timed out", e)
            Result.failure(IllegalStateException("Audio transcription timed out. Please try a shorter recording."))
        } catch (e: Exception) {
            Log.e(TAG, "Audio transcription failed", e)
            Result.failure(e)
        }
    }

    @OptIn(PublicPreviewAPI::class)
    fun createLiveModel(
        voiceName: String = "Aoede",
        systemInstruction: String = DEFAULT_LIVE_SYSTEM_PROMPT
    ): LiveGenerativeModel {
        return firebaseAi.liveModel(
            modelName = LIVE_MODEL_ID,
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
                speechConfig = SpeechConfig(voice = Voice(voiceName))
            },
            systemInstruction = content { text(systemInstruction) }
        )
    }

    private fun loadScaledBitmap(path: String, maxDim: Int): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            val largest = max(opts.outWidth, opts.outHeight)
            val sample = if (largest > maxDim) {
                Integer.highestOneBit(largest / maxDim).coerceAtLeast(1)
            } else {
                1
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(path, decodeOpts)
        }.getOrNull()
    }
}

private const val DEFAULT_LIVE_SYSTEM_PROMPT =
    "You are LocalMind Live, a helpful, concise, natural-sounding voice assistant. " +
        "Keep spoken responses clear, conversational, and well-paced for audio listening."
