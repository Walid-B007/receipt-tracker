package com.receipttracker.app

import com.receipttracker.app.data.ReceiptExporter
import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptImageStorage
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.ondevice.LocalModelCatalog
import com.receipttracker.app.data.ondevice.sha256Hex
import com.receipttracker.app.data.remote.ExtractionOutcome
import com.receipttracker.app.data.remote.GeminiReceiptExtractor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SecurityTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun onlyFilesDirectlyInTheReceiptsFolderCountAsScans() {
        val files = temp.root
        val receipts = File(files, "receipts").apply { mkdirs() }
        File(files, "receipts_other").mkdirs()
        fun isScan(path: String) = ReceiptImageStorage.isDirectlyInside(receipts, path)

        assertTrue(isScan("$receipts/receipt_1a2b_p1.jpg"))
        assertFalse(isScan("$files/databases/receipt_tracker.db"))
        assertFalse(isScan("$receipts/../databases/receipt_tracker.db"))
        assertFalse(isScan("${files}/receipts_other/a.jpg"))
        assertFalse(isScan("$receipts/nested/a.jpg"))
        assertFalse(isScan(receipts.path))
        assertFalse(isScan(""))
        assertFalse(isScan("$receipts/a\u0000.jpg"))
    }

    @Test
    fun malformedApiKeyIsRefusedWithoutBeingQuoted() = runBlocking {
        val scan = temp.newFile("scan.jpg").apply { writeText("x") }
        for (key in listOf("SECRET\u20261234", "SECRET 1234", "SECRET\n1234", "SECRET\u00e91234")) {
            val test = GeminiReceiptExtractor().testConnection(key, "any-model")
            assertTrue(test.isFailure)
            assertFalse(test.exceptionOrNull()?.message.orEmpty().contains("SECRET"))

            val read = GeminiReceiptExtractor().extractFromImages(listOf(scan), key, "any-model", "USD")
            assertTrue((read as ExtractionOutcome.Error).isAuthError)
            assertFalse(read.message.contains("SECRET"))
        }
        assertTrue(GeminiReceiptExtractor.isWellFormedKey("AQ.Ab8_-xyz123"))
    }

    @Test
    fun csvCellsCannotStartAFormula() {
        val receipts = listOf(
            ReceiptWithItems(
                receipt = ReceiptEntity(storeName = "=HYPERLINK(\"http://x\")", purchaseDate = "2026-12-29", totalCents = -250L),
                items = listOf(
                    LineItemEntity(name = "@SUM(A1)", rawText = " +1", unit = "-x", totalPriceCents = -250L, category = "OTHER")
                )
            )
        )
        val row = ReceiptExporter.toCsv(ProductCatalog.build(receipts)).lines()[1]
        assertTrue(row.contains("\"'=HYPERLINK(\"\"http://x\"\")\""))
        assertTrue(row.contains(",'@SUM(A1),' +1,"))
        assertTrue(row.contains(",'-x,"))
        // Amounts stay numbers, so refunds still add up.
        assertTrue(row.endsWith(",-2.50,\"'=HYPERLINK(\"\"http://x\"\")\",'@SUM(A1),,"))
        assertEquals("Trader Joe's", ReceiptExporter.plainText("Trader Joe's"))
    }

    @Test
    fun modelDownloadsArePinnedToOneFileAndChecksum() {
        LocalModelCatalog.PRESETS.forEach { preset ->
            assertTrue(preset.downloadUrl, Regex("https://huggingface\\.co/.+/resolve/[0-9a-f]{40}/.+").matches(preset.downloadUrl))
            assertTrue(preset.downloadUrl.endsWith("/" + preset.fileName))
            assertTrue(Regex("[0-9a-f]{64}").matches(preset.sha256))
        }
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".byteInputStream())
        )
    }
}
