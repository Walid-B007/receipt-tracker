package com.receipttracker.app.data.model

import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

enum class InsightPeriod(val label: String) {
    THIS_MONTH("This month"),
    LAST_30_DAYS("30 days"),
    LAST_3_MONTHS("3 months"),
    ALL_TIME("All time");

    fun currentRange(today: LocalDate): ClosedRange<LocalDate> = when (this) {
        THIS_MONTH -> today.withDayOfMonth(1)..today.withDayOfMonth(today.lengthOfMonth())
        LAST_30_DAYS -> today.minusDays(29)..today
        LAST_3_MONTHS -> today.minusMonths(3).plusDays(1)..today
        ALL_TIME -> LocalDate.MIN..LocalDate.MAX
    }

    /** The equally long stretch just before, up to the same point, so the comparison is fair. */
    fun previousRange(today: LocalDate): ClosedRange<LocalDate>? = when (this) {
        THIS_MONTH -> today.minusMonths(1).let { it.withDayOfMonth(1)..it }
        LAST_30_DAYS -> today.minusDays(59)..today.minusDays(30)
        LAST_3_MONTHS -> today.minusMonths(6).plusDays(1)..today.minusMonths(3)
        ALL_TIME -> null
    }

    val previousLabel: String
        get() = when (this) {
            THIS_MONTH -> "the same point last month"
            LAST_30_DAYS -> "the 30 days before"
            LAST_3_MONTHS -> "the 3 months before"
            ALL_TIME -> ""
        }
}

data class CategorySpend(val category: GroceryCategory, val totalCents: Long, val itemCount: Int)

/** Positive when more was spent than in the period before. */
data class CategoryChange(val category: GroceryCategory, val changeCents: Long)

data class StoreSpend(val storeName: String, val totalCents: Long, val receiptCount: Int)

data class MonthSpend(val month: YearMonth, val totalCents: Long, val receiptCount: Int)

data class ProductSpend(val product: Product, val totalCents: Long, /** Weighed items count once per purchase. */ val pieces: Double)

data class KindSpend(val kind: ProductKind?, val totalCents: Long, val pieces: Double)

/** The latest price against the one paid before it changed, always within one store. */
data class PriceChange(
    val product: Product,
    val storeName: String,
    val before: UnitPrice,
    val now: UnitPrice,
    val since: LocalDate
) {
    val percent: Double get() = (now.cents - before.cents) * 100.0 / before.cents
}

data class StorePrice(val storeName: String, val price: UnitPrice, val product: Product, val date: LocalDate)

/** What the same thing last cost in each store, cheapest first. */
data class StoreComparison(val name: String, val prices: List<StorePrice>) {
    val savingPercent: Double get() = prices.last().price.cents.let { (it - prices.first().price.cents) * 100.0 / it }
}

data class PricePoint(val date: LocalDate, val price: UnitPrice)

/** Something that would quietly distort the figures. [key] is remembered when the user dismisses it. */
sealed interface ReceiptCheck {
    val key: String
    val receiptId: Long
    val storeName: String
    val date: LocalDate
    val totalCents: Long

    data class Duplicate(
        override val key: String,
        override val receiptId: Long,
        override val storeName: String,
        override val date: LocalDate,
        override val totalCents: Long,
        val copies: Int
    ) : ReceiptCheck

    data class DoesNotAddUp(
        override val key: String,
        override val receiptId: Long,
        override val storeName: String,
        override val date: LocalDate,
        override val totalCents: Long
    ) : ReceiptCheck

    companion object {
        fun duplicateKey(receiptIds: List<Long>) = "duplicate:${receiptIds.sorted().joinToString(",")}"

        fun sumKey(receiptId: Long, deltaCents: Long) = "sum:$receiptId:$deltaCents"

        /** The same key for receipts that got a new number, or null if one of them is not in [newIds]. */
        fun renumber(key: String, newIds: Map<Long, Long>): String? {
            val parts = key.split(':')
            val ids = parts.getOrNull(1).orEmpty().split(',').map { newIds[it.toLongOrNull()] ?: return null }
            return when (parts[0]) {
                "duplicate" -> duplicateKey(ids)
                "sum" -> parts.getOrNull(2)?.toLongOrNull()?.let { sumKey(ids.first(), it) }
                else -> null
            }
        }
    }
}

data class SpendingInsights(
    val currency: String,
    /** Every currency that has receipts, most used first. Amounts are never added across them. */
    val availableCurrencies: List<String> = emptyList(),
    val totalSpendCents: Long = 0L,
    val receiptCount: Int = 0,
    val averageBasketCents: Long = 0L,
    val previousSpendCents: Long? = null,
    /** Only for the running month: what it comes to at the usual pace. */
    val monthForecastCents: Long? = null,
    val categories: List<CategorySpend> = emptyList(),
    /** Largest first; empty when there is no earlier period to compare with. */
    val categoryChanges: List<CategoryChange> = emptyList(),
    val stores: List<StoreSpend> = emptyList(),
    val months: List<MonthSpend> = emptyList(),
    val products: List<ProductSpend> = emptyList(),
    val priceChanges: List<PriceChange> = emptyList(),
    val storeComparisons: List<StoreComparison> = emptyList(),
    /** Sold in several shops too, but impossible to compare until the pack size is known. */
    val needingSize: List<Product> = emptyList(),
    val checks: List<ReceiptCheck> = emptyList()
)

object SpendingInsightsCalculator {
    const val TREND_MONTHS = 6
    private const val MAX_STORES = 5

    /** Below this a difference is rounding by the till or the reader, not a new price. */
    const val MIN_CHANGE_PERCENT = 2.0
    private const val FORECAST_HISTORY_DAYS = 90L
    private const val MIN_FORECAST_DAYS = 14L

    /** Prices older than this say little about where to shop now. */
    private const val COMPARISON_MONTHS = 6L

    private class Dated(val date: LocalDate, val entry: ReceiptWithItems) {
        val cents get() = entry.receipt.totalCents
    }

    /** Shows [chosenCurrency], or else the one used most; [defaultCurrency] decides when that is a tie. */
    fun calculate(
        catalog: ProductCatalog,
        period: InsightPeriod,
        defaultCurrency: String,
        today: LocalDate,
        dismissedChecks: Set<String> = emptySet(),
        chosenCurrency: String? = null
    ): SpendingInsights {
        // Empty receipts have nothing to show, so they do not add a currency.
        val currencies = catalog.receipts.filter { it.receipt.totalCents != 0L }
            .groupingBy { it.receipt.currency }.eachCount().entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { it.key == defaultCurrency }
                    .thenBy { it.key }
            )
            .map { it.key }
        val currency = chosenCurrency?.takeIf { it in currencies } ?: currencies.firstOrNull() ?: defaultCurrency

        val dated = catalog.receipts.filter { it.receipt.currency == currency }.mapNotNull { entry ->
            ReceiptDates.parseIso(entry.receipt.purchaseDate)?.let { Dated(it, entry) }
        }
        val currentRange = period.currentRange(today)
        val current = dated.filter { it.date in currentRange }
        val previous = period.previousRange(today)
            ?.let { range -> dated.filter { it.date in range } }
            ?.takeIf { it.isNotEmpty() }

        val total = current.sumOf { it.cents }
        val totalsByMonth = dated.groupBy({ YearMonth.from(it.date) }, { it.cents })
        val thisMonth = YearMonth.from(today)

        return SpendingInsights(
            currency = currency,
            availableCurrencies = currencies,
            totalSpendCents = total,
            receiptCount = current.size,
            averageBasketCents = if (current.isEmpty()) 0L else total / current.size,
            previousSpendCents = previous?.sumOf { it.cents },
            monthForecastCents = if (period == InsightPeriod.THIS_MONTH) forecast(dated, total, today) else null,
            categories = categoryTotals(current)
                .map { (category, items) -> CategorySpend(category, items.sumOf { it.totalPriceCents }, items.size) }
                .filter { it.totalCents > 0L }
                .sortedByDescending { it.totalCents },
            categoryChanges = previous?.let { categoryChanges(current, it) }.orEmpty(),
            stores = current.groupBy { catalog.storeKey(it.entry) }
                .map { (_, visits) ->
                    StoreSpend(catalog.storeName(visits.first().entry), visits.sumOf { it.cents }, visits.size)
                }
                .filter { it.totalCents > 0L }
                .sortedByDescending { it.totalCents }
                .take(MAX_STORES),
            // Months without receipts stay in the list so the time axis has no hidden gaps.
            months = (TREND_MONTHS - 1 downTo 0).map { back ->
                val month = thisMonth.minusMonths(back.toLong())
                val totals = totalsByMonth[month].orEmpty()
                MonthSpend(month, totals.sum(), totals.size)
            },
            products = productSpend(catalog, period, currency, today),
            priceChanges = catalog.products.flatMap { priceChanges(it, currency) }
                .filter { it.since > today.minusMonths(COMPARISON_MONTHS) && it.since <= today }
                .sortedByDescending { abs(it.percent) },
            storeComparisons = storeComparisons(catalog, currency, today),
            needingSize = needingSize(catalog, currency, today),
            checks = checks(catalog, dated).filterNot { it.key in dismissedChecks }
        )
    }

    /** Spending per product in one period, highest first. */
    fun productSpend(
        catalog: ProductCatalog,
        period: InsightPeriod,
        currency: String,
        today: LocalDate
    ): List<ProductSpend> {
        val range = period.currentRange(today)
        return catalog.products.mapNotNull { product ->
            val bought = product.purchases.filter { it.currency == currency && it.date != null && it.date in range }
            if (bought.isEmpty()) null
            else ProductSpend(product, bought.sumOf { it.totalCents }, bought.sumOf { it.pieces ?: 1.0 })
        }.sortedByDescending { it.totalCents }
    }

    fun kindSpend(products: List<ProductSpend>): List<KindSpend> = products.groupBy { it.product.kind }
        .map { (kind, group) -> KindSpend(kind, group.sumOf { it.totalCents }, group.sumOf { it.pieces }) }
        .sortedByDescending { it.totalCents }

    /** One price per day and store, oldest first. Receipts that do not add up are left out. */
    fun priceHistory(product: Product, currency: String): Map<String, List<PricePoint>> = product.purchases
        .filter { it.isReliable && it.currency == currency && it.date != null && it.price.cents > 0L }
        .groupBy { it.storeName }
        .mapValues { (_, purchases) ->
            // A shop may change from selling by piece to selling by weight; those prices do not compare.
            val measure = purchases.last().price.measure
            purchases.filter { it.price.measure == measure }.groupBy { it.date!! }.toSortedMap().map { (date, sameDay) ->
                PricePoint(date, UnitPrice(sameDay.map { it.price.cents }.average().roundToLong(), measure))
            }
        }

    private fun priceChanges(product: Product, currency: String): List<PriceChange> =
        priceHistory(product, currency).mapNotNull { (store, points) ->
            val now = points.last()
            val before = points.lastOrNull { differs(it.price, now.price) } ?: return@mapNotNull null
            val since = points.first { it.date > before.date }
            PriceChange(product, store, before.price, now.price, since.date)
        }

    private fun differs(a: UnitPrice, b: UnitPrice) = abs(a.cents - b.cents) * 100.0 / a.cents >= MIN_CHANGE_PERCENT

    private fun storeComparisons(catalog: ProductCatalog, currency: String, today: LocalDate): List<StoreComparison> {
        fun latestPrices(products: List<Product>): List<StorePrice> = products.flatMap { product ->
            product.purchases
                .filter { it.countsForComparing(currency, today) && it.comparablePrice.cents > 0L }
                // Brands only compare by content: one bottle against one carton means nothing.
                .filter { product.isLinked || product.category == GroceryCategory.PRODUCE || it.comparablePrice.measure != PriceMeasure.EACH }
                .map { StorePrice(it.storeName, it.comparablePrice, product, it.date!!) }
        }.groupBy { it.price.measure to it.storeName }.map { (_, prices) ->
            val newest = prices.maxOf { it.date }
            prices.filter { it.date == newest }.minBy { it.price.cents }
        }

        fun compare(name: String, prices: List<StorePrice>): StoreComparison? = prices
            .groupBy { it.price.measure }.values.maxByOrNull { it.size }
            ?.takeIf { it.size >= 2 }
            ?.let { same -> StoreComparison(name, same.sortedBy { it.price.cents }) }

        return catalog.products.filter { it.comparisonName != null || it.isLinked }
            .groupBy { it.comparisonName ?: it.key }.values
            .mapNotNull { group -> compare(group.first().comparisonName ?: group.first().name, latestPrices(group)) }
            .sortedByDescending { it.savingPercent }
    }

    private fun needingSize(catalog: ProductCatalog, currency: String, today: LocalDate): List<Product> = catalog.products
        .filter { product -> product.comparisonName != null && product.purchases.any { it.countsForComparing(currency, today) } }
        .groupBy { it.comparisonName }.values
        .filter { group -> group.flatMap { it.storeNames }.distinct().size >= 2 }
        .flatMap { group -> group.filter { it.needsSize } }
        .sortedByDescending { product -> product.purchases.sumOf { it.totalCents } }

    private fun Purchase.countsForComparing(currency: String, today: LocalDate) =
        isReliable && this.currency == currency && date != null && date >= today.minusMonths(COMPARISON_MONTHS)

    private fun categoryTotals(receipts: List<Dated>): Map<GroceryCategory, List<LineItemEntity>> =
        receipts.flatMap { it.entry.items }.groupBy { GroceryCategory.fromWireName(it.category) }

    private fun categoryChanges(current: List<Dated>, previous: List<Dated>): List<CategoryChange> {
        val now = categoryTotals(current)
        val before = categoryTotals(previous)
        return (now.keys + before.keys).map { category ->
            fun sum(items: List<LineItemEntity>?) = items.orEmpty().sumOf { it.totalPriceCents }
            CategoryChange(category, sum(now[category]) - sum(before[category]))
        }.filter { it.changeCents != 0L }.sortedByDescending { abs(it.changeCents) }
    }

    /** Shopping is lumpy, so the rest of the month uses the average of the last months, not of this one. */
    private fun forecast(dated: List<Dated>, spentCents: Long, today: LocalDate): Long? {
        val daysLeft = today.lengthOfMonth() - today.dayOfMonth
        val recent = dated.filter { it.date > today.minusDays(FORECAST_HISTORY_DAYS) && it.date <= today }
        val days = recent.minOfOrNull { it.date }?.let { ChronoUnit.DAYS.between(it, today) + 1 } ?: return null
        if (daysLeft == 0 || days < MIN_FORECAST_DAYS) return null
        return spentCents + recent.sumOf { it.cents } * daysLeft / days
    }

    private fun checks(catalog: ProductCatalog, dated: List<Dated>): List<ReceiptCheck> {
        val duplicates = dated.filter { it.cents > 0L }
            .groupBy { Triple(catalog.storeKey(it.entry), it.date, it.cents) }
            .filterValues { it.size > 1 }
            .map { (_, copies) ->
                val ids = copies.map { it.entry.receipt.id }.sorted()
                ReceiptCheck.Duplicate(
                    key = ReceiptCheck.duplicateKey(ids),
                    receiptId = ids.last(),
                    storeName = catalog.storeName(copies.first().entry),
                    date = copies.first().date,
                    totalCents = copies.first().cents,
                    copies = copies.size
                )
            }
        val unbalanced = dated.filter { it.entry.items.isNotEmpty() }.mapNotNull { receipt ->
            val report = ProductCatalog.reconcile(receipt.entry)
            if (report.isBalanced) null else ReceiptCheck.DoesNotAddUp(
                key = ReceiptCheck.sumKey(receipt.entry.receipt.id, report.deltaCents),
                receiptId = receipt.entry.receipt.id,
                storeName = catalog.storeName(receipt.entry),
                date = receipt.date,
                totalCents = receipt.cents
            )
        }
        return duplicates.sortedByDescending { it.date } + unbalanced.sortedByDescending { it.date }
    }
}
