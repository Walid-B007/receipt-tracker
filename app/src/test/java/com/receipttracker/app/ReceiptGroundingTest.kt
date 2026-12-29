package com.receipttracker.app

import com.receipttracker.app.data.model.ExtractedLineItem
import com.receipttracker.app.data.model.PrintedReceiptParser
import com.receipttracker.app.data.model.ReceiptExtractionResult
import com.receipttracker.app.data.model.ReceiptGrounding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReceiptGroundingTest {
    private val today = LocalDate.of(2026, 12, 28)

    /** Exactly what ML Kit returned for a scanned test receipt, split amounts included. */
    private val euroText = """
        LIDL MARKET
        12 Test Street
        28/12/ 2026 18:04
        WHOLE MILK 1L    1,29
        BAGUETTE 2 X 1,10    2,20
        GALA APPLES    3, 49
        CHEDDAR 200G    4,15
        DISCOUNT    -0, 50
        TOTAL EUR    10,63
        VAT 5, 5% INCL. 0,55
    """.trimIndent()

    private val dollarText = """
        WHOLE FOODS MARKET
        12/27/2026 06:04 PM
        ORG BBY SPNCH    3.99 F
        ATL SALMON FLT
        1.42 lb @ 14.99/lb    21.29 F
        GV 2% MLK    ${'$'}6.98
        COUPON    3.00-
        SUBTOTAL    29.26
        SALES TAX    2.12
        TOTAL    ${'$'}31.38
        VISA    31.38
        CHANGE    0.00
    """.trimIndent()

    private fun parse(text: String, currency: String = "USD") = PrintedReceiptParser.parse(text, currency, today)

    @Test
    fun readsAReceiptWithTaxIncluded() {
        val printed = parse(euroText)
        assertEquals("LIDL MARKET", printed.storeName)
        assertEquals(listOf("2026-12-28"), printed.dates)
        assertEquals("EUR", printed.currency)
        assertEquals(1063L, printed.totalCents)
        assertEquals(55L, printed.taxCents)
        assertEquals(50L, printed.discountsCents)
        assertEquals(listOf(129L, 220L, 349L, 415L), printed.items.map { it.cents })
        assertEquals("Baguette", printed.items[1].name)
        assertEquals(2.0, printed.items[1].quantity!!, 0.0)
    }

    @Test
    fun readsAReceiptWithTaxOnTopAndWeighedItems() {
        val printed = parse(dollarText)
        assertEquals(listOf(399L, 2129L, 698L), printed.items.map { it.cents })
        assertEquals("Atl salmon flt", printed.items[1].name)
        assertEquals(1.42, printed.items[1].quantity!!, 0.0)
        assertEquals("lb", printed.items[1].unit)
        assertEquals(300L, printed.discountsCents)
        assertEquals(212L, printed.taxCents)
        assertEquals(3138L, printed.totalCents)
        assertEquals(listOf("2026-12-27"), printed.dates)
    }

    @Test
    fun repairsAnAnswerThatSkippedTheItemsAndChangedTheTotal() {
        // The real answer Qwen2.5 1.5B gave for euroText.
        val model = ReceiptExtractionResult(
            storeName = "LIDL MARKET", purchaseDate = "2026-12-12", currency = "EUR",
            tax = 0.55, discounts = 0.50, total = 11.18
        )
        val result = ReceiptGrounding.ground(model, parse(euroText))
        assertEquals("2026-12-28", result.purchaseDate)
        assertEquals(10.63, result.total, 0.001)
        assertEquals(4, result.items.size)
    }

    @Test
    fun keepsTheModelsNamesAndCategoriesOnPrintedRows() {
        val model = ReceiptExtractionResult(
            storeName = "Lidl",
            total = 10.63,
            items = listOf(
                ExtractedLineItem(rawText = "CHEDDAR 200G", name = "Cheddar cheese", totalPrice = 4.51, category = "DAIRY_EGGS"),
                ExtractedLineItem(rawText = "SOY SAUCE", name = "Invented", totalPrice = 9.99, category = "PANTRY_STAPLES")
            )
        )
        val items = ReceiptGrounding.ground(model, parse(euroText)).items
        assertEquals(listOf("Whole milk 1l", "Baguette", "Gala apples", "Cheddar cheese"), items.map { it.name })
        assertEquals("DAIRY_EGGS", items.last().category)
        assertEquals(4.15, items.last().totalPrice, 0.001)
    }

    @Test
    fun ignoresQuantitiesThatAreNotPrinted() {
        val model = ReceiptExtractionResult(
            total = 10.63,
            items = listOf(
                ExtractedLineItem(rawText = "GALA APPLES", name = "Gala Apples", quantity = 3.0, totalPrice = 1.47),
                ExtractedLineItem(rawText = "BAGUETTE 2 X 1,10", name = "Baguette", quantity = 2.0, totalPrice = 2.2)
            )
        )
        val items = ReceiptGrounding.ground(model, parse(euroText)).items
        assertEquals(listOf(1.0, 2.0, 1.0, 1.0), items.map { it.quantity })
        assertEquals(3.49, items[2].totalPrice, 0.001)
    }

    @Test
    fun trustsAModelAnswerThatAddsUp() {
        val items = listOf(
            ExtractedLineItem(name = "Organic Baby Spinach", totalPrice = 3.99),
            ExtractedLineItem(name = "Atlantic Salmon Fillet", totalPrice = 21.29),
            ExtractedLineItem(name = "Great Value 2% Milk", totalPrice = 6.98)
        )
        val model = ReceiptExtractionResult(items = items, tax = 2.12, discounts = 3.0, total = 31.38)
        assertEquals(items, ReceiptGrounding.ground(model, parse(dollarText)).items)
    }

    @Test
    fun leavesTheModelAloneWhenNothingUsefulIsPrinted() {
        val model = ReceiptExtractionResult(
            storeName = "Shop", purchaseDate = "2026-12-01", currency = "JPY", total = 500.0,
            items = listOf(ExtractedLineItem(name = "Tea", totalPrice = 500.0))
        )
        val printed = parse("SHOP\nTEA 500\nGOKEI 500", "JPY")
        assertNull(printed.totalCents)
        assertTrue(printed.items.isEmpty())
        assertEquals(model, ReceiptGrounding.ground(model, printed))
    }

    @Test
    fun ignoresPhoneNumbersAndFutureDates() {
        assertTrue(parse("SHOP\nTEL 01-23-45\n12/12/2030").dates.isEmpty())
    }
}
