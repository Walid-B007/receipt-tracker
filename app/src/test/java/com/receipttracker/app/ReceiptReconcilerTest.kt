package com.receipttracker.app

import com.receipttracker.app.data.model.ReceiptReconciler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptReconcilerTest {

    @Test
    fun balancedReceiptWithinToleranceReturnsNoWarnings() {
        val report = ReceiptReconciler.reconcile(
            itemsTotalCents = listOf(499L, 350L, 1200L),
            discountsCents = 100L,
            taxCents = 156L,
            receiptTotalCents = 2107L, // expected 2105L, delta +2c (within 5c tolerance)
            purchaseDate = "2026-12-28",
            currencyCode = "USD"
        )

        assertTrue(report.isBalanced)
        assertEquals(2049L, report.itemsSumCents)
        assertEquals(2105L, report.expectedTotalCents)
        assertEquals(2L, report.deltaCents)
        assertTrue(report.warnings.isEmpty())
    }

    @Test
    fun mismatchedTotalGeneratesWarning() {
        val report = ReceiptReconciler.reconcile(
            itemsTotalCents = listOf(500L, 500L),
            discountsCents = 0L,
            taxCents = 80L,
            receiptTotalCents = 1280L,
            purchaseDate = "2026-12-28",
            currencyCode = "USD"
        )

        assertFalse(report.isBalanced)
        assertEquals(1080L, report.expectedTotalCents)
        assertEquals(200L, report.deltaCents)
        assertTrue(report.warnings.any { it.contains("higher than") })
    }

    @Test
    fun missingDateAndEmptyItemsProduceWarnings() {
        val report = ReceiptReconciler.reconcile(
            itemsTotalCents = emptyList(),
            discountsCents = 0L,
            taxCents = 0L,
            receiptTotalCents = 0L,
            purchaseDate = "12/28/2026",
            currencyCode = "USD"
        )

        assertTrue(report.isBalanced)
        assertTrue(report.warnings.any { it.contains("No line items") })
        assertTrue(report.warnings.any { it.contains("YYYY-MM-DD") })
    }

    @Test
    fun acceptsReceiptsWhosePricesAlreadyIncludeTax() {
        val report = ReceiptReconciler.reconcile(
            itemsTotalCents = listOf(1000L, 250L),
            discountsCents = 50L,
            taxCents = 200L,
            receiptTotalCents = 1200L,
            purchaseDate = "2026-12-28",
            currencyCode = "EUR"
        )

        assertTrue(report.isBalanced)
        assertTrue(report.isTaxIncluded)
        assertEquals(1200L, report.expectedTotalCents)
    }

    @Test
    fun rejectsDatesThatLookIsoButDoNotExist() {
        val report = ReceiptReconciler.reconcile(listOf(100L), 0L, 0L, 100L, "2026-13-45")
        assertTrue(report.warnings.any { it.contains("date") })
    }
}
