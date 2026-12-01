package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.data.model.AttachmentType
import com.example.data.model.ChatAttachment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.Inflater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DocumentProcessor(private val context: Context) {

    private val attachmentsDir: File
        get() = File(context.filesDir, "attachments").apply { mkdirs() }

    suspend fun processImageUri(uri: Uri): Result<ChatAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = queryDisplayName(uri) ?: "image_${System.currentTimeMillis()}.jpg"
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected image")

            val resizedBytes = resizeBitmapToJpeg(rawBytes, maxEdge = 1024, quality = 88)
            val id = UUID.randomUUID().toString()
            val outFile = File(attachmentsDir, "img_$id.jpg")
            outFile.writeBytes(resizedBytes)

            ChatAttachment(
                id = id,
                type = AttachmentType.IMAGE,
                displayName = fileName,
                mimeType = "image/jpeg",
                localImagePath = outFile.absolutePath,
                sizeBytes = outFile.length()
            )
        }
    }

    suspend fun processDocumentUri(uri: Uri): Result<ChatAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = queryDisplayName(uri) ?: "document_${System.currentTimeMillis()}"
            val mimeType = context.contentResolver.getType(uri) ?: guessMimeType(fileName)
            val id = UUID.randomUUID().toString()

            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected document")

            if (mimeType.contains("pdf", ignoreCase = true) ||
                fileName.endsWith(".pdf", ignoreCase = true)
            ) {
                val tempPdf = File(context.cacheDir, "doc_$id.pdf")
                tempPdf.writeBytes(rawBytes)
                val pageImages = mutableListOf<String>()
                var extractedText = ""
                try {
                    extractedText = extractPdfTextOffline(tempPdf, rawBytes)
                    pageImages.addAll(renderPdfPagesAsImages(tempPdf, id, maxPages = 3))
                } finally {
                    tempPdf.delete()
                }
                val finalText = extractedText.ifBlank {
                    "[PDF document '$fileName' (${rawBytes.size / 1024} KB). Rendered ${pageImages.size} page(s) as images for visual inspection.]"
                }
                ChatAttachment(
                    id = id,
                    type = AttachmentType.DOCUMENT,
                    displayName = fileName,
                    mimeType = "application/pdf",
                    extractedText = finalText.take(24_000),
                    pageImagePaths = pageImages,
                    sizeBytes = rawBytes.size.toLong()
                )
            } else {
                val text = rawBytes.toString(Charsets.UTF_8)
                    .replace("\u0000", "")
                    .trim()
                    .ifBlank { "[Empty text document]" }
                ChatAttachment(
                    id = id,
                    type = AttachmentType.DOCUMENT,
                    displayName = fileName,
                    mimeType = mimeType,
                    extractedText = text.take(30_000),
                    sizeBytes = rawBytes.size.toLong()
                )
            }
        }
    }

    fun loadImageBytes(path: String): ByteArray? {
        val file = File(path)
        return if (file.exists()) file.readBytes() else null
    }

    private fun resizeBitmapToJpeg(rawBytes: ByteArray, maxEdge: Int, quality: Int): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxEdge * 2 ||
            bounds.outHeight / sampleSize > maxEdge * 2
        ) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            ?: error("Unsupported image format")

        val scale = minOf(
            maxEdge.toFloat() / decoded.width.coerceAtLeast(1),
            maxEdge.toFloat() / decoded.height.coerceAtLeast(1),
            1f
        )
        val target = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }

        val out = ByteArrayOutputStream()
        target.compress(Bitmap.CompressFormat.JPEG, quality, out)
        target.recycle()
        return out.toByteArray()
    }

    private fun renderPdfPagesAsImages(pdfFile: File, docId: String, maxPages: Int): List<String> {
        val paths = mutableListOf<String>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(maxPages)
                for (i in 0 until count) {
                    renderer.openPage(i).use { page ->
                        val targetWidth = 1024
                        val targetHeight = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * targetWidth)
                            .toInt().coerceIn(256, 1440)
                        val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val outFile = File(attachmentsDir, "pdf_${docId}_p${i + 1}.jpg")
                        FileOutputStream(outFile).use { fos ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                        }
                        bitmap.recycle()
                        paths.add(outFile.absolutePath)
                    }
                }
            }
        }
        return paths
    }

    private fun extractPdfTextOffline(pdfFile: File, rawBytes: ByteArray): String {
        // Android 15+ (API 35) native PdfRenderer text extraction via reflection
        if (Build.VERSION.SDK_INT >= 35) {
            runCatching {
                val sb = StringBuilder()
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val maxPages = renderer.pageCount.coerceAtMost(15)
                        for (i in 0 until maxPages) {
                            renderer.openPage(i).use { page ->
                                val method = page.javaClass.getMethod("getTextContents")
                                val contents = method.invoke(page) as? List<*>
                                if (!contents.isNullOrEmpty()) {
                                    sb.append("--- Page ${i + 1} ---\n")
                                    contents.forEach { item ->
                                        val getText = item?.javaClass?.getMethod("getText")
                                        val text = getText?.invoke(item) as? String
                                        if (!text.isNullOrBlank()) {
                                            sb.append(text).append('\n')
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                val result = sb.toString().trim()
                if (result.isNotBlank()) return result
            }
        }

        // Pure-Kotlin FlateDecode + PDF text operator fallback for API 24-34
        return extractPdfTextFallback(rawBytes)
    }

    private fun extractPdfTextFallback(bytes: ByteArray): String {
        val rawStr = String(bytes, Charsets.ISO_8859_1)
        val collected = StringBuilder()

        // 1. Try extracting from uncompressed streams
        extractTextOperators(rawStr, collected)

        // 2. Decompress FlateDecode streams
        val streamMarker = "stream"
        val endStreamMarker = "endstream"
        var idx = 0
        while (idx < rawStr.length) {
            val sStart = rawStr.indexOf(streamMarker, idx)
            if (sStart < 0) break
            var dataStart = sStart + streamMarker.length
            if (dataStart < rawStr.length && rawStr[dataStart] == '\r') dataStart++
            if (dataStart < rawStr.length && rawStr[dataStart] == '\n') dataStart++
            val sEnd = rawStr.indexOf(endStreamMarker, dataStart)
            if (sEnd < 0) break

            if (sEnd > dataStart && (sEnd - dataStart) < 2_000_000) {
                val slice = bytes.copyOfRange(dataStart, sEnd)
                val inflated = tryInflate(slice)
                if (inflated != null) {
                    extractTextOperators(String(inflated, Charsets.ISO_8859_1), collected)
                }
            }
            idx = sEnd + endStreamMarker.length
            if (collected.length > 24_000) break
        }

        return collected.toString()
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun tryInflate(input: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val buffer = ByteArray(4096)
            val out = ByteArrayOutputStream()
            var loops = 0
            while (!inflater.finished() && loops < 1000) {
                val count = inflater.inflate(buffer)
                if (count == 0) break
                out.write(buffer, 0, count)
                loops++
            }
            if (out.size() > 0) out.toByteArray() else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun extractTextOperators(content: String, out: StringBuilder) {
        val btRegex = Regex("BT(.*?)ET", RegexOption.DOT_MATCHES_ALL)
        val parenRegex = Regex("\\(([^()\\\\]*(?:\\\\.[^()\\\\]*)*)\\)\\s*(?:Tj|'|\"|\\])")
        for (btMatch in btRegex.findAll(content)) {
            val block = btMatch.groupValues[1]
            var hadLine = false
            for (textMatch in parenRegex.findAll(block)) {
                val decoded = textMatch.groupValues[1]
                    .replace("\\n", "\n")
                    .replace("\\r", "")
                    .replace("\\t", " ")
                    .replace("\\(", "(")
                    .replace("\\)", ")")
                    .replace("\\\\", "\\")
                if (decoded.any { it.isLetterOrDigit() }) {
                    out.append(decoded)
                    hadLine = true
                }
            }
            if (hadLine) out.append('\n')
            if (out.length > 24_000) break
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }

    private fun guessMimeType(name: String): String = when {
        name.endsWith(".pdf", true) -> "application/pdf"
        name.endsWith(".md", true) -> "text/markdown"
        name.endsWith(".json", true) -> "application/json"
        name.endsWith(".csv", true) -> "text/csv"
        else -> "text/plain"
    }
}
