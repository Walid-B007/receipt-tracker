package com.receipttracker.app.data.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToLong

object MoneyUtils {
    private const val MAX_DIGITS = 12

    /** Spaces used as thousands separators, e.g. French "1 234,56" (often a no-break space). */
    private val groupingSpace = Regex("(?<=\\d)[\\s\\u00A0\\u202F](?=\\d{3}(?!\\d))")
    private val firstNumber = Regex("\\d[\\d.,]*|[.,]\\d+")

    fun dollarsToCents(amount: Double): Long {
        if (amount.isNaN() || amount.isInfinite()) return 0L
        return (amount * 100.0).roundToLong()
    }

    fun centsToDollars(cents: Long): Double = cents / 100.0

    fun centsToPlainString(cents: Long): String = String.format(Locale.US, "%.2f", cents / 100.0)

    fun formatCents(cents: Long, currencyCode: String = "USD"): String {
        val code = currencyCode.trim().uppercase(Locale.US).ifBlank { "USD" }
        return try {
            val formatter = NumberFormat.getCurrencyInstance(Locale.getDefault())
            formatter.currency = Currency.getInstance(code)
            formatter.format(cents / 100.0)
        } catch (_: IllegalArgumentException) {
            String.format(Locale.US, "%s %.2f", code, cents / 100.0)
        }
    }

    /** For estimates, where cents would suggest a precision that is not there. */
    fun formatRounded(cents: Long, currencyCode: String): String = try {
        val formatter = NumberFormat.getCurrencyInstance(Locale.getDefault())
        formatter.currency = Currency.getInstance(currencyCode)
        formatter.maximumFractionDigits = 0
        formatter.format(cents / 100.0)
    } catch (_: IllegalArgumentException) {
        String.format(Locale.US, "%s %.0f", currencyCode, cents / 100.0)
    }

    fun formatSigned(cents: Long, currencyCode: String): String =
        (if (cents < 0L) "\u2212" else "+") + formatCents(kotlin.math.abs(cents), currencyCode)

    fun formatPrice(price: UnitPrice, currencyCode: String): String =
        formatCents(price.cents, currencyCode) + price.measure.suffix

    fun parseAmountToCents(text: String): Long? =
        parseDecimal(text)?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()

    /**
     * Parses a printed or typed number, accepting both decimal conventions ("1,234.56" and
     * "1.234,56"), currency symbols, and the trailing minus that tills print for refunds.
     *
     * A lone comma followed by exactly three digits is read as a thousands separator ("1,250");
     * any other lone comma or dot is the decimal point ("12,50", "3.499").
     */
    fun parseDecimal(text: String): BigDecimal? {
        val compact = groupingSpace.replace(text.trim(), "")
        val match = firstNumber.find(compact) ?: return null
        val number = match.value.trimEnd('.', ',')
        if (number.count(Char::isDigit) !in 1..MAX_DIGITS) return null

        // Only a sign that touches the amount counts, so "COCA-COLA 1.50" stays positive.
        val before = compact.substring(0, match.range.first).filterNot { it.isWhitespace() || it in "$€£¥" }
        val after = compact.substring(match.range.last + 1).trimStart()
        // "1-2" is a typo or a range, not an amount.
        if (after.length > 1 && after[0] == '-' && after[1].isDigit()) return null
        val negative = before.endsWith('-') || before.endsWith('\u2212') ||
            after.startsWith('-') || (before.endsWith('(') && after.startsWith(')'))

        val lastDot = number.lastIndexOf('.')
        val lastComma = number.lastIndexOf(',')
        val decimalIndex = when {
            lastDot >= 0 && lastComma >= 0 -> maxOf(lastDot, lastComma)
            lastDot >= 0 -> if (number.count { it == '.' } > 1) -1 else lastDot
            lastComma >= 0 -> {
                val isGrouping = number.count { it == ',' } > 1 ||
                    (number.length - lastComma - 1 == 3 && lastComma > 0 && !number.startsWith("0"))
                if (isGrouping) -1 else lastComma
            }
            else -> -1
        }
        val normalized = buildString {
            number.forEachIndexed { index, ch ->
                if (ch.isDigit()) append(ch) else if (index == decimalIndex) append('.')
            }
        }
        val value = normalized.toBigDecimalOrNull() ?: return null
        return if (negative) value.negate() else value
    }

    /** Drops characters that can never be part of an amount while the user is typing. */
    fun sanitizeAmountInput(text: String, allowNegative: Boolean = false): String {
        val body = text.filter { it.isDigit() || it == '.' || it == ',' }.take(MAX_DIGITS + 3)
        return if (allowNegative && text.trimStart().startsWith('-')) "-$body" else body
    }

    /** Blank is fine (treated as "not entered"); anything else has to parse. */
    fun isAcceptableAmount(text: String): Boolean = text.isBlank() || parseDecimal(text) != null

    val commonCurrencies: List<String> = listOf(
        "USD", "EUR", "GBP", "CAD", "AUD", "NZD", "SGD", "JPY", "CHF", "MYR", "PHP", "INR"
    )
}
