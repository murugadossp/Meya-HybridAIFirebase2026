package com.meya.truecost.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.Writer
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.UUID

enum class DeleteOutcome {
    DELETED,
    ALREADY_MISSING,
    FAILED
}

/**
 * Bounded [Writer] that caps characters written across an entire PDF extraction pass
 * BEFORE buffering an unbounded page string in memory.
 */
class BoundedCharWriter(private val maxTotalChars: Int) : Writer() {
    private val pageBuffer = StringBuilder()
    var totalWritten: Int = 0
        private set

    fun resetPage() {
        pageBuffer.setLength(0)
    }

    fun currentPageText(): String = pageBuffer.toString().trim()

    override fun write(cbuf: CharArray, off: Int, len: Int) {
        if (len <= 0) return
        if (totalWritten + len > maxTotalChars) {
            throw IllegalStateException("PDF text is too large to process safely on-device.")
        }
        pageBuffer.append(cbuf, off, len)
        totalWritten += len
    }

    override fun flush() = Unit
    override fun close() = Unit
}

/**
 * Pure-JVM helper for safe, bounded PDF staging/persistence, canonical path containment
 * under `saved_pdfs/`, orphan reconciliation, and strict bounded UTF-8 text reads.
 */
class SavedPdfStorage(private val savedPdfDir: File) {

    companion object {
        const val MAX_PDF_BYTES: Long = 15L * 1024 * 1024 // 15 MB
        const val MAX_TEXT_BYTES: Int = 512 * 1024 // 512 KB
        const val MAX_PDF_PAGES: Int = 100
        const val MAX_EXTRACTED_CHARS: Int = 500_000
        private const val STAGING_PREFIX = "staging_"
        private val PDF_MAGIC = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D) // %PDF-

        /** Process-wide lock serializing PDF import, select, delete, and orphan reconciliation across ViewModels. */
        val processMutex = kotlinx.coroutines.sync.Mutex()
    }

    private fun ensureDir(): File = savedPdfDir.apply { mkdirs() }

    /**
     * Resolves a stored reference (preferred: relative filename; backward-compatible: legacy
     * absolute path) strictly inside [savedPdfDir]. Returns null if the path escapes [savedPdfDir].
     */
    fun resolveContainedFile(storedRef: String?): File? {
        if (storedRef.isNullOrBlank()) return null
        val dir = ensureDir().canonicalFile
        val trimmed = storedRef.trim()
        val candidate = if (File(trimmed).isAbsolute) File(trimmed) else File(dir, trimmed)
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        return if (canonical.parentFile == dir && canonical.name != dir.name) canonical else null
    }

    fun normalizeStoredKey(storedRef: String?): String? = resolveContainedFile(storedRef)?.name

    fun sanitizeDisplayName(rawName: String?): String {
        val base = rawName?.trim().takeIf { !it.isNullOrEmpty() } ?: "Contract.pdf"
        return if (base.endsWith(".pdf", ignoreCase = true)) base else "$base.pdf"
    }

    /**
     * Streams [input] into an exclusively created staging file under [savedPdfDir], validating
     * the `%PDF-` header and enforcing [maxBytes]. Cleans up the staging file on any error.
     */
    fun stagePdfStream(
        input: InputStream,
        maxBytes: Long = MAX_PDF_BYTES,
        onStagingCreated: (File) -> Unit = {},
        checkActive: () -> Unit = {}
    ): File {
        val dir = ensureDir()
        val stagingFile = File(dir, "${STAGING_PREFIX}${UUID.randomUUID()}.tmp")
        if (!stagingFile.createNewFile()) {
            throw IllegalStateException("Could not create staging file for PDF import.")
        }
        onStagingCreated(stagingFile)
        try {
            val buf = ByteArray(8192)
            var total = 0L
            val header = ByteArray(PDF_MAGIC.size)
            var headerFilled = 0

            FileOutputStream(stagingFile).use { out ->
                while (true) {
                    checkActive()
                    val n = input.read(buf)
                    if (n <= 0) break
                    if (headerFilled < PDF_MAGIC.size) {
                        val take = minOf(n, PDF_MAGIC.size - headerFilled)
                        System.arraycopy(buf, 0, header, headerFilled, take)
                        headerFilled += take
                        if (headerFilled == PDF_MAGIC.size && !header.contentEquals(PDF_MAGIC)) {
                            throw IllegalStateException("Selected file is not a valid PDF document.")
                        }
                    }
                    total += n
                    if (total > maxBytes) {
                        throw IllegalStateException(
                            "PDF exceeds the ${maxBytes / (1024 * 1024)} MB limit. Please choose a smaller contract PDF."
                        )
                    }
                    out.write(buf, 0, n)
                }
                out.flush()
            }
            if (total == 0L || headerFilled < PDF_MAGIC.size || !header.contentEquals(PDF_MAGIC)) {
                throw IllegalStateException("Selected file is empty or not a valid PDF document.")
            }
            return stagingFile
        } catch (t: Throwable) {
            runCatching { stagingFile.delete() }
            throw t
        }
    }

    /**
     * Promotes a validated staging file to a collision-free permanent filename inside [savedPdfDir].
     * Returns the relative filename (stored key) and promoted [File].
     */
    fun promoteStagedFile(stagingFile: File, displayName: String): Pair<String, File> {
        val dir = ensureDir()
        val cleanName = sanitizeDisplayName(displayName)
        val safeBase = cleanName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(56)
        val uniqueName = "pdf_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}_$safeBase"
        val destFile = File(dir, uniqueName)
        if (!stagingFile.renameTo(destFile)) {
            try {
                stagingFile.copyTo(destFile, overwrite = false)
                stagingFile.delete()
            } catch (t: Throwable) {
                runCatching { destFile.delete() }
                runCatching { stagingFile.delete() }
                throw IllegalStateException("Could not save PDF to app storage.", t)
            }
        }
        return uniqueName to destFile
    }

    fun deleteFile(storedRef: String?): DeleteOutcome {
        val target = resolveContainedFile(storedRef) ?: return DeleteOutcome.ALREADY_MISSING
        if (!target.exists()) return DeleteOutcome.ALREADY_MISSING
        return try {
            if (target.delete() || !target.exists()) DeleteOutcome.DELETED else DeleteOutcome.FAILED
        } catch (_: SecurityException) {
            DeleteOutcome.FAILED
        }
    }

    /**
     * Removes stale staging files and any unreferenced files under [savedPdfDir].
     */
    fun reconcileOrphans(referencedRefs: Collection<String>): Int {
        val dir = ensureDir()
        val keepNames = referencedRefs.mapNotNull { normalizeStoredKey(it) }.toSet()
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val isStaleStaging = file.name.startsWith(STAGING_PREFIX)
            val isUnreferenced = file.name !in keepNames
            if (isStaleStaging || isUnreferenced) {
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    removed++
                }
            }
        }
        return removed
    }

    /**
     * Reads at most [maxBytes] of strict UTF-8 plain text, rejecting binary/non-text files
     * (NUL bytes, PDF/image/archive headers, or malformed UTF-8 byte sequences).
     */
    fun readBoundedUtf8Text(
        input: InputStream,
        maxBytes: Int = MAX_TEXT_BYTES,
        checkActive: () -> Unit = {}
    ): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            checkActive()
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                throw IllegalStateException(
                    "Text file exceeds the ${maxBytes / 1024} KB limit. Please choose a smaller .txt offer."
                )
            }
            out.write(buf, 0, n)
        }
        val bytes = out.toByteArray()
        if (bytes.isEmpty()) {
            throw IllegalStateException("The selected text file is empty.")
        }
        // Reject obvious binary files (NUL bytes or PDF/PNG/JPEG/ZIP magic headers)
        if (bytes.any { it == 0.toByte() }) {
            throw IllegalStateException("Please choose a plain text (.txt) file.")
        }
        val looksLikePdf = bytes.size >= 5 && bytes.sliceArray(0 until 5).contentEquals(PDF_MAGIC)
        val looksLikePng = bytes.size >= 4 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
        val looksLikeJpeg = bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
        val looksLikeZip = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
        if (looksLikePdf || looksLikePng || looksLikeJpeg || looksLikeZip) {
            throw IllegalStateException("Please choose a plain text (.txt) file, not a binary or PDF file.")
        }

        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = try {
            decoder.decode(ByteBuffer.wrap(bytes)).toString().trim()
        } catch (_: CharacterCodingException) {
            throw IllegalStateException("Selected file is not valid UTF-8 plain text.")
        }
        if (text.isBlank()) {
            throw IllegalStateException("The selected text file has no readable text.")
        }
        return text
    }
}
