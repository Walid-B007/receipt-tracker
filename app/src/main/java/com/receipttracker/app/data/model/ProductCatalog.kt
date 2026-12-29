package com.receipttracker.app.data.model

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ProductLabelEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import java.time.LocalDate
import kotlin.math.roundToLong

data class UnitPrice(val cents: Long, val measure: PriceMeasure)

/** One receipt line, seen as buying a product. */
data class Purchase(
    val receiptId: Long,
    val date: LocalDate?,
    val storeKey: String,
    val storeName: String,
    val currency: String,
    /** Pieces, or null when sold by weight. */
    val pieces: Double?,
    val weight: Double?,
    val totalCents: Long,
    /** The price as the shop states it: per kilogram when weighed, otherwise for one. */
    val price: UnitPrice,
    /** The price per kilogram, litre or piece where the size is known, to compare different packs. */
    val comparablePrice: UnitPrice,
    /** False on receipts that do not add up: there a line may be misread, doubled or missing. */
    val isReliable: Boolean
)

data class Product(
    /** Stays the same between launches; used in navigation and in saved labels. */
    val key: String,
    val keys: Set<String>,
    val name: String,
    val category: GroceryCategory,
    val kind: ProductKind?,
    /** Shared with other brands and shops, e.g. "Avocados"; null when comparing makes no sense. */
    val comparisonName: String?,
    val size: PackSize?,
    /** Oldest first. */
    val purchases: List<Purchase>,
    val hasCorrections: Boolean,
    val isLinked: Boolean
) {
    /** Sold in packs of which neither the receipts nor the user tell the contents. */
    val needsSize: Boolean get() = category != GroceryCategory.PRODUCE && size == null && purchases.any { it.weight == null }

    val storeNames: List<String> get() = purchases.map { it.storeName }.distinct()
}

/**
 * Turns receipts into products. Nothing is stored here: labels are worked out from the scanned text
 * every time, so better rules also improve old receipts, and the scans themselves never change.
 *
 * Lines are the same product when the same shop prints the same article number or the same text.
 * Products of different shops are only joined by the user; see [Product.comparisonName] for comparing.
 */
class ProductCatalog private constructor(
    /** All receipts, with the category of each item replaced by its label. */
    val receipts: List<ReceiptWithItems>,
    val products: List<Product>,
    private val stores: StoreNames,
    private val productByKey: Map<String, Product>
) {
    fun product(key: String): Product? = productByKey[key]

    fun storeName(receipt: ReceiptWithItems): String = stores.displayOf(receipt.receipt.storeName)

    fun storeKey(receipt: ReceiptWithItems): String = stores.keyOf(receipt.receipt.storeName)

    fun productFor(storeName: String, item: LineItemEntity): Product? =
        LineKeys.of(stores.keyOf(storeName), item).all.firstNotNullOfOrNull { productByKey[it] }

    /** Receipts with a product whose name, kind or category contains [query]. */
    fun receiptsWithLabel(query: String): Set<Long> = products
        .filter { product ->
            listOfNotNull(product.name, product.kind?.displayName, product.category.displayName)
                .any { it.contains(query, ignoreCase = true) }
        }
        .flatMapTo(mutableSetOf()) { product -> product.purchases.map { it.receiptId } }

    /** Labels a receipt that may be newer than this catalog. */
    fun label(receipt: ReceiptWithItems): ReceiptWithItems =
        receipt.copy(items = receipt.items.map { it.copy(category = categoryFor(receipt.receipt.storeName, it).name) })

    fun categoryFor(storeName: String, item: LineItemEntity): GroceryCategory =
        productFor(storeName, item)?.category
            ?: ProductKind.classify(item.name, listOf(GroceryCategory.fromWireName(item.category))).category

    fun keyFor(storeName: String, item: LineItemEntity): String =
        productFor(storeName, item)?.key ?: LineKeys.of(stores.keyOf(storeName), item).all.first()

    companion object {
        val EMPTY = build(emptyList(), emptyList())

        fun build(receipts: List<ReceiptWithItems>, labels: List<ProductLabelEntity> = emptyList()): ProductCatalog {
            val stores = StoreNames(receipts.map { it.receipt.storeName })
            val linesByReceipt = receipts.map { entry ->
                val reliable = isReliable(entry)
                val store = stores.keyOf(entry.receipt.storeName)
                entry.items.map { Line(entry, it, LineKeys.of(store, it), reliable) }
            }
            val lines = linesByReceipt.flatten()

            val groups = KeyGroups()
            lines.forEach { groups.join(it.keys.all) }
            joinCodesWithoutSize(lines, groups)
            joinCutOffTexts(lines, groups)
            joinTypedNames(lines, groups)
            val knownKeys = lines.flatMapTo(mutableSetOf()) { it.keys.all }
            labels.forEach { label ->
                if (label.sameAs != null && label.sameAs in knownKeys && label.productKey in knownKeys) {
                    groups.join(listOf(label.productKey, label.sameAs))
                }
            }

            val labelsByGroup = labels.filter { it.productKey in knownKeys }.groupBy { groups.root(it.productKey) }
            val products = lines.groupBy { groups.root(it.keys.all.first()) }.map { (root, group) ->
                product(group, labelsByGroup[root].orEmpty().sortedByDescending { it.updatedAtEpochMs }, stores)
            }
            val productByKey = products.flatMap { product -> product.keys.map { it to product } }.toMap()

            return ProductCatalog(
                receipts = receipts.zip(linesByReceipt) { entry, itsLines ->
                    entry.copy(items = itsLines.map { line ->
                        line.item.copy(category = productByKey.getValue(line.keys.all.first()).category.name)
                    })
                },
                products = products,
                stores = stores,
                productByKey = productByKey
            )
        }

        fun reconcile(entry: ReceiptWithItems): ReconciliationReport = ReceiptReconciler.reconcile(
            itemsTotalCents = entry.items.map { it.totalPriceCents },
            discountsCents = entry.receipt.discountsCents,
            taxCents = entry.receipt.taxCents,
            receiptTotalCents = entry.receipt.totalCents,
            purchaseDate = entry.receipt.purchaseDate,
            currencyCode = entry.receipt.currency
        )

        private fun isReliable(entry: ReceiptWithItems) = reconcile(entry).isBalanced

        private fun product(lines: List<Line>, labels: List<ProductLabelEntity>, stores: StoreNames): Product {
            val keys = lines.flatMapTo(sortedSetOf<String>()) { it.keys.all }
            // A size from the user counts for the lines it was entered for: a linked product may come in another pack.
            val chosenSizes = labels.mapNotNull { label ->
                label.packSize?.let(PackSize::parse)?.let { label.productKey to it }
            }.toMap()
            fun sizeOf(line: Line) = line.keys.all.firstNotNullOfOrNull { chosenSizes[it] } ?: line.keys.size
            val size = mostCommon(lines.mapNotNull(::sizeOf))
            val automaticName = bestName(lines)
            val name = labels.firstNotNullOfOrNull { it.name } ?: automaticName

            val chosenCategory = labels.firstNotNullOfOrNull { it.category }?.let(GroceryCategory::fromWireName)
            val chosenKind = labels.firstNotNullOfOrNull { ProductKind.fromStored(it.kind) }
                ?.takeIf { chosenCategory == null || it.category == chosenCategory }
            val automatic = ProductKind.classify(name, chosenCategory?.let(::listOf) ?: scannedCategories(lines))
            val label = when {
                chosenKind != null -> automatic.takeIf { it.kind == chosenKind } ?: ProductKind.Label(chosenKind.category, chosenKind)
                chosenCategory != null -> automatic.takeIf { it.category == chosenCategory } ?: ProductKind.Label(chosenCategory, null)
                else -> automatic
            }

            return Product(
                key = keys.first(),
                keys = keys,
                name = name,
                category = label.category,
                kind = label.kind,
                comparisonName = ProductKind.comparisonName(name, label),
                size = size,
                purchases = lines.map { it.toPurchase(sizeOf(it) ?: size, stores) }
                    .sortedWith(compareBy(nullsFirst<LocalDate>()) { it.date }),
                hasCorrections = labels.any { it.name != null || it.category != null || it.kind != null || it.packSize != null },
                isLinked = labels.any { it.sameAs != null }
            )
        }

        /**
         * The reader's own categories, most frequent first. A tie means it contradicted itself, so all
         * of them stay in play and the wording decides. Unreliable receipts only count if there is nothing else.
         */
        private fun scannedCategories(lines: List<Line>): List<GroceryCategory> {
            val trusted = lines.filter { it.isReliable }
            if (trusted.isEmpty()) return emptyList()
            val counts = trusted.groupingBy { GroceryCategory.fromWireName(it.item.category) }.eachCount()
            val most = counts.values.max()
            val newest = trusted.maxBy { it.receipt.receipt.purchaseDate }.let { GroceryCategory.fromWireName(it.item.category) }
            return counts.filterValues { it == most }.keys.sortedByDescending { it == newest }
        }

        /** Prefers a written-out name from a receipt that adds up over a copy of the printed abbreviation. */
        private fun bestName(lines: List<Line>): String = lines
            .groupBy { cleanName(it) }
            .maxWith(
                compareBy<Map.Entry<String, List<Line>>> { (_, same) -> same.any { it.isReliable } }
                    .thenBy { (name, same) -> same.none { compact(it.printed.text).contains(compact(name)) } }
                    .thenBy { (_, same) -> same.size }
                    .thenBy { (name, _) -> name.length }
                    .thenBy { (name, _) -> name }
            ).key

        /** Codes such as "BR:" that a till prints in front of the name. */
        private val tillPrefix = Regex("^[A-Z]{1,3}:\\s*(?=\\S)")

        private fun cleanName(line: Line): String {
            val code = line.printed.code
            val written = line.item.name.trim()
            val name = (if (code == null) written else written.removePrefix(code)).trim().replace(tillPrefix, "")
            return PackSize.removeFrom(name).replaceFirstChar { it.titlecase() }.ifBlank { "Item" }
        }

        /** A line whose size could not be read belongs to the size that this article usually has. */
        private fun joinCodesWithoutSize(lines: List<Line>, groups: KeyGroups) {
            lines.filter { it.keys.code != null }.groupBy { it.keys.code }.values.forEach { sameCode ->
                val usual = mostCommon(sameCode.filter { it.keys.size != null }.map { it.keys.all.first() }) ?: return@forEach
                sameCode.filter { it.keys.size == null }.forEach { groups.join(listOf(it.keys.all.first(), usual)) }
            }
        }

        /** Tills cut long names, not always at the same place: "BLOCK CHEES" and "BLOCK CHEESE". */
        private fun joinCutOffTexts(lines: List<Line>, groups: KeyGroups) {
            val texts = lines.filter { it.keys.code == null }.mapTo(sortedSetOf()) { it.keys.all.first() }.toList()
            texts.zipWithNext().forEach { (shorter, longer) ->
                val textLength = shorter.length - shorter.lastIndexOf(SEPARATOR) - 1
                if (textLength >= MIN_CUT_LENGTH && longer.startsWith(shorter) && longer.length - shorter.length <= MAX_CUT) {
                    groups.join(listOf(shorter, longer))
                }
            }
        }

        /** An item typed by hand has no printed text, so it is matched by name within the same shop. */
        private fun joinTypedNames(lines: List<Line>, groups: KeyGroups) {
            val (typed, printed) = lines.partition { it.item.rawText.isBlank() }
            if (typed.isEmpty()) return
            val byName = printed.groupBy { it.keys.store to compact(it.item.name) }
            typed.forEach { line ->
                byName[line.keys.store to compact(line.item.name)]?.map { groups.root(it.keys.all.first()) }?.distinct()
                    ?.singleOrNull()?.let { groups.join(listOf(line.keys.all.first(), it)) }
            }
        }

        private const val MIN_CUT_LENGTH = 15
        private const val MAX_CUT = 3
        private const val SEPARATOR = '|'

        private fun compact(text: String) = text.uppercase().filter { it.isLetterOrDigit() }

        private fun <T> mostCommon(values: List<T>): T? = values.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }

    private class Line(val receipt: ReceiptWithItems, val item: LineItemEntity, val keys: LineKeys, val isReliable: Boolean) {
        val printed get() = keys.printed

        fun toPurchase(size: PackSize?, stores: StoreNames): Purchase {
            val entry = receipt.receipt
            val quantity = item.quantity.takeIf { it > 0.0 } ?: 1.0
            val perOne = UnitPrice((item.totalPriceCents / quantity).roundToLong(), PriceMeasure.EACH)
            val weighed = printed.weighed ?: weighedByUnit(quantity)
            return Purchase(
                receiptId = entry.id,
                date = ReceiptDates.parseIso(entry.purchaseDate),
                storeKey = keys.store,
                storeName = stores.displayOf(entry.storeName),
                currency = entry.currency,
                pieces = if (weighed == null) quantity else null,
                weight = weighed?.weight,
                totalCents = item.totalPriceCents,
                price = weighed?.let { UnitPrice(it.unitPriceCents, it.measure) } ?: perOne,
                comparablePrice = when {
                    weighed != null -> UnitPrice(weighed.unitPriceCents, weighed.measure)
                    size != null -> UnitPrice((item.totalPriceCents / quantity / size.total).roundToLong(), size.measure)
                    else -> perOne
                },
                isReliable = isReliable
            )
        }

        /** Readers also write "1 kg" for a 1 kg bag, so a round weight only counts when no size is printed. */
        private fun weighedByUnit(quantity: Double): PrintedLine.Weighed? {
            val measure = when (item.unit?.trim()?.lowercase()) {
                "kg" -> PriceMeasure.KILOGRAM
                "lb", "lbs" -> PriceMeasure.POUND
                else -> return null
            }
            if (quantity % 1.0 == 0.0 && keys.size != null) return null
            return PrintedLine.Weighed(quantity, measure, (item.totalPriceCents / quantity).roundToLong())
        }
    }

    /** The ways to recognize a line again. The first key is always present and the most exact. */
    private class LineKeys(val store: String, val printed: PrintedLine, val size: PackSize?, val code: String?, val all: List<String>) {
        companion object {
            fun of(store: String, item: LineItemEntity): LineKeys {
                val printed = PrintedLine.parse(item.rawText)
                val size = PackSize.parse(printed.text) ?: PackSize.parse(item.name)
                val text = compact(printed.text)
                val code = printed.code?.let { "$store$SEPARATOR#$it" }
                val keys = when {
                    // The same number with another size is another product: shops reuse numbers.
                    code != null -> listOfNotNull(
                        if (size == null) code else "$code$SEPARATOR${size.label}",
                        "$store$SEPARATOR$text".takeIf { text.length >= 4 && size != null }
                    )
                    text.isNotEmpty() -> listOf("$store$SEPARATOR$text")
                    else -> listOf("$store$SEPARATOR=${compact(item.name)}")
                }
                return LineKeys(store, printed, size, code, keys)
            }
        }
    }

    /** Union-find over line keys. */
    private class KeyGroups {
        private val parent = mutableMapOf<String, String>()

        fun root(key: String): String {
            var current = key
            while (true) {
                val next = parent[current] ?: return current
                current = next
            }
        }

        fun join(keys: List<String>) {
            val target = root(keys.first())
            keys.drop(1).forEach { key -> root(key).let { if (it != target) parent[it] = target } }
        }
    }
}
