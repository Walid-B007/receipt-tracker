package com.receipttracker.app

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.BuyingRhythm
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.NeedState
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.data.model.TrackedItems
import com.receipttracker.app.ui.components.chartOrder
import com.receipttracker.app.ui.components.picture
import com.receipttracker.app.ui.components.pictureOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrackedItemsTest {
    private val today = LocalDate.of(2026, 12, 28)

    private fun rhythm(vararg daysAgo: Long) = TrackedItems.rhythm(daysAgo.map { today.minusDays(it) }, today)

    @Test
    fun theUsualGapDecidesWhatIsNeeded() {
        assertEquals(BuyingRhythm(7, NeedState.LIKELY_NEEDED), rhythm(21, 14, 7))
        assertEquals(BuyingRhythm(7, NeedState.DUE_SOON), rhythm(19, 12, 5))
        assertEquals(BuyingRhythm(7, NeedState.BOUGHT_RECENTLY), rhythm(15, 8, 1))
        // One long holiday does not change the rhythm.
        assertEquals(BuyingRhythm(7, NeedState.BOUGHT_RECENTLY), rhythm(66, 59, 16, 9, 2))
        // Between two gaps, rounded.
        assertEquals(9, rhythm(20, 12, 2)?.everyDays)
    }

    @Test
    fun noGuessWithoutEnoughPurchasesOrOnceItIsGivenUp() {
        assertNull(rhythm())
        assertNull(rhythm(14, 7))
        // Two receipts of one day are one visit.
        assertNull(rhythm(14, 7, 7))
        assertEquals(NeedState.LIKELY_NEEDED, rhythm(35, 28, 21)?.state)
        assertNull(rhythm(36, 29, 22))
        // A misread date in the future is no purchase.
        assertNull(rhythm(14, 7, -30))
    }

    private fun bought(id: Long, daysAgo: Long, name: String, cents: Long, currency: String = "USD") = ReceiptWithItems(
        ReceiptEntity(id = id, storeName = "Aldi", purchaseDate = today.minusDays(daysAgo).toString(), currency = currency, totalCents = cents),
        listOf(LineItemEntity(rawText = name, name = name, totalPriceCents = cents, category = "DAIRY_EGGS"))
    )

    @Test
    fun whatIsNeededComesFirstThenWhatIsBoughtOften() {
        val receipts = listOf(
            bought(1, 21, "Milk", 200), bought(2, 14, "Milk", 200), bought(3, 7, "Milk", 210),
            bought(4, 9, "Butter", 500), bought(5, 6, "Butter", 500), bought(6, 3, "Butter", 500), bought(7, 0, "Butter", 500),
            bought(8, 2, "Cheddar", 700),
            bought(9, 2, "Yogurt", 300, currency = "EUR")
        )
        val items = TrackedItems.of(ProductCatalog.build(receipts), "USD", today)
        assertEquals(listOf("Milk", "Butter", "Cheddar"), items.map { it.product.name })
        assertEquals(listOf(NeedState.LIKELY_NEEDED, NeedState.BOUGHT_RECENTLY, null), items.map { it.rhythm?.state })
        assertEquals(210L, items.first().last.price.cents)
        assertEquals(listOf(3, 4, 1), items.map { it.timesBought })
    }

    @Test
    fun picturesFitTheItem() {
        fun produce(name: String, kind: ProductKind) = pictureOf(name, kind, GroceryCategory.PRODUCE)
        assertEquals(R.drawable.pic_pineapple, produce("Pineapple", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_apple, produce("Pink Lady Apples", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_pear, produce("Pears", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_peach, produce("Peaches", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_watermelon, produce("Watermelon", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_sweet_potato, produce("Sweet potatoes", ProductKind.VEGETABLES))
        assertEquals(R.drawable.pic_eggplant, produce("Eggplant", ProductKind.VEGETABLES))
        assertEquals(R.drawable.pic_capsicum, produce("Red capsicums", ProductKind.VEGETABLES))
        // Nothing better is known than the category.
        assertEquals(GroceryCategory.BAKERY.picture, pictureOf("Thing", null, GroceryCategory.BAKERY))
    }

    @Test
    fun everyCategoryIsInTheChartOnce() {
        assertEquals(GroceryCategory.entries.toSet(), chartOrder.toSet())
        assertEquals(GroceryCategory.entries.size, chartOrder.size)
        assertNotEquals(GroceryCategory.DAIRY_EGGS.picture, GroceryCategory.BAKERY.picture)
        assertTrue(chartOrder.first() == GroceryCategory.DAIRY_EGGS)
    }
}
