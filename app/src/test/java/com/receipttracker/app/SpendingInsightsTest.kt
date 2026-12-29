package com.receipttracker.app

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.InsightPeriod
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.model.ReceiptCheck
import com.receipttracker.app.data.model.SpendingInsightsCalculator
import com.receipttracker.app.ui.screens.receipts.ReceiptsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SpendingInsightsTest {
    private val today = LocalDate.of(2026, 12, 28)

    private fun receipt(
        date: String,
        cents: Long,
        currency: String = "USD",
        store: String = "Aldi",
        category: GroceryCategory = GroceryCategory.PRODUCE
    ) = ReceiptWithItems(
        ReceiptEntity(storeName = store, purchaseDate = date, currency = currency, totalCents = cents),
        listOf(LineItemEntity(name = "x ${category.ordinal}", totalPriceCents = cents, category = category.name))
    )

    private fun insights(
        receipts: List<ReceiptWithItems>,
        period: InsightPeriod = InsightPeriod.THIS_MONTH,
        currency: String = "USD"
    ) = SpendingInsightsCalculator.calculate(ProductCatalog.build(receipts), period, currency, today)

    @Test
    fun neverAddsDifferentCurrenciesTogether() {
        val receipts = listOf(receipt("2026-12-01", 1000), receipt("2026-12-02", 9900, "EUR"))
        assertEquals(1000L, insights(receipts).totalSpendCents)
        assertEquals(9900L, insights(receipts, currency = "EUR").totalSpendCents)
        assertEquals(1000L, insights(receipts).months.last().totalCents)
    }

    @Test
    fun fallsBackToACurrencyThatHasReceipts() {
        val result = insights(listOf(receipt("2026-12-02", 9900, "EUR")))
        assertEquals("EUR", result.currency)
        assertEquals(9900L, result.totalSpendCents)
    }

    @Test
    fun trendKeepsEmptyMonthsAndIgnoresUnreadableDates() {
        val months = insights(
            listOf(receipt("2026-09-10", 500), receipt("2026-12-10", 700), receipt("12/10/2026", 999))
        ).months
        assertEquals(listOf(7, 8, 9, 10, 11, 12), months.map { it.month.monthValue })
        assertEquals(listOf(0L, 0L, 500L, 0L, 0L, 700L), months.map { it.totalCents })
    }

    @Test
    fun comparesWithTheSamePointLastMonth() {
        val receipts = listOf(receipt("2026-12-05", 3000), receipt("2026-11-05", 2000), receipt("2026-11-30", 8000))
        assertEquals(2000L, insights(receipts).previousSpendCents)
        assertNull(insights(receipts, InsightPeriod.ALL_TIME).previousSpendCents)
    }

    @Test
    fun groupsStoresAndCategories() {
        val result = insights(
            listOf(
                receipt("2026-12-01", 100, store = "Lidl", category = GroceryCategory.BAKERY),
                receipt("2026-12-02", 300, store = "LIDL "),
                receipt("2026-12-03", 250)
            )
        )
        assertEquals(listOf("Lidl" to 400L, "Aldi" to 250L), result.stores.map { it.storeName to it.totalCents })
        assertEquals(GroceryCategory.PRODUCE, result.categories.first().category)
        assertEquals(216L, result.averageBasketCents)
    }

    private fun purchase(id: Long, date: String, raw: String, name: String, cents: Long, store: String = "Spudshed", total: Long = cents, quantity: Double = 1.0) =
        ReceiptWithItems(
            ReceiptEntity(id = id, storeName = store, purchaseDate = date, currency = "USD", totalCents = total),
            listOf(LineItemEntity(rawText = raw, name = name, quantity = quantity, totalPriceCents = cents, category = "PRODUCE"))
        )

    @Test
    fun anEmptyReceiptDoesNotHideTheOtherCurrencies() {
        val result = insights(listOf(receipt("2026-12-28", 0), receipt("2026-12-02", 9900, "AUD")))
        assertEquals("AUD", result.currency)
        assertEquals(listOf("AUD"), result.availableCurrencies)
    }

    @Test
    fun startsWithTheCurrencyUsedMostUntilAnotherIsChosen() {
        val receipts = listOf(receipt("2026-12-01", 1000), receipt("2026-12-02", 2000, "AUD"), receipt("2026-12-03", 3000, "AUD"))
        assertEquals("AUD", insights(receipts, currency = "USD").currency)
        val chosen = SpendingInsightsCalculator.calculate(
            ProductCatalog.build(receipts), InsightPeriod.THIS_MONTH, "AUD", today, chosenCurrency = "USD"
        )
        assertEquals("USD" to 1000L, chosen.currency to chosen.totalSpendCents)
    }

    @Test
    fun priceChangesCompareTheSameItemInTheSameStore() {
        val receipts = listOf(
            purchase(1, "2026-11-18", "BANANA (KG) NET 1.315kg@$3.99/kg 5.25 Z", "Bananas", 525),
            purchase(2, "2026-11-21", "BANANA (KG) \n NET 1.690kg@$3.99/kg", "Bananas", 674),
            purchase(3, "2026-12-01", "BANANA (KG) \n NET 1.380kg@$2.99/kg 4.13 Z", "Bananas", 413),
            // Dearer elsewhere is a comparison, not a price change.
            purchase(4, "2026-12-10", "BANANA NET 1.000kg@$4.50/kg", "Bananas", 450, store = "Coles")
        )
        val change = insights(receipts).priceChanges.single()
        assertEquals(399L to 299L, change.before.cents to change.now.cents)
        assertEquals("2026-12-01", change.since.toString())
        val comparison = insights(receipts).storeComparisons.single()
        assertEquals("Bananas", comparison.name)
        assertEquals(listOf("Spudshed", "Coles"), comparison.prices.map { it.storeName })
    }

    @Test
    fun priceChangesDoNotDependOnThePeriodButOldOnesAreLeftOut() {
        val lastMonth = listOf(purchase(1, "2026-10-01", "PLUM", "Plums", 700), purchase(2, "2026-11-08", "PLUM", "Plums", 900))
        assertEquals("2026-11-08", insights(lastMonth).priceChanges.single().since.toString())
        val lastYear = listOf(purchase(1, "2025-10-01", "PLUM", "Plums", 700), purchase(2, "2025-11-08", "PLUM", "Plums", 900))
        assertTrue(insights(lastYear, InsightPeriod.ALL_TIME).priceChanges.isEmpty())
    }

    private fun cheese(id: Long, store: String, raw: String, name: String, cents: Long) = ReceiptWithItems(
        ReceiptEntity(id = id, storeName = store, purchaseDate = "2026-12-0$id", currency = "USD", totalCents = cents),
        listOf(LineItemEntity(rawText = raw, name = name, totalPriceCents = cents, category = "DAIRY_EGGS"))
    )

    @Test
    fun cheeseIsComparedByVarietyAndPerKilogram() {
        val result = insights(
            listOf(
                cheese(1, "ALDI", "335302 Chs GranaPdno 250g 7.49 A", "Cheese Grana Padano 250g", 749),
                // Cheaper per pack, dearer per kilogram.
                cheese(2, "Coles", "ZANETTI PADANO 150GRAM 6.00", "Zanetti Grana Padano 150g", 600),
                cheese(3, "Spudshed", "DELI PADANO NET 0.300kg@$25.00/kg 7.50 Z", "Deli Grana Padano", 750),
                cheese(4, "Coles", "BEGA TASTY 500GRAM 7.00", "Bega Tasty Cheese 500g", 700)
            )
        )
        val comparison = result.storeComparisons.single()
        assertEquals("Grana Padano", comparison.name)
        assertEquals(
            listOf("Spudshed" to 2500L, "ALDI" to 2996L, "Coles" to 4000L),
            comparison.prices.map { it.storeName to it.price.cents }
        )
        assertTrue(result.needingSize.isEmpty())
    }

    @Test
    fun aMissingPackSizeIsAskedForInsteadOfGuessed() {
        val result = insights(
            listOf(
                cheese(1, "ALDI", "1234 Cheddar 500g 6.00 A", "Cheddar 500g", 600),
                cheese(2, "Spudshed", "MAINLAND CHEDDAR eac 9.00 Z", "Mainland Cheddar", 900),
                // Bought in one shop only, so its size would not help.
                cheese(3, "Spudshed", "SOUTH CAPE FETTA eac 5.99 Z", "South Cape Fetta", 599)
            )
        )
        assertTrue(result.storeComparisons.isEmpty())
        assertEquals(listOf("Mainland Cheddar"), result.needingSize.map { it.name })
    }

    @Test
    fun misreadReceiptsAndRoundingAreNotPriceChanges() {
        val misread = listOf(
            purchase(1, "2026-12-01", "365195 Tuna Slices 125g 2.59 A", "Tuna", 259),
            purchase(2, "2026-12-20", "365195 Tuna Slices 125g", "Tuna", 259, quantity = 3.0, total = 7033)
        )
        assertTrue(insights(misread).priceChanges.isEmpty())
        val check = insights(misread).checks.single()
        assertTrue(check is ReceiptCheck.DoesNotAddUp && check.receiptId == 2L)
        val rounding = listOf(purchase(1, "2026-12-01", "PLUM", "Plums", 700), purchase(2, "2026-12-08", "PLUM", "Plums", 699))
        assertTrue(insights(rounding).priceChanges.isEmpty())
    }

    @Test
    fun theSameReceiptTwiceIsReportedUntilDismissed() {
        val receipts = listOf(
            purchase(1, "2026-12-01", "PLUM", "Plums", 700, store = "ALDI"),
            purchase(2, "2026-12-01", "PLUM", "Plums", 700, store = "ALDI STORES"),
            purchase(3, "2026-12-02", "PLUM", "Plums", 700, store = "ALDI")
        )
        val check = insights(receipts).checks.single() as ReceiptCheck.Duplicate
        assertEquals(2, check.copies)
        val after = SpendingInsightsCalculator.calculate(
            ProductCatalog.build(receipts), InsightPeriod.THIS_MONTH, "USD", today, setOf(check.key)
        )
        assertTrue(after.checks.isEmpty())
    }

    @Test
    fun forecastAddsTheUsualPaceForTheDaysLeft() {
        // 30 days of history at 10.00 a day; 3 days are left after December 28.
        val receipts = listOf(receipt("2026-11-29", 10000), receipt("2026-12-05", 20000))
        assertEquals(20000L + 3000L, insights(receipts).monthForecastCents)
        assertNull(insights(receipts, InsightPeriod.LAST_30_DAYS).monthForecastCents)
        assertNull(insights(listOf(receipt("2026-12-20", 10000))).monthForecastCents)
    }

    @Test
    fun changesIncludeCategoriesThatDisappeared() {
        val changes = insights(
            listOf(
                receipt("2026-12-05", 3000, category = GroceryCategory.BAKERY),
                receipt("2026-11-05", 5000, category = GroceryCategory.HOUSEHOLD)
            )
        ).categoryChanges
        assertEquals(listOf(GroceryCategory.HOUSEHOLD to -5000L, GroceryCategory.BAKERY to 3000L), changes.map { it.category to it.changeCents })
        assertTrue(insights(listOf(receipt("2026-12-05", 3000))).categoryChanges.isEmpty())
    }

    @Test
    fun listSectionsAreNewestFirstWithOneTotalPerCurrency() {
        val sections = ReceiptsViewModel.groupByMonth(
            listOf(
                receipt("2026-11-05", 200),
                receipt("2026-12-05", 100),
                receipt("2026-12-06", 900, "EUR"),
                receipt("2026-12-07", 0, "AUD"),
                receipt("garbage", 1)
            )
        )
        assertEquals(listOf("undated", "2026-12", "2026-11"), sections.map { it.key })
        assertEquals(listOf("EUR" to 900L, "USD" to 100L), sections[1].totals)
    }
}
