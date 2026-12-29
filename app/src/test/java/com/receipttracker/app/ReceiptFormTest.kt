package com.receipttracker.app

import com.receipttracker.app.data.ReceiptExporter
import com.receipttracker.app.data.ReceiptRepository
import com.receipttracker.app.data.local.AppSettings
import com.receipttracker.app.data.local.ReceiptImageStorage
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.ondevice.describeDownloadFailure
import com.receipttracker.app.data.ondevice.missingEngineCacheSpace
import com.receipttracker.app.ui.screens.review.EditableLineItem
import com.receipttracker.app.ui.screens.review.ReceiptForm
import com.receipttracker.app.ui.screens.review.ReviewUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ReceiptFormTest {

    private val milk = EditableLineItem(name = "Milk", totalPriceText = "3,50", quantityText = "2")

    @Test
    fun blankTotalUsesTheSumOfTheItems() {
        val form = ReceiptForm(items = listOf(milk), taxText = "0.50")
        assertEquals(400L, form.reconciliation.receiptTotalCents)
        assertTrue(form.reconciliation.isBalanced)
        assertFalse(form.copy(totalText = "9").reconciliation.isBalanced)
    }

    @Test
    fun onlyCategoriesPickedByTheUserCountAsChosen() {
        assertFalse(milk.hasChosenCategory)
        assertTrue(milk.copy(category = GroceryCategory.BAKERY).hasChosenCategory)
        val read = milk.copy(category = GroceryCategory.DAIRY_EGGS, suggestedCategory = GroceryCategory.DAIRY_EGGS)
        assertFalse(read.hasChosenCategory)
        assertTrue(read.copy(category = GroceryCategory.OTHER).hasChosenCategory)
    }

    @Test
    fun unitPriceFollowsQuantityAndPrice() {
        assertEquals(175L, milk.unitPriceCents())
        assertNull(milk.copy(quantityText = "0").unitPriceCents())
    }

    @Test
    fun knowsWhetherThereIsAnythingToLose() {
        val untouched = ReviewUiState(form = ReceiptForm(purchaseDate = "2026-12-28"))
        assertFalse(untouched.hasUnsavedChanges)
        assertTrue(untouched.copy(form = untouched.form.copy(storeName = "Aldi")).hasUnsavedChanges)
        assertTrue(untouched.copy(imagePaths = listOf("p1.jpg")).hasUnsavedChanges)
        assertFalse(untouched.copy(imagePaths = listOf("p1.jpg"), savedReceiptId = 3L).hasUnsavedChanges)
    }

    @Test
    fun searchEscapesWildcardsAndMatchesVisibleCategoryNames() {
        assertEquals("%2\\% milk%", ReceiptRepository.likePattern("2% milk"))
        assertEquals("%a\\_b\\\\c%", ReceiptRepository.likePattern("a_b\\c"))
        assertEquals(listOf(GroceryCategory.DAIRY_EGGS), GroceryCategory.matching("Dairy & Eggs"))
        assertEquals(GroceryCategory.DAIRY_EGGS, GroceryCategory.fromWireName("dairy & eggs"))
        assertTrue(GroceryCategory.matching(" ").isEmpty())
        assertEquals(GroceryCategory.PRODUCE, GroceryCategory.fromWireName("FRUITS"))
        assertEquals(GroceryCategory.PRODUCE, GroceryCategory.fromWireName("Fresh fruit"))
        assertEquals(GroceryCategory.OTHER, GroceryCategory.fromWireName("Gift card"))
    }

    @Test
    fun longReceiptsKeepReadableWidth() {
        assertEquals(1f, ReceiptImageStorage.scaleFor(1000, 4000), 0f)
        assertEquals(0.5f, ReceiptImageStorage.scaleFor(2000, 8192), 0.001f)
        val scale = ReceiptImageStorage.scaleFor(4000, 4000)
        assertTrue(4000 * scale * 4000 * scale <= 8_010_000f)
    }

    @Test
    fun retiredGeminiModelsMoveToTheirReplacement() {
        assertEquals("gemini-3.8-flash", AppSettings.currentModelFor(null))
        assertEquals("gemini-3.8-flash", AppSettings.currentModelFor("gemini-2.5-flash"))
        assertEquals("gemini-3.5-flash-lite", AppSettings.currentModelFor("gemini-2.5-flash-lite"))
        assertEquals("gemini-3.5-flash-lite", AppSettings.currentModelFor("gemini-3.5-flash-lite"))
    }

    @Test
    fun droppedDownloadsAreExplainedInPlainWords() {
        val error = IOException("Software caused connection abort")
        assertTrue(describeDownloadFailure(error, hasProgress = true).contains("resume"))
        assertTrue(describeDownloadFailure(error, hasProgress = false).contains("internet connection"))
        assertTrue(describeDownloadFailure(IOException("write failed: ENOSPC"), true).contains("storage"))
    }

    @Test
    fun engineOnlyStartsWhenItsCacheFits() {
        val gb = 1024L * 1024 * 1024
        assertEquals(0L, missingEngineCacheSpace(gb, 2 * gb, null, 0L))
        assertTrue(missingEngineCacheSpace(gb, gb, null, 0L) > 0L)
        // A finished cache needs nothing more; one that Android purged has to be rebuilt.
        assertEquals(0L, missingEngineCacheSpace(gb, 0L, 900L, 900L))
        assertTrue(missingEngineCacheSpace(gb, 0L, 900L, 10L) > 0L)
    }

    @Test
    fun csvFileStartsWithByteOrderMarkForExcel() {
        assertTrue(ReceiptExporter.toCsvFile(ProductCatalog.EMPTY).startsWith("\uFEFFreceipt_id,"))
    }
}
