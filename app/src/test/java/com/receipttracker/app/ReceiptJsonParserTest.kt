package com.receipttracker.app

import com.receipttracker.app.data.model.ReceiptJsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptJsonParserTest {

    @Test
    fun stripsQwenThinkingBlockAndParsesJson() {
        val raw = """
            <think>
            Let me carefully check the store name and each line item.
            GV 2% MLK -> Great Value 2% Milk (3.49)
            </think>
            {"storeName":"Walmart","purchaseDate":"2026-12-28","currency":"usd","tax":0.28,"discounts":0.50,"total":3.27,"items":[{"rawText":"GV 2% MLK","name":"Great Value 2% Milk","quantity":1,"totalPrice":3.49,"category":"dairy_eggs"}]}
        """.trimIndent()

        val result = ReceiptJsonParser.parseReceiptJson(raw)
        assertEquals("Walmart", result.storeName)
        assertEquals("USD", result.currency)
        assertEquals(1, result.items.size)
        assertEquals("DAIRY_EGGS", result.items[0].category)
        assertEquals(3.49, result.items[0].totalPrice, 0.001)
    }

    @Test
    fun extractsBalancedJsonObjectFromProseAndCodeFences() {
        val raw = """
            Sure! Here is the parsed receipt:
            ```json
            {"storeName":"Trader Joe's {Downtown}","currency":"USD","tax":-0.45,"discounts":-1.25,"total":-12.00,"items":[{"rawText":"BANANAS","name":"","quantity":0,"totalPrice":1.29,"category":"produce"}]}
            ```
            Hope that helps!
        """.trimIndent()

        val result = ReceiptJsonParser.parseReceiptJson(raw)
        assertEquals("Trader Joe's {Downtown}", result.storeName)
        assertEquals(0.45, result.tax, 0.001)
        assertEquals(1.25, result.discounts, 0.001)
        assertEquals(12.00, result.total, 0.001)
        assertEquals("BANANAS", result.items[0].name)
        assertEquals(1.0, result.items[0].quantity, 0.001)
        assertEquals("PRODUCE", result.items[0].category)
    }

    @Test(expected = IllegalStateException::class)
    fun throwsWhenNoJsonObjectPresent() {
        ReceiptJsonParser.parseReceiptJson("Sorry, I could not read the receipt.")
    }

    @Test(expected = IllegalStateException::class)
    fun throwsOnEmptyOutput() {
        ReceiptJsonParser.parseReceiptJson("   ")
    }

    @Test
    fun oneOddlyWrittenNumberDoesNotLoseTheReceipt() {
        val raw = """{"storeName":"Carrefour","currency":"€","tax":"1,10 €","total":"12,50","discounts":null,"subtotal":null,"items":[{"rawText":"LAIT","name":"Lait","quantity":"2 ea","unitPrice":null,"totalPrice":"$3.49","category":"Dairy & Eggs"}]}"""

        val result = ReceiptJsonParser.parseReceiptJson(raw)
        assertEquals("EUR", result.currency)
        assertEquals(12.5, result.total, 0.001)
        assertEquals(1.1, result.tax, 0.001)
        assertEquals(0.0, result.discounts, 0.001)
        assertEquals(2.0, result.items[0].quantity, 0.001)
        assertEquals(3.49, result.items[0].totalPrice, 0.001)
        assertEquals("DAIRY_EGGS", result.items[0].category)
    }

    @Test
    fun missingCurrencyUsesTheDefaultInsteadOfDollars() {
        val raw = """{"storeName":"Lidl","total":3,"items":[]}"""
        assertEquals("EUR", ReceiptJsonParser.parseReceiptJson(raw, "eur").currency)
        assertEquals("CAD", ReceiptJsonParser.parseReceiptJson(raw.replace("3,", "3,\"currency\":\"$\","), "CAD").currency)
    }

    @Test
    fun recoversCompleteItemsFromACutOffAnswer() {
        val raw = """{"storeName":"Aldi","total":9.99,"items":[{"name":"Milk","totalPrice":1.5},{"name":"Bread","totalPrice":2.5},{"name":"Che"""

        val result = ReceiptJsonParser.parseReceiptJson(raw)
        assertTrue(result.isPartial)
        assertEquals(listOf("Milk", "Bread"), result.items.map { it.name })
        assertEquals(9.99, result.total, 0.001)
    }

    @Test
    fun normalizesDatesAndDropsImpossibleOnes() {
        fun dateFor(text: String) =
            ReceiptJsonParser.parseReceiptJson("""{"currency":"EUR","purchaseDate":"$text"}""").purchaseDate
        assertEquals("2026-12-28", dateFor("28/12/2026"))
        assertEquals(null, dateFor("2026-13-45"))
    }

    @Test
    fun dropsUnitsThatAreNotUnits() {
        fun unitFor(unit: String) = ReceiptJsonParser.parseReceiptJson(
            """{"items":[{"name":"Cheddar","unit":"$unit","totalPrice":4.15}]}"""
        ).items.single().unit
        assertEquals("kg", unitFor("kg"))
        assertEquals(null, unitFor("200G"))
        assertEquals(null, unitFor("1,10"))
    }
}
