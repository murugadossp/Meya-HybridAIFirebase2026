package com.meya.truecost.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class SavedPdfStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newStorage(): Pair<SavedPdfStorage, File> {
        val dir = File(tempFolder.root, "saved_pdfs")
        return SavedPdfStorage(dir) to dir
    }

    @Test
    fun stageAndPromoteValidPdf_generatesUniqueRelativeKeys() {
        val (storage, dir) = newStorage()
        val payload = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n".toByteArray()

        val staged1 = storage.stagePdfStream(ByteArrayInputStream(payload))
        val (key1, file1) = storage.promoteStagedFile(staged1, "Contract.pdf")

        val staged2 = storage.stagePdfStream(ByteArrayInputStream(payload))
        val (key2, file2) = storage.promoteStagedFile(staged2, "Contract.pdf")

        assertNotEquals(key1, key2)
        assertFalse(File(key1).isAbsolute)
        assertTrue(file1.exists())
        assertTrue(file2.exists())
        assertEquals(dir.canonicalFile, file1.canonicalFile.parentFile)
        assertEquals(file1.canonicalFile, storage.resolveContainedFile(key1)?.canonicalFile)
    }

    @Test
    fun stageRejectsNonPdfHeaderAndCleansUpStagingFile() {
        val (storage, dir) = newStorage()
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val err = runCatching { storage.stagePdfStream(ByteArrayInputStream(pngBytes)) }.exceptionOrNull()
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("valid PDF", ignoreCase = true))
        assertEquals(0, dir.listFiles()?.size ?: 0)
    }

    @Test
    fun stageRejectsOversizedPdfAndCleansUpStagingFile() {
        val (storage, dir) = newStorage()
        val payload = "%PDF-1.7\n".toByteArray() + ByteArray(2048) { 'A'.code.toByte() }
        val err = runCatching {
            storage.stagePdfStream(ByteArrayInputStream(payload), maxBytes = 1024L)
        }.exceptionOrNull()
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("limit", ignoreCase = true))
        assertEquals(0, dir.listFiles()?.size ?: 0)
    }

    @Test
    fun stageCleansUpOnCancellation() {
        val (storage, dir) = newStorage()
        val payload = "%PDF-1.7\n".toByteArray() + ByteArray(16_384) { 'B'.code.toByte() }
        var calls = 0
        val err = runCatching {
            storage.stagePdfStream(ByteArrayInputStream(payload)) {
                if (++calls >= 2) throw InterruptedException("cancelled")
            }
        }.exceptionOrNull()
        assertNotNull(err)
        assertEquals(0, dir.listFiles()?.size ?: 0)
    }

    @Test
    fun resolveContainedFile_rejectsPathTraversalAndOutsidePaths() {
        val (storage, _) = newStorage()
        val outside = File(tempFolder.root, "secret.pdf").apply { writeText("secret") }

        assertNull(storage.resolveContainedFile("../secret.pdf"))
        assertNull(storage.resolveContainedFile(outside.absolutePath))
        assertNull(storage.resolveContainedFile("nested/file.pdf"))
        assertNull(storage.resolveContainedFile(""))
        assertEquals(DeleteOutcome.ALREADY_MISSING, storage.deleteFile("../secret.pdf"))
        assertTrue(outside.exists())
    }

    @Test
    fun deleteFile_distinguishesDeletedFromAlreadyMissing() {
        val (storage, _) = newStorage()
        val staged = storage.stagePdfStream(ByteArrayInputStream("%PDF-1.4\nbody".toByteArray()))
        val (key, file) = storage.promoteStagedFile(staged, "Gym.pdf")
        assertTrue(file.exists())

        assertEquals(DeleteOutcome.DELETED, storage.deleteFile(key))
        assertFalse(file.exists())
        assertEquals(DeleteOutcome.ALREADY_MISSING, storage.deleteFile(key))
    }

    @Test
    fun reconcileOrphans_removesStaleStagingAndUnreferencedPdfsOnly() {
        val (storage, dir) = newStorage()
        val s1 = storage.stagePdfStream(ByteArrayInputStream("%PDF-1.4\nkeep".toByteArray()))
        val (keepKey, keepFile) = storage.promoteStagedFile(s1, "Keep.pdf")

        val s2 = storage.stagePdfStream(ByteArrayInputStream("%PDF-1.4\norphan".toByteArray()))
        val (_, orphanFile) = storage.promoteStagedFile(s2, "Orphan.pdf")

        val staleTmp = File(dir, "staging_abandoned.tmp").apply { writeText("partial") }

        val removed = storage.reconcileOrphans(setOf(keepKey))
        assertEquals(2, removed)
        assertTrue(keepFile.exists())
        assertFalse(orphanFile.exists())
        assertFalse(staleTmp.exists())
    }

    @Test
    fun readBoundedUtf8Text_acceptsValidUtf8AndRejectsBinaryOversizedAndMalformed() {
        val (storage, _) = newStorage()

        val ok = storage.readBoundedUtf8Text(
            ByteArrayInputStream("₹999/month + 18% GST. 12-month lock-in.".toByteArray(Charsets.UTF_8))
        )
        assertTrue(ok.contains("₹999/month"))

        // Reject NUL bytes
        assertNotNull(runCatching {
            storage.readBoundedUtf8Text(ByteArrayInputStream(byteArrayOf('a'.code.toByte(), 0, 'b'.code.toByte())))
        }.exceptionOrNull())

        // Reject PDF masquerading as .txt
        assertNotNull(runCatching {
            storage.readBoundedUtf8Text(ByteArrayInputStream("%PDF-1.7\n1 0 obj".toByteArray()))
        }.exceptionOrNull())

        // Reject malformed UTF-8
        assertNotNull(runCatching {
            storage.readBoundedUtf8Text(ByteArrayInputStream(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0xFD.toByte())))
        }.exceptionOrNull())

        // Reject oversized text
        assertNotNull(runCatching {
            storage.readBoundedUtf8Text(ByteArrayInputStream(ByteArray(2048) { 'x'.code.toByte() }), maxBytes = 1024)
        }.exceptionOrNull())
    }

    @Test
    fun boundedCharWriter_enforcesTotalCapAcrossPagesBeforeOom() {
        val writer = BoundedCharWriter(maxTotalChars = 10)
        writer.write("hello")
        assertEquals("hello", writer.currentPageText())
        writer.resetPage()
        writer.write("world")
        assertEquals("world", writer.currentPageText())
        assertEquals(10, writer.totalWritten)
        val err = runCatching { writer.write("!") }.exceptionOrNull()
        assertNotNull(err)
        assertTrue(err!!.message!!.contains("too large", ignoreCase = true))
    }
}
