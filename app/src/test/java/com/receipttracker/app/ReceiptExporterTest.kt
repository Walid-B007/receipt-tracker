package com.receipttracker.app

import com.receipttracker.app.data.ReceiptExporter
import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.ProductCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptExporterTest {

    private fun sampleData(): List<ReceiptWithItems> {
        val receipt = ReceiptEntity(
            id = 7L,
            storeName = "Trader Joe's, Downtown",
            purchaseDate = "2026-12-28",
            currency = "USD",
            subtotalCents = 1249L,
            taxCents = 100L,
            discountsCents = 50L,
            totalCents = 1299L
        )
        val items = listOf(
            LineItemEntity(
                id = 1L,
                receiptId = 7L,
                rawText = "ORG \"BABY\" SPINACH",
                name = "Organic Baby Spinach",
                quantity = 1.0,
                unit = "ea",
                unitPriceCents = 349L,
                totalPriceCents = 349L,
                category = "PRODUCE"
            ),
            LineItemEntity(
                id = 2L,
                receiptId = 7L,
                rawText = "WHOLE MLK GAL",
                name = "Whole Milk, 1 gal",
                quantity = 2.0,
                unit = "ea",
                unitPriceCents = 450L,
                totalPriceCents = 900L,
                category = "DAIRY_EGGS"
            )
        )
        return listOf(ReceiptWithItems(receipt = receipt, items = items))
    }

    @Test
    fun csvIncludesHeaderAndProperlyEscapesCommasAndQuotes() {
        val csv = ReceiptExporter.toCsv(ProductCatalog.build(sampleData()))
        val lines = csv.trim().lines()

        assertEquals(3, lines.size)
        assertEquals(ReceiptExporter.CSV_HEADER, lines[0])
        assertTrue(lines[1].contains("\"Trader Joe's, Downtown\""))
        assertTrue(lines[1].contains("\"ORG \"\"BABY\"\" SPINACH\""))
        assertTrue(lines[2].contains("\"Whole Milk, 1 gal\""))
        assertTrue(lines[2].endsWith(",9.00,1.00,0.50,12.99,\"Trader Joe's, Downtown\",\"Whole Milk, 1 gal\",Milk,"))
    }

    @Test
    fun csvEmitsFallbackRowForReceiptWithNoItems() {
        val emptyReceipt = ReceiptWithItems(
            receipt = ReceiptEntity(
                id = 9L,
                storeName = "Corner Market",
                purchaseDate = "2026-12-27",
                currency = "USD",
                totalCents = 420L
            ),
            items = emptyList()
        )
        val lines = ReceiptExporter.toCsv(ProductCatalog.build(listOf(emptyReceipt))).trim().lines()
        assertEquals(2, lines.size)
        assertTrue(lines[1].startsWith("9,2026-12-27,Corner Market,USD,"))
        assertTrue(lines[1].endsWith(",0.00,0.00,4.20,Corner Market,,,"))
    }

    @Test
    fun jsonExportIncludesEnvelopeAndItems() {
        val json = ReceiptExporter.toJson(ProductCatalog.build(sampleData()), exportedAtIso = "2026-12-28T10:00:00Z")
        assertTrue(json.contains("\"exportedAt\": \"2026-12-28T10:00:00Z\""))
        assertTrue(json.contains("\"receiptCount\": 1"))
        assertTrue(json.contains("\"Organic Baby Spinach\""))
        assertTrue(json.contains("\"DAIRY_EGGS\""))
    }
}
