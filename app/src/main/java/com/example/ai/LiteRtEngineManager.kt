package com.example.ai

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.agent.LocalAgentTools
import com.example.data.local.MessageEntity
import com.example.data.model.InferenceBackend
import com.example.data.model.MessageRole
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.tool
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class EngineRuntimeState(
    val isInitialized: Boolean = false,
    val isLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val loadedModelPath: String? = null,
    val activeBackend: InferenceBackend = InferenceBackend.GPU,
    val error: String? = null
)

class LiteRtEngineManager(private val context: Context) {

    companion object {
        private const val TAG = "LiteRtEngineManager"

        @Volatile
        private var nativeLibPreloaded = false

        private fun ensureNativeLoaded() {
            if (nativeLibPreloaded) return
            synchronized(this) {
                if (!nativeLibPreloaded) {
                    try {
                        System.loadLibrary("litertlm_jni")
                        nativeLibPreloaded = true
                    } catch (e: UnsatisfiedLinkError) {
                        Log.w(TAG, "System.loadLibrary(litertlm_jni) deferred to AAR loader", e)
                    }
                }
            }
        }

        private fun isEmulator(): Boolean {
            return Build.FINGERPRINT.startsWith("generic") ||
                Build.FINGERPRINT.startsWith("unknown") ||
                Build.MODEL.contains("google_sdk") ||
                Build.MODEL.contains("Emulator") ||
                Build.MODEL.contains("Android SDK built for") ||
                Build.MANUFACTURER.contains("Genymotion") ||
                (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic")) ||
                Build.HARDWARE.contains("goldfish") ||
                Build.HARDWARE.contains("ranchu") ||
                Build.PRODUCT.contains("sdk") ||
                Build.PRODUCT.contains("vbox86p") ||
                Build.PRODUCT.contains("emulator") ||
                Build.PRODUCT.contains("simulator")
        }
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    private var lastConversationKey: String? = null
    private var lastRequestedBackend: InferenceBackend? = null

    private val _state = MutableStateFlow(EngineRuntimeState())
    val state: StateFlow<EngineRuntimeState> = _state.asStateFlow()

    fun ensureLoaded(
        modelPath: String,
        requestedBackend: InferenceBackend,
        supportsVision: Boolean,
        maxTokens: Int
    ) {
        scope.launch {
            mutex.withLock {
                if (engine != null &&
                    engine?.engineConfig?.modelPath == modelPath &&
                    lastRequestedBackend == requestedBackend
                ) {
                    return@launch
                }
                releaseInternal()
                _state.update { it.copy(isLoading = true, error = null) }

                ensureNativeLoaded()

                val emulator = isEmulator()
                val tryOrder = if (requestedBackend == InferenceBackend.GPU && !emulator) {
                    listOf(InferenceBackend.GPU, InferenceBackend.CPU)
                } else {
                    listOf(InferenceBackend.CPU)
                }

                var loadedBackend: InferenceBackend? = null
                var lastError: Throwable? = null

                for (candidateBackend in tryOrder) {
                    val litertBackend = if (candidateBackend == InferenceBackend.GPU) {
                        Backend.GPU()
                    } else {
                        Backend.CPU()
                    }
                    // Attempt with vision backend first if model supports vision, then text-only fallback
                    val attemptConfigs = if (supportsVision) {
                        listOf(
                            EngineConfig(
                                modelPath = modelPath,
                                backend = litertBackend,
                                visionBackend = litertBackend,
                                maxNumTokens = maxTokens,
                                maxNumImages = 4,
                                cacheDir = context.cacheDir.path
                            ),
                            EngineConfig(
                                modelPath = modelPath,
                                backend = litertBackend,
                                maxNumTokens = maxTokens,
                                cacheDir = context.cacheDir.path
                            )
                        )
                    } else {
                        listOf(
                            EngineConfig(
                                modelPath = modelPath,
                                backend = litertBackend,
                                maxNumTokens = maxTokens,
                                cacheDir = context.cacheDir.path
                            )
                        )
                    }

                    for (config in attemptConfigs) {
                        try {
                            val candidate = Engine(config)
                            candidate.initialize()
                            engine = candidate
                            loadedBackend = candidateBackend
                            break
                        } catch (t: Throwable) {
                            lastError = t
                        }
                    }
                    if (engine != null) break
                }

                if (engine != null && loadedBackend != null) {
                    lastRequestedBackend = requestedBackend
                    _state.value = EngineRuntimeState(
                        isInitialized = true,
                        isLoading = false,
                        isGenerating = false,
                        loadedModelPath = modelPath,
                        activeBackend = loadedBackend,
                        error = null
                    )
                } else {
                    lastRequestedBackend = null
                    _state.value = EngineRuntimeState(
                        isInitialized = false,
                        isLoading = false,
                        error = lastError?.message ?: "Failed to initialize LiteRT-LM engine"
                    )
                }
            }
        }
    }

    fun streamPrompt(
        conversationKey: String,
        systemInstruction: String,
        history: List<MessageEntity>,
        userPrompt: String,
        imageBytesList: List<ByteArray>,
        enableTools: Boolean,
        agentTools: LocalAgentTools,
        topK: Int,
        topP: Double,
        temperature: Double,
        onChunk: (textDelta: String, thoughtDelta: String) -> Unit,
        onComplete: (latencyMs: Long) -> Unit,
        onError: (String) -> Unit
    ) {
        scope.launch {
            mutex.withLock {
                val activeEngine = engine
                if (activeEngine == null || !_state.value.isInitialized) {
                    onError("No LiteRT-LM model is loaded. Open Model Hub to load Gemma 4 E2B.")
                    return@launch
                }
                if (_state.value.isGenerating) {
                    return@launch
                }

                _state.update { it.copy(isGenerating = true, error = null) }
                val startedAt = System.currentTimeMillis()

                try {
                    // Always recreate conversation cleanly when system prompt, tools, or chat changes
                    val configHash = "$conversationKey|${systemInstruction.hashCode()}|$enableTools|$topK|$topP|$temperature"
                    if (conversation == null || lastConversationKey != configHash) {
                        conversation?.close()
                        conversation = null

                        val initialMessages = history.takeLast(12).mapNotNull { msg ->
                            if (msg.content.isBlank()) return@mapNotNull null
                            when (MessageRole.fromValue(msg.role)) {
                                MessageRole.USER -> Message.user(msg.content)
                                MessageRole.ASSISTANT -> Message.model(msg.content)
                                MessageRole.SYSTEM -> null
                            }
                        }

                        val convConfig = ConversationConfig(
                            systemInstruction = Contents.of(systemInstruction),
                            initialMessages = initialMessages,
                            tools = if (enableTools) listOf(tool(agentTools)) else emptyList(),
                            samplerConfig = SamplerConfig(
                                topK = topK,
                                topP = topP,
                                temperature = temperature
                            )
                        )
                        conversation = activeEngine.createConversation(convConfig)
                        lastConversationKey = configHash
                    }

                    val contentParts = mutableListOf<Content>()
                    for (bytes in imageBytesList.take(4)) {
                        contentParts.add(Content.ImageBytes(bytes))
                    }
                    contentParts.add(Content.Text(userPrompt))
                    val contents = Contents.of(contentParts)

                    val activeConv = checkNotNull(conversation)
                    activeConv.sendMessageAsync(contents).collect { chunk ->
                        val textPiece = chunk.toString()
                        val thoughtPiece = chunk.channels["thought"].orEmpty()
                        onChunk(textPiece, thoughtPiece)
                    }

                    val elapsed = System.currentTimeMillis() - startedAt
                    onComplete(elapsed)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = e.message ?: "Inference error"
                    _state.update { it.copy(error = msg) }
                    onError(msg)
                } finally {
                    _state.update { it.copy(isGenerating = false) }
                }
            }
        }
    }

    fun cancelGeneration() {
        conversation?.cancelProcess()
    }

    fun resetConversation() {
        scope.launch {
            mutex.withLock {
                while (_state.value.isGenerating) {
                    conversation?.cancelProcess()
                    delay(100)
                }
                conversation?.close()
                conversation = null
                lastConversationKey = null
            }
        }
    }

    fun unload() {
        scope.launch {
            mutex.withLock {
                releaseInternal()
            }
        }
    }

    private suspend fun releaseInternal() {
        _state.update { it.copy(isInitialized = false) }
        while (_state.value.isGenerating) {
            conversation?.cancelProcess()
            delay(100)
        }
        conversation?.close()
        conversation = null
        lastConversationKey = null
        lastRequestedBackend = null
        engine?.close()
        engine = null
        _state.value = EngineRuntimeState()
    }

    fun shutdown() {
        scope.launch {
            mutex.withLock {
                releaseInternal()
            }
            executor.shutdown()
        }.invokeOnCompletion {
            scope.cancel()
        }
    }
}
