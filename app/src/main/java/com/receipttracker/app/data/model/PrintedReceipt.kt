package com.receipttracker.app.data.model

import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.abs

data class PrintedItem(
    val rawText: String,
    val name: String,
    val quantity: Double?,
    val unit: String?,
    val cents: Long
)

/** What can be read off the receipt text without any interpretation. */
data class PrintedReceipt(
    val storeName: String?,
    val dates: List<String>,
    val currency: String?,
    val totalCents: Long?,
    val taxCents: Long,
    val discountsCents: Long,
    val items: List<PrintedItem>,
    /** Every amount on the receipt, without its sign. */
    val amounts: Set<Long>
)

/**
 * Reads rows such as `WHOLE MILK 1L    1,29` out of the aligned OCR text. Numbers are copied, never
 * guessed, which makes this the reference that [ReceiptGrounding] checks a language model against.
 */
object PrintedReceiptParser {
    private const val CURRENCY = "[$€£¥]|USD|EUR|GBP|CAD|AUD|NZD|SGD|CHF|MYR|PHP|INR|RM"
    private const val NUMBER = "(?:\\d{1,3}(?:[.,]\\d{3})+|\\d+)[.,]\\d{2}(?!\\d)"

    /** OCR often splits an amount after its separator: "3, 49". */
    private val splitAmount = Regex("(?<=\\d) ?([.,]) ?(?=\\d{2}(?!\\d))")
    private val splitDate = Regex("(?<=\\d)\\s*([/.-])\\s*(?=\\d)")

    /** The amount that ends a row, with an optional currency and the tax letter some tills add. */
    private val rowAmount = Regex(
        "(?:^|\\s)(\\(?[-\u2212]?\\s?(?:$CURRENCY)?\\s?[-\u2212]?$NUMBER\\)?-?)\\s*(?:$CURRENCY)?(?:\\s*[A-Z*#]{1,2})?$"
    )
    private val anyAmount = Regex("(?<![\\d.,])$NUMBER")
    private val quantityTimesPrice = Regex(
        "^(.*?)\\s*(\\d+(?:[.,]\\d+)?)\\s*(kg|lbs?|oz|g|l)?\\s*[x×@*]\\s*(?:$CURRENCY)?\\s?\\d+[.,]\\d{2}(?:\\s*/\\s*\\w+)?$",
        RegexOption.IGNORE_CASE
    )

    private val subtotal = labels("SUB ?-?TOTAL", "SOUS ?-?TOTAL", "ZWISCHENSUMME", "SUBTOTAAL", "SUBTOTALE")
    private val notTheTotal = labels(
        "TOTAL (?:ITEMS?|QTY|SAV\\w*|DISC\\w*|REMISES?|TAX|VAT|TVA|GST|SST|HT|NET|ARTICLES?|POINTS?)", "NUMBER OF ITEMS"
    )
    private val total = labels(
        "TOTAL", "TOTAAL", "TOTALE", "SUMME", "GESAMT(?:BETRAG)?", "JUMLAH", "AMOUNT DUE", "BALANCE DUE",
        "A PAYER", "ZU ZAHLEN", "TE BETALEN"
    )
    private val tax = labels("TAX", "VAT", "GST", "SST", "HST", "PST", "TVA", "MWST", "UST", "IVA", "BTW")
    private val discount = labels(
        "DISCOUNT", "DISC", "COUPON", "SAVINGS?", "PROMO\\w*", "REMISE", "REDUCTION", "RABATT", "DESCUENTO",
        "SCONTO", "KORTING", "DISKAUN"
    )
    private val payment = labels(
        "CASH", "CARD", "VISA", "MASTERCARD", "MAESTRO", "AMEX", "DEBIT", "CREDIT", "CHANGE", "TENDER\\w*", "PAID",
        "PAYMENT", "BALANCE", "ROUNDING", "CARTE", "ESPECES", "RENDU", "BAR", "KARTE", "RUCKGELD", "EFECTIVO",
        "TARJETA", "CAMBIO", "TUNAI", "BAKI"
    )
    private val currencies = listOf(
        "EUR" to Regex("€|\\bEUR\\b"), "GBP" to Regex("£|\\bGBP\\b"), "CHF" to Regex("\\bCHF\\b"),
        "MYR" to Regex("\\bMYR\\b|\\bRM ?\\d"), "CAD" to Regex("\\bCAD\\b"), "AUD" to Regex("\\bAUD\\b"),
        "NZD" to Regex("\\bNZD\\b"), "SGD" to Regex("\\bSGD\\b|S\\$"), "PHP" to Regex("₱|\\bPHP\\b"),
        "INR" to Regex("₹|\\bINR\\b"), "USD" to Regex("\\bUSD\\b")
    )
    private val oldestDate: LocalDate = LocalDate.of(2000, 1, 1)

    /** Joins amounts that OCR split, so "3, 49" is not read as a quantity of 3. */
    fun repairAmounts(ocrText: String): String =
        ocrText.lines().joinToString("\n") { splitAmount.replace(it, "$1") }

    fun parse(ocrText: String, defaultCurrency: String, today: LocalDate = LocalDate.now()): PrintedReceipt {
        val rows = repairAmounts(ocrText).lines()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("--- PAGE") }
        val currency = currencies.firstOrNull { (_, pattern) -> rows.any(pattern::containsMatchIn) }?.first

        var totalCents: Long? = null
        var taxCents = 0L
        var discountsCents = 0L
        var itemsEnded = false
        var nameFromPreviousRow: String? = null
        val items = mutableListOf<PrintedItem>()

        for (row in rows) {
            val match = rowAmount.find(row)
            val cents = match?.let { MoneyUtils.parseAmountToCents(it.groupValues[1]) }
            if (match == null || cents == null) {
                nameFromPreviousRow = row.takeIf(::hasWord)
                continue
            }
            val text = row.substring(0, match.range.first).trim()
            val label = plainUppercase(text)
            when {
                subtotal in label -> itemsEnded = true
                notTheTotal in label -> Unit
                total in label -> {
                    itemsEnded = true
                    if (totalCents == null) totalCents = cents
                }
                tax in label -> taxCents += abs(cents)
                payment in label && itemsEnded -> Unit
                // Discounts can follow the subtotal, but anything after the total is payment details.
                cents < 0L || discount in label -> if (totalCents == null) discountsCents += abs(cents)
                !itemsEnded -> items += toItem(text, nameFromPreviousRow, cents)
            }
            nameFromPreviousRow = null
        }

        return PrintedReceipt(
            storeName = rows.firstOrNull { hasWord(it) && !rowAmount.containsMatchIn(it) },
            dates = rows.mapNotNull { row ->
                ReceiptDates.normalizeToIso(splitDate.replace(row, "$1"), currency ?: defaultCurrency)
                    ?.takeIf { LocalDate.parse(it) in oldestDate..today.plusDays(1) }
            }.distinct(),
            currency = currency,
            totalCents = totalCents,
            taxCents = taxCents,
            discountsCents = discountsCents,
            items = items,
            amounts = rows.flatMap { row -> anyAmount.findAll(row).mapNotNull { MoneyUtils.parseAmountToCents(it.value) } }
                .toSet()
        )
    }

    /** Weighed items often print the name on one row and "1.42 lb @ 14.99  21.29" on the next. */
    private fun toItem(text: String, previousRow: String?, cents: Long): PrintedItem {
        val multiplied = quantityTimesPrice.find(text)
        val ownName = (multiplied?.groupValues?.get(1) ?: text).trim()
        val name = ownName.takeIf(::hasWord) ?: previousRow ?: ownName.ifBlank { "Item" }
        return PrintedItem(
            rawText = if (hasWord(ownName)) text else "$name $text".trim(),
            name = name.lowercase().replaceFirstChar { it.uppercase() },
            quantity = multiplied?.groupValues?.get(2)?.let { MoneyUtils.parseDecimal(it)?.toDouble() },
            unit = multiplied?.groupValues?.get(3)?.lowercase()?.ifBlank { null },
            cents = cents
        )
    }

    private fun hasWord(text: String) = text.windowed(2).any { pair -> pair.all(Char::isLetter) }

    private fun plainUppercase(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").uppercase()

    private fun labels(vararg words: String) = Regex("\\b(?:${words.joinToString("|")})\\b")

    private operator fun Regex.contains(label: String) = containsMatchIn(label)
}
