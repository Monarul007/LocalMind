package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AudioRecordingState(
    val isRecording: Boolean = false,
    val isTranscribing: Boolean = false,
    val elapsedSeconds: Int = 0,
    val amplitude: Float = 0f,
    val error: String? = null
)

class AudioRecorderHelper {

    companion object {
        private const val TAG = "AudioRecorderHelper"
        private const val SAMPLE_RATE = 16_000
        private const val CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
        // Keep well below the 20MB inline audio payload limit
        private const val MAX_PCM_BYTES = 16 * 1024 * 1024
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(AudioRecordingState())
    val state: StateFlow<AudioRecordingState> = _state.asStateFlow()

    private var audioRecord: AudioRecord? = null
    private var recordingJob: Job? = null
    private var pcmBuffer = ByteArrayOutputStream()

    @SuppressLint("MissingPermission")
    fun startRecording(): Boolean {
        if (_state.value.isRecording) return true

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unable to initialize AudioRecord", e)
            _state.update { it.copy(error = e.message ?: "Unable to access microphone") }
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            _state.update { it.copy(error = "Microphone hardware initialization failed.") }
            return false
        }

        pcmBuffer = ByteArrayOutputStream()
        audioRecord = recorder
        val startMs = System.currentTimeMillis()

        return try {
            recorder.startRecording()
            _state.value = AudioRecordingState(
                isRecording = true,
                isTranscribing = false,
                elapsedSeconds = 0,
                amplitude = 0f,
                error = null
            )

            recordingJob = scope.launch {
                val readBuffer = ByteArray(minBuf)
                while (isActive && _state.value.isRecording) {
                    val read = recorder.read(readBuffer, 0, readBuffer.size)
                    if (read > 0) {
                        synchronized(pcmBuffer) {
                            if (pcmBuffer.size() + read <= MAX_PCM_BYTES) {
                                pcmBuffer.write(readBuffer, 0, read)
                            }
                        }
                        val rms = computeNormalizedRms(readBuffer, read)
                        val elapsed = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                        _state.update {
                            it.copy(amplitude = rms, elapsedSeconds = elapsed)
                        }
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recording", e)
            runCatching { recorder.release() }
            audioRecord = null
            _state.update { it.copy(isRecording = false, error = e.message ?: "Recording failed") }
            false
        }
    }

    suspend fun stopAndBuildWav(): ByteArray = withContext(Dispatchers.IO) {
        _state.update { it.copy(isRecording = false, amplitude = 0f) }
        recordingJob?.cancel()
        recordingJob = null

        val recorder = audioRecord
        audioRecord = null
        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }

        val pcmBytes = synchronized(pcmBuffer) {
            pcmBuffer.toByteArray()
        }
        buildWavBytes(pcmBytes)
    }

    fun cancelRecording() {
        _state.value = AudioRecordingState()
        recordingJob?.cancel()
        recordingJob = null
        val recorder = audioRecord
        audioRecord = null
        if (recorder != null) {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
        }
        synchronized(pcmBuffer) {
            pcmBuffer.reset()
        }
    }

    fun setTranscribing(transcribing: Boolean) {
        _state.update { it.copy(isTranscribing = transcribing, error = null) }
    }

    fun setError(message: String?) {
        _state.update { it.copy(isRecording = false, isTranscribing = false, error = message) }
    }

    fun release() {
        cancelRecording()
        scope.cancel()
    }

    private fun computeNormalizedRms(bytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort()
            sumSq += sample * sample.toDouble()
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sumSq / samples)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }

    internal fun buildWavBytes(pcmData: ByteArray): ByteArray {
        val totalDataLen = pcmData.size + 36
        val byteRate = SAMPLE_RATE * CHANNELS * BITS_PER_SAMPLE / 8
        val blockAlign = (CHANNELS * BITS_PER_SAMPLE / 8).toShort()

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // AudioFormat = 1 (PCM)
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmData.size)
        }.array()

        return header + pcmData
    }
}
