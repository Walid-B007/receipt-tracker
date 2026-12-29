package com.receipttracker.app.data.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class NeedState { LIKELY_NEEDED, DUE_SOON, BOUGHT_RECENTLY }

/** How often something is bought. Receipts cannot tell what is left at home, so [state] is only a guess. */
data class BuyingRhythm(val everyDays: Int, val state: NeedState)

data class TrackedItem(
    val product: Product,
    val timesBought: Int,
    /** The last purchase with a price that can be trusted, if there is one. */
    val last: Purchase,
    /** Null until there is enough to go by, or once it is no longer bought. */
    val rhythm: BuyingRhythm?
)

object TrackedItems {
    /** Two dates only show one gap, which may be chance. */
    private const val MIN_DAYS_BOUGHT = 3
    private const val DUE_SOON_FROM = 0.7

    /** After this many times the usual gap it was probably given up, not forgotten. */
    private const val GIVEN_UP_AFTER = 3

    /** What is probably needed first, then what is bought most often. */
    fun of(catalog: ProductCatalog, currency: String, today: LocalDate): List<TrackedItem> = catalog.products
        .mapNotNull { product ->
            val bought = product.purchases.filter { it.currency == currency }
            if (bought.isEmpty()) return@mapNotNull null
            TrackedItem(
                product = product,
                timesBought = bought.distinctBy { it.receiptId }.size,
                last = bought.lastOrNull { it.isReliable } ?: bought.last(),
                rhythm = rhythm(bought.mapNotNull { it.date }, today)
            )
        }
        .sortedWith(
            compareBy<TrackedItem> { item ->
                when (item.rhythm?.state) {
                    NeedState.LIKELY_NEEDED -> 0
                    NeedState.DUE_SOON -> 1
                    else -> 2
                }
            }.thenByDescending { it.timesBought }.thenBy { it.product.name.lowercase() }
        )

    internal fun rhythm(dates: List<LocalDate>, today: LocalDate): BuyingRhythm? {
        val days = dates.filter { it <= today }.distinct().sorted()
        if (days.size < MIN_DAYS_BOUGHT) return null
        // The middle gap: one long holiday must not change the rhythm.
        val gaps = days.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }.sorted()
        val usual = (gaps[(gaps.size - 1) / 2] + gaps[gaps.size / 2] + 1) / 2
        val since = ChronoUnit.DAYS.between(days.last(), today).toInt()
        return when {
            since > usual * GIVEN_UP_AFTER -> null
            since >= usual -> BuyingRhythm(usual, NeedState.LIKELY_NEEDED)
            since >= usual * DUE_SOON_FROM -> BuyingRhythm(usual, NeedState.DUE_SOON)
            else -> BuyingRhythm(usual, NeedState.BOUGHT_RECENTLY)
        }
    }
}
