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
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.StringWriter

/**
 * On-device OCR (ML Kit Text Recognition) and bounded PDF/Text document reading & persistence.
 * Nothing leaves the device during OCR or PDF text extraction.
 */
class DocumentScanner(private val context: Context) {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val storage: SavedPdfStorage by lazy {
        SavedPdfStorage(File(context.filesDir, "saved_pdfs"))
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

    /**
     * Stages the user-selected PDF under `files/saved_pdfs/`, validates magic header, size cap,
     * and page text in a single PDFBox pass, then promotes it to a collision-free relative filename.
     * Any failure or coroutine cancellation deletes staged/promoted files cleanly.
     */
    suspend fun readPdf(uri: Uri): LoadedDocument = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        val displayName = storage.sanitizeDisplayName(resolveFileName(uri))
        var stagedFile: File? = null
        var promotedKey: String? = null
        try {
            stagedFile = context.contentResolver.openInputStream(uri)?.use { input ->
                storage.stagePdfStream(
                    input = input,
                    maxBytes = SavedPdfStorage.MAX_PDF_BYTES,
                    checkActive = { ctx.ensureActive() }
                )
            } ?: throw IllegalStateException("Could not open the selected PDF.")

            ctx.ensureActive()
            val pages = extractPdfPagesSinglePass(stagedFile) { ctx.ensureActive() }
            ctx.ensureActive()

            val (storedKey, destFile) = storage.promoteStagedFile(stagedFile, displayName)
            stagedFile = null
            promotedKey = storedKey

            LoadedDocument(
                fileName = displayName,
                pages = pages,
                localFilePath = storedKey,
                fileSizeBytes = destFile.length()
            )
        } catch (t: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) {
                stagedFile?.let { runCatching { it.delete() } }
                promotedKey?.let { storage.deleteFile(it) }
            }
            if (t is CancellationException) throw t
            throw IllegalStateException(
                t.message ?: "This file could not be read as a PDF. Please choose a valid .pdf contract.",
                t
            )
        }
    }

    suspend fun readSavedPdf(storedRef: String, fileName: String): LoadedDocument = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        val file = storage.resolveContainedFile(storedRef)
            ?: throw IllegalStateException("Invalid saved PDF reference.")
        if (!file.exists() || !file.canRead()) {
            throw IllegalStateException("Saved PDF file was not found on this device.")
        }
        val pages = extractPdfPagesSinglePass(file) { ctx.ensureActive() }
        LoadedDocument(
            fileName = fileName,
            pages = pages,
            localFilePath = file.name,
            fileSizeBytes = file.length()
        )
    }

    suspend fun deleteSavedPdfFile(storedRef: String): DeleteOutcome = withContext(Dispatchers.IO) {
        storage.deleteFile(storedRef)
    }

    suspend fun reconcileOrphanedPdfs(referencedRefs: Collection<String>): Int = withContext(Dispatchers.IO) {
        storage.reconcileOrphans(referencedRefs)
    }

    fun openSavedPdf(storedRef: String): Result<Unit> = runCatching {
        val file = storage.resolveContainedFile(storedRef)
            ?: throw IllegalStateException("Invalid saved PDF reference.")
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
        val handlers = context.packageManager.queryIntentActivities(viewIntent, 0)
        if (handlers.isEmpty()) {
            throw IllegalStateException("No PDF viewer app is installed on this device.")
        }
        val chooser = Intent.createChooser(viewIntent, "Open contract PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    suspend fun readPlainText(uri: Uri): String = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        context.contentResolver.openInputStream(uri)?.use { input ->
            storage.readBoundedUtf8Text(
                input = input,
                maxBytes = SavedPdfStorage.MAX_TEXT_BYTES,
                checkActive = { ctx.ensureActive() }
            )
        } ?: throw IllegalStateException("Could not open the selected text file.")
    }

    /**
     * Extracts all pages in a single PDFBox pass with temp-file-backed scratch memory
     * and explicit page/character bounds to prevent OOM on oversized contracts.
     */
    private fun extractPdfPagesSinglePass(file: File, checkActive: () -> Unit): List<String> {
        val pages = mutableListOf<String>()
        var totalChars = 0
        val memSetting = MemoryUsageSetting.setupTempFileOnly(SavedPdfStorage.MAX_PDF_BYTES)
        PDDocument.load(file, memSetting).use { doc ->
            if (doc.numberOfPages <= 0) {
                throw IllegalStateException("This PDF has no readable pages.")
            }
            if (doc.numberOfPages > SavedPdfStorage.MAX_PDF_PAGES) {
                throw IllegalStateException(
                    "PDF has ${doc.numberOfPages} pages (max ${SavedPdfStorage.MAX_PDF_PAGES}). Please choose a shorter contract."
                )
            }
            val stripper = object : PDFTextStripper() {
                private val pageWriter = StringWriter()

                override fun startPage(page: PDPage) {
                    checkActive()
                    pageWriter.buffer.setLength(0)
                    output = pageWriter
                    super.startPage(page)
                }

                override fun endPage(page: PDPage) {
                    super.endPage(page)
                    val text = pageWriter.toString().trim()
                    totalChars += text.length
                    if (totalChars > SavedPdfStorage.MAX_EXTRACTED_CHARS) {
                        throw IllegalStateException("PDF text is too large to process safely on-device.")
                    }
                    pages.add(text)
                }
            }
            stripper.startPage = 1
            stripper.endPage = doc.numberOfPages
            stripper.writeText(doc, StringWriter())
        }
        if (pages.all { it.isBlank() }) {
            throw IllegalStateException("This looks like a scanned PDF with no selectable text yet.")
        }
        return pages
    }

    private fun resolveFileName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }
}
