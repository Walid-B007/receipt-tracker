package com.receipttracker.app.data.model

import kotlin.math.abs

object ReceiptReconciler {
    const val TOLERANCE_CENTS = 5L

    fun reconcile(
        itemsTotalCents: List<Long>,
        discountsCents: Long,
        taxCents: Long,
        receiptTotalCents: Long,
        purchaseDate: String?,
        currencyCode: String = "USD"
    ): ReconciliationReport {
        val itemsSumCents = itemsTotalCents.sum()
        val netItemsCents = itemsSumCents - discountsCents
        val withTaxOnTop = netItemsCents + taxCents

        // Prices on VAT-style receipts already contain the tax that is printed at the bottom.
        val isTaxIncluded = taxCents > 0L &&
            itemsTotalCents.isNotEmpty() &&
            abs(receiptTotalCents - withTaxOnTop) > TOLERANCE_CENTS &&
            abs(receiptTotalCents - netItemsCents) <= TOLERANCE_CENTS

        val expectedTotalCents = if (isTaxIncluded) netItemsCents else withTaxOnTop
        val deltaCents = receiptTotalCents - expectedTotalCents
        val isBalanced = abs(deltaCents) <= TOLERANCE_CENTS

        val warnings = mutableListOf<String>()

        if (itemsTotalCents.isEmpty()) {
            warnings.add("No line items listed. Add items to track category spending.")
        } else if (!isBalanced) {
            val formattedDelta = MoneyUtils.formatCents(abs(deltaCents), currencyCode)
            val direction = if (deltaCents > 0) "higher than" else "lower than"
            warnings.add("The total is $formattedDelta $direction items minus discounts plus tax.")
        }

        if (ReceiptDates.parseIso(purchaseDate) == null) {
            warnings.add("Purchase date is missing or not in YYYY-MM-DD format.")
        }

        if (receiptTotalCents < 0L) {
            warnings.add("Receipt total is negative. Verify refunds or discount signs.")
        }

        return ReconciliationReport(
            itemsSumCents = itemsSumCents,
            expectedTotalCents = expectedTotalCents,
            receiptTotalCents = receiptTotalCents,
            deltaCents = deltaCents,
            isBalanced = isBalanced,
            warnings = warnings,
            isTaxIncluded = isTaxIncluded
        )
    }
}
