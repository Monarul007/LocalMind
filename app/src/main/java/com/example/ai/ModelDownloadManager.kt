package com.example.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.LocalModelStatus
import com.example.data.model.ModelSpec
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class DownloadProgressState(
    val activeModelId: String? = null,
    val fileName: String = "",
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val progress: Float = 0f,
    val isImporting: Boolean = false,
    val error: String? = null
)

class ModelDownloadManager(private val context: Context) {

    val modelsDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _downloadState = MutableStateFlow(DownloadProgressState())
    val downloadState: StateFlow<DownloadProgressState> = _downloadState.asStateFlow()

    private val _localModels = MutableStateFlow<List<LocalModelStatus>>(emptyList())
    val localModels: StateFlow<List<LocalModelStatus>> = _localModels.asStateFlow()

    private val _importedFiles = MutableStateFlow<List<File>>(emptyList())
    val importedFiles: StateFlow<List<File>> = _importedFiles.asStateFlow()

    private var activeJob: Job? = null

    init {
        refreshLocalModels()
    }

    fun refreshLocalModels() {
        val dir = modelsDir
        // Also check root filesDir for adb-pushed model.litertlm
        val rootFiles = context.filesDir.listFiles()?.filter {
            it.isFile && it.extension.equals("litertlm", ignoreCase = true)
        }.orEmpty()
        val dirFiles = dir.listFiles()?.filter {
            it.isFile && it.extension.equals("litertlm", ignoreCase = true)
        }.orEmpty()

        val allModelFiles = (dirFiles + rootFiles).distinctBy { it.name }

        val statuses = ModelCatalog.builtInModels.map { spec ->
            val match = allModelFiles.firstOrNull {
                it.name.equals(spec.fileName, ignoreCase = true)
            }
            val valid = match != null && match.length() > 10_000_000L
            LocalModelStatus(
                spec = spec,
                isDownloaded = valid,
                localPath = if (valid) match?.absolutePath else null,
                actualSizeBytes = match?.length() ?: 0L
            )
        }
        _localModels.value = statuses

        val builtInNames = ModelCatalog.builtInModels.map { it.fileName.lowercase() }.toSet()
        _importedFiles.value = allModelFiles.filter {
            it.name.lowercase() !in builtInNames && it.length() > 1_000_000L
        }
    }

    fun resolveModelPath(selectedModelId: String, customModelPath: String?): String? {
        refreshLocalModels()
        if (selectedModelId == "custom" && !customModelPath.isNullOrBlank()) {
            val f = File(customModelPath)
            if (f.exists() && f.length() > 1_000_000L) return f.absolutePath
        }
        val status = _localModels.value.firstOrNull { it.spec.id == selectedModelId && it.isDownloaded }
        if (status?.localPath != null) return status.localPath

        // Fallback to any downloaded built-in or imported model
        return _localModels.value.firstOrNull { it.isDownloaded }?.localPath
            ?: _importedFiles.value.firstOrNull()?.absolutePath
    }

    suspend fun downloadModel(spec: ModelSpec): Result<String> = withContext(Dispatchers.IO) {
        val url = spec.downloadUrl ?: return@withContext Result.failure(
            IllegalArgumentException("No download URL for ${spec.displayName}")
        )
        val targetFile = File(modelsDir, spec.fileName)
        val tempFile = File(modelsDir, "${spec.fileName}.part")

        _downloadState.value = DownloadProgressState(
            activeModelId = spec.id,
            fileName = spec.fileName,
            totalBytes = spec.approximateSizeBytes,
            progress = 0f
        )

        try {
            val request = Request.Builder().url(url).build()
            okHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Download failed with HTTP ${response.code}")
                }
                val body = response.body ?: error("Empty response body")
                val contentLength = body.contentLength().takeIf { it > 0 } ?: spec.approximateSizeBytes

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var totalRead = 0L
                        var lastUiUpdate = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            totalRead += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate > 200L) {
                                lastUiUpdate = now
                                _downloadState.update {
                                    it.copy(
                                        bytesDownloaded = totalRead,
                                        totalBytes = contentLength,
                                        progress = (totalRead.toFloat() / contentLength.coerceAtLeast(1L))
                                            .coerceIn(0f, 1f)
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (tempFile.length() < 10_000_000L) {
                tempFile.delete()
                error("Downloaded file is unexpectedly small; verify network or storage space.")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            refreshLocalModels()
            _downloadState.value = DownloadProgressState()
            Result.success(targetFile.absolutePath)
        } catch (e: CancellationException) {
            tempFile.delete()
            _downloadState.value = DownloadProgressState()
            throw e
        } catch (e: Exception) {
            tempFile.delete()
            _downloadState.value = DownloadProgressState(error = e.message ?: "Download failed")
            Result.failure(e)
        }
    }

    suspend fun importLocalModelUri(uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = queryName(uri) ?: "custom_model_${System.currentTimeMillis()}.litertlm"
            val sanitizedName = if (fileName.endsWith(".litertlm", ignoreCase = true)) {
                fileName
            } else {
                "$fileName.litertlm"
            }
            val dest = File(modelsDir, sanitizedName)
            val temp = File(modelsDir, "$sanitizedName.part")

            _downloadState.value = DownloadProgressState(
                activeModelId = "custom",
                fileName = sanitizedName,
                isImporting = true
            )

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read
                        _downloadState.update { it.copy(bytesDownloaded = copied) }
                    }
                    output.flush()
                }
            } ?: error("Cannot open selected model file")

            if (dest.exists()) dest.delete()
            if (!temp.renameTo(dest)) {
                temp.copyTo(dest, overwrite = true)
                temp.delete()
            }
            refreshLocalModels()
            _downloadState.value = DownloadProgressState()
            dest
        }.onFailure { err ->
            _downloadState.value = DownloadProgressState(error = err.message ?: "Import failed")
        }
    }

    fun deleteModelFile(path: String) {
        val file = File(path)
        if (file.exists()) {
            file.delete()
        }
        refreshLocalModels()
    }

    fun cancelActiveTransfer() {
        activeJob?.cancel()
        _downloadState.value = DownloadProgressState()
    }

    fun clearError() {
        _downloadState.update { it.copy(error = null) }
    }

    private fun queryName(uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }
}
