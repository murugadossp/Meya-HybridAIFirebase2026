package com.meya.truecost.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.meya.truecost.domain.LoadedDocument
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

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

    suspend fun readPdf(uri: Uri): LoadedDocument = withContext(Dispatchers.IO) {
        val fileName = resolveFileName(uri) ?: "Contract.pdf"
        val pages = mutableListOf<String>()
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { doc ->
                val stripper = PDFTextStripper()
                for (page in 1..doc.numberOfPages) {
                    stripper.startPage = page
                    stripper.endPage = page
                    pages.add(stripper.getText(doc).trim())
                }
            }
        } ?: throw IllegalStateException("Could not open the selected PDF.")

        if (pages.all { it.isBlank() }) {
            throw IllegalStateException("This looks like a scanned PDF with no selectable text yet.")
        }
        LoadedDocument(fileName = fileName, pages = pages)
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
