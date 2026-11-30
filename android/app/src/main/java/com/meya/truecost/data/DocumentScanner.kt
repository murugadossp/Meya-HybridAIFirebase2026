package com.meya.truecost.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.meya.truecost.domain.LoadedDocument
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * On-device OCR (ML Kit Text Recognition) and PDF/Text document reading.
 * Nothing leaves the device during OCR or PDF text extraction.
 */
class DocumentScanner(private val context: Context) {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val result = recognizer.process(image).await()
        result.text.trim()
    }

    suspend fun recognizeUri(uri: Uri): String = withContext(Dispatchers.IO) {
        val image = InputImage.fromFilePath(context, uri)
        val result = recognizer.process(image).await()
        result.text.trim()
    }

    private val savedPdfDir: File
        get() = File(context.filesDir, "saved_pdfs").apply { mkdirs() }

    /**
     * Copies the user-selected PDF into permanent app-internal storage (`files/saved_pdfs/`),
     * validates it with PDFBox, extracts page text, and returns a [LoadedDocument] linked to
     * the persisted file path so the user can re-open or re-audit it anytime.
     */
    suspend fun readPdf(uri: Uri): LoadedDocument = withContext(Dispatchers.IO) {
        val rawName = resolveFileName(uri) ?: "Contract.pdf"
        val fileName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"
        val safeBase = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64)
        val destFile = File(savedPdfDir, "pdf_${System.currentTimeMillis()}_$safeBase")

        val copiedBytes = context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Could not open the selected PDF.")

        if (copiedBytes <= 0L || !destFile.exists()) {
            destFile.delete()
            throw IllegalStateException("The selected PDF file is empty.")
        }

        try {
            extractPdfPages(destFile, fileName)
        } catch (e: Exception) {
            destFile.delete()
            throw IllegalStateException(
                e.message ?: "This file could not be read as a PDF. Please choose a valid .pdf contract.",
                e
            )
        }
    }

    suspend fun readSavedPdf(localFilePath: String, fileName: String): LoadedDocument = withContext(Dispatchers.IO) {
        val file = File(localFilePath)
        if (!file.exists() || !file.canRead()) {
            throw IllegalStateException("Saved PDF file was not found on this device.")
        }
        extractPdfPages(file, fileName)
    }

    fun deleteSavedPdfFile(localFilePath: String) {
        runCatching { File(localFilePath).delete() }
    }

    fun openSavedPdf(localFilePath: String): Result<Unit> = runCatching {
        val file = File(localFilePath)
        if (!file.exists()) {
            throw IllegalStateException("Saved PDF file could not be found.")
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(viewIntent, "Open contract PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun extractPdfPages(file: File, fileName: String): LoadedDocument {
        val pages = mutableListOf<String>()
        PDDocument.load(file).use { doc ->
            val stripper = PDFTextStripper()
            for (page in 1..doc.numberOfPages) {
                stripper.startPage = page
                stripper.endPage = page
                pages.add(stripper.getText(doc).trim())
            }
        }
        if (pages.all { it.isBlank() }) {
            throw IllegalStateException("This looks like a scanned PDF with no selectable text yet.")
        }
        return LoadedDocument(
            fileName = fileName,
            pages = pages,
            localFilePath = file.absolutePath,
            fileSizeBytes = file.length()
        )
    }

    suspend fun readPlainText(uri: Uri): String = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText().trim() }
            ?: throw IllegalStateException("Could not open the selected text file.")
    }

    private fun resolveFileName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }
}
