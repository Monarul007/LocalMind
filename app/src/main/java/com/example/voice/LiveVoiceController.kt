package com.example.voice

import android.annotation.SuppressLint
import android.util.Log
import com.example.ai.CloudGeminiService
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.liveAudioConversationConfig
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class LiveVoiceStatus {
    IDLE,
    CONNECTING,
    ACTIVE,
    ERROR
}

data class LiveTranscriptTurn(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class LiveVoiceUiState(
    val status: LiveVoiceStatus = LiveVoiceStatus.IDLE,
    val voiceName: String = "Aoede",
    val elapsedSeconds: Int = 0,
    val turns: List<LiveTranscriptTurn> = emptyList(),
    val errorMessage: String? = null
)

@OptIn(PublicPreviewAPI::class)
class LiveVoiceController(
    private val cloudGeminiService: CloudGeminiService
) {
    companion object {
        private const val TAG = "LiveVoiceController"
        val AVAILABLE_VOICES = listOf("Aoede", "Puck", "Charon", "Kore", "Fenrir", "Zephyr")
        private const val CONNECT_TIMEOUT_MS = 30_000L

        internal fun mergeTranscriptText(existing: String, incoming: String): String {
            if (existing.isBlank()) return incoming
            if (incoming.startsWith(existing)) return incoming
            val needsSpace = !existing.endsWith(" ") &&
                !incoming.startsWith(" ") &&
                incoming.firstOrNull()?.let { it !in listOf('.', ',', '!', '?', ';', ':', '\'') } == true
            return if (needsSpace) "$existing $incoming" else "$existing$incoming"
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(LiveVoiceUiState())
    val state: StateFlow<LiveVoiceUiState> = _state.asStateFlow()

    private var activeSession: LiveSession? = null
    private var sessionJob: Job? = null
    private var timerJob: Job? = null

    fun selectVoice(voiceName: String) {
        if (_state.value.status == LiveVoiceStatus.ACTIVE ||
            _state.value.status == LiveVoiceStatus.CONNECTING
        ) {
            return
        }
        _state.update { it.copy(voiceName = voiceName) }
    }

    fun clearTranscript() {
        if (_state.value.status == LiveVoiceStatus.ACTIVE) return
        _state.update { it.copy(turns = emptyList(), errorMessage = null) }
    }

    @SuppressLint("MissingPermission")
    fun startConversation(systemContext: String? = null) {
        if (_state.value.status == LiveVoiceStatus.CONNECTING ||
            _state.value.status == LiveVoiceStatus.ACTIVE
        ) {
            return
        }

        val voice = _state.value.voiceName
        _state.update {
            it.copy(
                status = LiveVoiceStatus.CONNECTING,
                elapsedSeconds = 0,
                errorMessage = null
            )
        }

        sessionJob?.cancel()
        sessionJob = scope.launch {
            try {
                val systemPrompt = buildString {
                    append(
                        "You are LocalMind Live, a helpful, concise real-time voice assistant. " +
                            "Keep spoken answers clear, friendly, and natural."
                    )
                    if (!systemContext.isNullOrBlank()) {
                        append("\n\nAdditional user context:\n")
                        append(systemContext.take(1500))
                    }
                }

                val liveModel = cloudGeminiService.createLiveModel(
                    voiceName = voice,
                    systemInstruction = systemPrompt
                )
                val session = withTimeout(CONNECT_TIMEOUT_MS) {
                    liveModel.connect()
                }
                activeSession = session

                _state.update {
                    it.copy(status = LiveVoiceStatus.ACTIVE, errorMessage = null)
                }
                startTimer()

                val config = liveAudioConversationConfig {
                    enableInterruptions = true
                    transcriptHandler = { inputTx, outputTx ->
                        val userText = inputTx?.text?.trim().orEmpty()
                        val modelText = outputTx?.text?.trim().orEmpty()
                        if (userText.isNotEmpty()) {
                            appendTurnChunk(isUser = true, chunk = userText)
                        }
                        if (modelText.isNotEmpty()) {
                            appendTurnChunk(isUser = false, chunk = modelText)
                        }
                    }
                    goAwayHandler = { goAway ->
                        Log.w(TAG, "Gemini Live GoAway received: ${goAway.timeLeft}")
                        scope.launch {
                            stopConversation(
                                notice = "Live session ended per server limit. Tap Start to reconnect."
                            )
                        }
                    }
                }

                session.startAudioConversation(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini Live conversation failed", e)
                cleanupSession(cancelSessionJob = false)
                _state.update {
                    it.copy(
                        status = LiveVoiceStatus.ERROR,
                        errorMessage = e.message ?: "Unable to connect to Gemini Live."
                    )
                }
            }
        }
    }

    fun sendTextContext(prompt: String) {
        val clean = prompt.trim()
        val session = activeSession ?: return
        if (clean.isEmpty() || _state.value.status != LiveVoiceStatus.ACTIVE) return

        appendTurnChunk(isUser = true, chunk = clean)
        scope.launch {
            try {
                session.sendTextRealtime(clean)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send realtime text to LiveSession", e)
            }
        }
    }

    fun stopConversation(notice: String? = null) {
        scope.launch {
            cleanupSession(cancelSessionJob = true)
            _state.update {
                it.copy(
                    status = if (notice != null) LiveVoiceStatus.ERROR else LiveVoiceStatus.IDLE,
                    errorMessage = notice
                )
            }
        }
    }

    private suspend fun cleanupSession(cancelSessionJob: Boolean) {
        timerJob?.cancel()
        timerJob = null
        val session = activeSession
        activeSession = null
        if (cancelSessionJob) {
            sessionJob?.cancel()
        }
        sessionJob = null
        if (session != null) {
            runCatching { session.stopAudioConversation() }
            withContext(NonCancellable) {
                runCatching { session.close() }
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive && _state.value.status == LiveVoiceStatus.ACTIVE) {
                delay(1_000L)
                val session = activeSession
                if (session != null && session.isClosed()) {
                    stopConversation()
                    break
                }
                _state.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
            }
        }
    }

    internal fun appendTurnChunk(isUser: Boolean, chunk: String) {
        _state.update { current ->
            val updated = current.turns.toMutableList()
            val last = updated.lastOrNull()
            if (last != null && last.isUser == isUser) {
                val merged = mergeTranscriptText(last.text, chunk)
                updated[updated.lastIndex] = last.copy(text = merged)
            } else {
                updated.add(LiveTranscriptTurn(isUser = isUser, text = chunk))
            }
            current.copy(turns = updated)
        }
    }

    fun release() {
        timerJob?.cancel()
        sessionJob?.cancel()
        val session = activeSession
        activeSession = null
        if (session != null) {
            runCatching { session.stopAudioConversation() }
        }
        scope.cancel()
    }
}
