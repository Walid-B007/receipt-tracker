package com.receipttracker.app.data.model

/**
 * Small local models are good at readable names and categories, but they skip rows, misread dates and
 * "correct" totals. This checks a model's answer against the [PrintedReceipt] and keeps what is printed.
 */
object ReceiptGrounding {

    fun ground(model: ReceiptExtractionResult, printed: PrintedReceipt): ReceiptExtractionResult {
        val totalCents = printed.totalCents ?: MoneyUtils.dollarsToCents(model.total)

        // A price that appears nowhere on the receipt was made up.
        val modelItems = model.items.filter {
            printed.amounts.isEmpty() || MoneyUtils.dollarsToCents(it.totalPrice) in printed.amounts
        }
        val modelDiscounts = MoneyUtils.dollarsToCents(model.discounts)
        val modelTax = MoneyUtils.dollarsToCents(model.tax)
        val fromModel = Reading(modelItems, modelDiscounts, modelTax)
        val fromPrint = Reading(
            items = nameItems(printed.items, model.items),
            discountsCents = printed.discountsCents,
            taxCents = printed.taxCents
        )
        val readings = listOf(
            fromModel,
            fromModel.copy(discountsCents = printed.discountsCents, taxCents = printed.taxCents),
            fromPrint
        )
        val best = readings.firstOrNull { it.addsUpTo(totalCents) }
            ?: if (modelItems.size >= printed.items.size) fromModel else fromPrint

        return model.copy(
            storeName = model.storeName.ifBlank { printed.storeName.orEmpty() },
            purchaseDate = model.purchaseDate?.takeIf { it in printed.dates }
                ?: printed.dates.firstOrNull()
                ?: model.purchaseDate,
            currency = printed.currency ?: model.currency,
            subtotal = null,
            tax = MoneyUtils.centsToDollars(best.taxCents),
            discounts = MoneyUtils.centsToDollars(best.discountsCents),
            total = MoneyUtils.centsToDollars(totalCents),
            items = best.items,
            isPartial = model.isPartial && !best.addsUpTo(totalCents)
        )
    }

    private data class Reading(
        val items: List<ExtractedLineItem>,
        val discountsCents: Long,
        val taxCents: Long
    ) {
        fun addsUpTo(totalCents: Long): Boolean = items.isNotEmpty() && ReceiptReconciler.reconcile(
            itemsTotalCents = items.map { MoneyUtils.dollarsToCents(it.totalPrice) },
            discountsCents = discountsCents,
            taxCents = taxCents,
            receiptTotalCents = totalCents,
            purchaseDate = null
        ).isBalanced
    }

    /** Gives printed rows the model's readable name and category wherever the two describe the same row. */
    private fun nameItems(printed: List<PrintedItem>, model: List<ExtractedLineItem>): List<ExtractedLineItem> {
        val unused = model.toMutableList()
        return printed.map { row ->
            val rowWords = words(row.rawText)
            val match = unused
                .map { it to (words("${it.rawText} ${it.name}") intersect rowWords).size }
                .filter { (_, sharedWords) -> sharedWords > 0 }
                .maxByOrNull { (_, sharedWords) -> sharedWords }
                ?.first
            if (match != null) unused.remove(match)
            ExtractedLineItem(
                rawText = row.rawText,
                name = match?.name?.ifBlank { null } ?: row.name,
                quantity = row.quantity ?: match?.quantity?.takeIf { isPrintedIn(row.rawText, it) } ?: 1.0,
                unit = row.unit ?: match?.unit,
                totalPrice = MoneyUtils.centsToDollars(row.cents),
                category = match?.category ?: GroceryCategory.OTHER.name
            )
        }
    }

    private fun isPrintedIn(rawText: String, quantity: Double): Boolean =
        quantity > 0.0 && numbers.findAll(rawText).any { MoneyUtils.parseDecimal(it.value)?.toDouble() == quantity }

    private val numbers = Regex("\\d+(?:[.,]\\d+)?")

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("[^\\p{L}]+")).filter { it.length >= 3 }.toSet()
}
