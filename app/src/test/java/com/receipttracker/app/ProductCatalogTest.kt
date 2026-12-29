package com.receipttracker.app

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ProductLabelEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.PackSize
import com.receipttracker.app.data.model.PriceMeasure
import com.receipttracker.app.data.model.PrintedLine
import com.receipttracker.app.data.model.ProductCatalog
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.data.model.StoreNames
import com.receipttracker.app.data.model.UnitPrice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductCatalogTest {
    private fun item(
        raw: String,
        name: String,
        cents: Long,
        category: GroceryCategory = GroceryCategory.OTHER,
        quantity: Double = 1.0,
        unit: String? = null
    ) = LineItemEntity(rawText = raw, name = name, totalPriceCents = cents, category = category.name, quantity = quantity, unit = unit)

    private fun receipt(
        store: String,
        vararg items: LineItemEntity,
        id: Long = 1,
        date: String = "2026-12-01",
        total: Long = items.sumOf { it.totalPriceCents }
    ) = ReceiptWithItems(ReceiptEntity(id = id, storeName = store, purchaseDate = date, currency = "AUD", totalCents = total), items.toList())

    @Test
    fun spellingsOfOneStoreAreJoined() {
        val stores = StoreNames(listOf("ALDI STORES", "ALDI", "Aldi Stores", "Spudshed", "Spudshed Fresh Food Market", "COLES", "Coles Mandurah"))
        assertEquals(setOf("ALDI"), listOf("ALDI STORES", "ALDI", "Aldi Stores").map(stores::displayOf).toSet())
        assertEquals("Spudshed", stores.displayOf("Spudshed Fresh Food Market"))
        assertEquals(stores.keyOf("COLES"), stores.keyOf("Coles Mandurah"))
        assertNotEquals(stores.keyOf("ALDI"), stores.keyOf("COLES"))
        // Words that many shops share do not join them.
        val markets = StoreNames(listOf("Fresh", "Fresh Fish Co", "The", "The Butcher"))
        assertNotEquals(markets.keyOf("Fresh"), markets.keyOf("Fresh Fish Co"))
        assertNotEquals(markets.keyOf("The"), markets.keyOf("The Butcher"))
    }

    @Test
    fun printedLinesLoseAmountsAndTillCodes() {
        assertEquals("365195" to "Tuna Slices 125g", PrintedLine.parse("365195 Tuna Slices 125g 2.59 A").let { it.code to it.text })
        assertEquals("BROWNES YGT POUCH BL", PrintedLine.parse("BROWNES YGT POUCH BL eac 0.99 Z").text)
        assertEquals("BROWNES YGT POUCH BL", PrintedLine.parse("BROWNES YGT POUCH BL \n 6 each@0.99").text)
        assertEquals("GRAPE GREEN SEEDLESS", PrintedLine.parse("GRAPE GREEN SEEDLESS NET 0.759kg@$11.99/kg 9.10 Z").text)
        assertEquals("APPLES ROYAL GALA", PrintedLine.parse("APPLES ROYAL GALA (K NET 0.630kg@$4.99/kg 3.14 Z").text)
        val weighed = PrintedLine.parse("TOMATO LOOSE (KG) \n NET 0.205kg@$4.99/kg")
        assertEquals("TOMATO LOOSE", weighed.text)
        assertEquals(499L, weighed.weighed?.unitPriceCents)
    }

    @Test
    fun packSizesAreReadAndRemovedFromNames() {
        assertEquals("250 g", PackSize.parse("Chs GranaPdno 250g")?.label)
        assertEquals("300 g", PackSize.parse("ChseeeFrLOvale30Og")?.label)
        assertEquals("6 x 250 ml", PackSize.parse("AppleJuice6x250ml")?.label)
        assertEquals("1.5 kg", PackSize.parse("Pot Spudlite 1.5kg")?.label)
        assertEquals("32 pack", PackSize.parse("Toilet Paper 32pk")?.label)
        assertEquals(12.0, PackSize.parse("UHT Milk 12x1L Carton")!!.total, 0.001)
        assertEquals(0.454, PackSize.parse("Medjool Dates 454g")!!.total, 0.001)
        assertNull(PackSize.parse("Lindt 70% Dark"))
        assertEquals("Cheese Grana Padano", PackSize.removeFrom("Cheese Grana Padano 250g"))
        assertEquals("Roti Bread 8 Pack", PackSize.removeFrom("Roti Bread 8 Pack 640g"))
    }

    @Test
    fun articleNumbersJoinReadingsAndTheClearOneNamesThem() {
        val catalog = ProductCatalog.build(
            listOf(
                receipt("ALDI", item("335302 Chs GranaPdno 250g 7.49 A", "Cheese Grana Padano 250g", 749, GroceryCategory.DAIRY_EGGS)),
                // Read badly: the items do not add up to the total.
                receipt("Aldi Stores", item("335302 Chs GranaPdno 250g", "Chs GranaPdno", 749, GroceryCategory.BAKERY), id = 2, total = 9999)
            )
        )
        val product = catalog.products.single()
        assertEquals("Cheese Grana Padano", product.name)
        assertEquals(ProductKind.CHEESE, product.kind)
        assertEquals(2, product.purchases.size)
        assertEquals(listOf(true, false), product.purchases.map { it.isReliable })
        assertTrue(catalog.receipts.all { it.items.single().category == "DAIRY_EGGS" })
    }

    @Test
    fun oneArticleNumberInTwoSizesIsTwoProducts() {
        val catalog = ProductCatalog.build(
            listOf(
                receipt(
                    "ALDI",
                    item("403497 YogurtPouch110g 1.09 A", "Yogurt Pouch", 109),
                    item("403497 YogurtPouch140g 1.99 A", "Yogurt Pouch 140g", 199),
                    // Another number for the same text and size: a different flavour of the same thing.
                    item("518417 YogurtPouch140g 1.99 A", "Yogurt Pouch 140g", 199)
                )
            )
        )
        assertEquals(listOf(1, 2), catalog.products.map { it.purchases.size }.sorted())
    }

    @Test
    fun truncatedTextsJoinButDifferentFlavoursDoNot() {
        val catalog = ProductCatalog.build(
            listOf(
                receipt(
                    "Spudshed",
                    item("MAINLAND BLOCK CHEES eac", "Mainland Block Cheese", 899),
                    item("MAINLAND BLOCK CHEESE eac", "Mainland Block Cheese", 899),
                    item("BROWNES YGT POUCH BL eac", "Brownes Yogurt Pouch", 99),
                    item("BROWNES YGT POUCH VA eac", "Brownes Yogurt Pouch", 99)
                )
            )
        )
        assertEquals(3, catalog.products.size)
    }

    @Test
    fun typedItemsJoinThePrintedOneWithTheSameName() {
        val catalog = ProductCatalog.build(
            listOf(
                receipt("Spudshed", item("FENNEL (EA) each 2.99 Z", "Fennel", 299)),
                receipt("Spudshed", item("", "fennel", 250), id = 2)
            )
        )
        assertEquals(2, catalog.products.single().purchases.size)
    }

    @Test
    fun tillPrefixesAreNotPartOfTheName() {
        val catalog = ProductCatalog.build(
            listOf(
                receipt(
                    "ALDI",
                    item("536553 BR: Fusilli 500g 2.69 A", "BR: Fusilli 500g", 269, GroceryCategory.PANTRY_STAPLES),
                    item("536554 Tea 3.00 A", "Special: Tea", 300, GroceryCategory.BEVERAGES)
                )
            )
        )
        assertEquals(setOf("Fusilli", "Special: Tea"), catalog.products.map { it.name }.toSet())
    }

    @Test
    fun wordingSettlesContradictingCategories() {
        fun label(name: String, vararg scanned: GroceryCategory) = ProductKind.classify(name, scanned.toList()).let { it.category to it.kind }
        assertEquals(
            GroceryCategory.DAIRY_EGGS to ProductKind.YOGURT,
            label("Yakult Light", GroceryCategory.BEVERAGES)
        )
        // The last word is the thing itself.
        assertEquals(GroceryCategory.SNACKS_SWEETS to ProductKind.BISCUITS, label("Butter Biscuits"))
        assertEquals(GroceryCategory.BEVERAGES to ProductKind.JUICE, label("Apple Juice"))
        assertEquals(GroceryCategory.FROZEN to ProductKind.DUMPLINGS, label("Cocktail Spring Rolls"))
        // A trusted category is not overruled by an ingredient or flavour.
        assertEquals(GroceryCategory.SNACKS_SWEETS to ProductKind.CRISPS, label("Vegie Rings", GroceryCategory.SNACKS_SWEETS))
        assertEquals(GroceryCategory.PANTRY_STAPLES to ProductKind.SPICES, label("Rosemary", GroceryCategory.PANTRY_STAPLES))
        assertEquals(GroceryCategory.PRODUCE to ProductKind.FRESH_HERBS, label("Rosemary", GroceryCategory.PRODUCE))
        assertEquals(GroceryCategory.HOME_LEISURE to ProductKind.HOMEWARE, label("Dinner Plate", GroceryCategory.HOUSEHOLD))
        assertEquals(GroceryCategory.HOUSEHOLD to ProductKind.CLEANING, label("Glass Cleaner", GroceryCategory.HOUSEHOLD))
        assertEquals(GroceryCategory.OTHER to null, label("Gift Card", GroceryCategory.OTHER))
        assertEquals(GroceryCategory.MEAT_SEAFOOD to null, label("Mystery Cut", GroceryCategory.MEAT_SEAFOOD))
    }

    @Test
    fun readersNeverSeeTheCategoryTheyCannotChoose() {
        assertFalse(GroceryCategory.HOME_LEISURE in GroceryCategory.readerChoices)
        assertEquals(12, GroceryCategory.readerChoices.size)
    }

    @Test
    fun pricesAreComparedByWeightVolumeOrPiece() {
        val catalog = ProductCatalog.build(
            listOf(
                receipt(
                    "Spudshed",
                    item("H/FRESH UHT MILK FUL \n 3 ctn 12@19.08 57.24 Z", "Harvey Fresh UHT Milk 12x1L Carton", 5724, quantity = 3.0),
                    item("BANANA (KG) \n NET 1.380kg@$2.99/kg 4.13 Z", "Bananas", 413, quantity = 1.38, unit = "kg"),
                    // "kg" here is the size of the bag, not a weighing.
                    item("CARROTS PP 1KG (EA) each 0.99 Z", "Carrots 1kg", 99, unit = "kg")
                )
            )
        )
        fun purchase(name: String) = catalog.products.single { it.name.contains(name) }.purchases.single()
        assertEquals(UnitPrice(1908, PriceMeasure.EACH), purchase("Milk").price)
        assertEquals(UnitPrice(159, PriceMeasure.LITRE), purchase("Milk").comparablePrice)
        assertEquals(UnitPrice(299, PriceMeasure.KILOGRAM), purchase("Bananas").price)
        assertEquals(UnitPrice(99, PriceMeasure.EACH), purchase("Carrots").price)
        assertEquals(1.0, purchase("Carrots").pieces!!, 0.0)
    }

    @Test
    fun varietiesDecideWhatIsComparedNotTheWholeType() {
        fun compared(name: String, category: GroceryCategory) =
            ProductKind.comparisonName(name, ProductKind.classify(name, listOf(category)))
        fun dairy(name: String) = compared(name, GroceryCategory.DAIRY_EGGS)
        fun meat(name: String) = compared(name, GroceryCategory.MEAT_SEAFOOD)

        assertEquals("Grana Padano", dairy("Cheese Grana Padano"))
        assertEquals("Grana Padano", dairy("Zanetti Padano Wedge"))
        assertEquals("Cheddar", dairy("Bega Tasty Cheese Slices"))
        assertEquals("Cheddar", dairy("Coon Tasty Block"))
        assertEquals("Cheddar", dairy("Mainland Vintage Cheddar"))
        assertEquals("Feta", dairy("South Cape Fetta Greek Style"))
        assertEquals("Cream cheese", dairy("Cream Cheese Spread"))
        assertEquals("Greek yogurt", dairy("Jalna Greek Yoghurt"))
        assertEquals("Butter", dairy("Salted Butter"))
        assertEquals("Margarine", dairy("Flora Margarine"))
        // Nothing says which cheese this is, so it is not compared with any.
        assertNull(dairy("Mainland Block Cheese"))
        assertEquals("Chicken breast", meat("Lilydale Chicken Breast"))
        assertNull(meat("Turkey Breast"))
        assertEquals("Beef mince", meat("Beef Lean Mince"))
        assertEquals("Scotch fillet", meat("Scotch Fillet"))
        assertEquals("Pork mince", meat("Pork Mince"))
        assertEquals("Chicken mince", meat("Chicken Mince"))
        assertEquals("Smoked salmon", meat("Tassal Smoked Salmon"))
        assertEquals("Lebanese bread", compared("Al Arz Lebanese Wholemeal Bread", GroceryCategory.BAKERY))
        assertEquals("Wholemeal bread", compared("Wholemeal Sliced Bread", GroceryCategory.BAKERY))
    }

    @Test
    fun aPackSizeFromTheUserFillsWhatTheReceiptDoesNotPrint() {
        val receipts = listOf(receipt("Spudshed", item("COON TASTY eac 9.00 Z", "Tasty Cheese", 900, GroceryCategory.DAIRY_EGGS)))
        val plain = ProductCatalog.build(receipts).products.single()
        assertTrue(plain.needsSize)
        assertEquals(PriceMeasure.EACH, plain.purchases.single().comparablePrice.measure)
        val sized = ProductCatalog.build(receipts, listOf(ProductLabelEntity(plain.key, packSize = "500 g"))).products.single()
        assertEquals("500 g", sized.size?.label)
        assertEquals(UnitPrice(1800, PriceMeasure.KILOGRAM), sized.purchases.single().comparablePrice)
        assertEquals(UnitPrice(900, PriceMeasure.EACH), sized.purchases.single().price)
        assertFalse(sized.needsSize)
        assertTrue(sized.hasCorrections)
    }

    @Test
    fun aPackSizeOnlyCountsForTheShopItWasEnteredFor() {
        val receipts = listOf(
            receipt("ALDI", item("1234 Cheddar 250g 4.00 A", "Cheddar 250g", 400, GroceryCategory.DAIRY_EGGS)),
            receipt("Spudshed", item("CHEDDAR BLOCK eac", "Cheddar Block", 1200, GroceryCategory.DAIRY_EGGS), id = 2)
        )
        val (aldi, spudshed) = ProductCatalog.build(receipts).products
        val linked = ProductCatalog.build(
            receipts, listOf(ProductLabelEntity(spudshed.key, sameAs = aldi.key, packSize = "1 kg"))
        ).products.single()
        assertEquals(setOf(1600L, 1200L), linked.purchases.map { it.comparablePrice.cents }.toSet())
    }

    @Test
    fun correctionsWinAndCoverNewReceipts() {
        val first = receipt("ALDI", item("401934 ChseeeFrLOvale 300g 6.99 A", "ChseeeFrLOvale", 699, GroceryCategory.BAKERY))
        val key = ProductCatalog.build(listOf(first)).products.single().key
        val labels = listOf(ProductLabelEntity(key, name = "Fromage L'Ovale", category = "DAIRY_EGGS", kind = "CHEESE"))
        val later = receipt("ALDI STORES", item("401934 ChseFrLOvale 300g 7.49 A", "Chse Fr", 749, GroceryCategory.OTHER), id = 2)
        val product = ProductCatalog.build(listOf(first, later), labels).products.single()
        assertEquals("Fromage L'Ovale", product.name)
        assertEquals(GroceryCategory.DAIRY_EGGS, product.category)
        assertEquals(ProductKind.CHEESE, product.kind)
        assertEquals(2, product.purchases.size)
        assertTrue(product.hasCorrections)
    }

    @Test
    fun linkedProductsBecomeOneAndUnknownLinksAreIgnored() {
        val receipts = listOf(
            receipt("ALDI", item("399267 Butter Salted 500g 6.99 A", "Salted Butter 500g", 699)),
            receipt("Coles", item("COLES BUTTER 500GRAM 7.20", "Coles Salted Butter 500g", 720), id = 2)
        )
        val (aldi, coles) = ProductCatalog.build(receipts).products
        val linked = ProductCatalog.build(receipts, listOf(ProductLabelEntity(aldi.key, sameAs = coles.key))).products.single()
        assertEquals(listOf("ALDI", "Coles"), linked.storeNames.sorted())
        assertTrue(linked.isLinked)
        assertEquals(2, ProductCatalog.build(receipts, listOf(ProductLabelEntity(aldi.key, sameAs = "gone"))).products.size)
    }

    @Test
    fun searchFindsLabelsThatAreNotPrinted() {
        val catalog = ProductCatalog.build(
            listOf(receipt("ALDI", item("335302 Chs GranaPdno 250g", "Chs GranaPdno", 749), id = 5), receipt("ALDI", id = 6))
        )
        assertEquals(setOf(5L), catalog.receiptsWithLabel("cheese"))
        assertTrue(catalog.receiptsWithLabel("bakery").isEmpty())
    }
}
