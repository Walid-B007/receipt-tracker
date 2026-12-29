package com.receipttracker.app.data.model

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

/** Receipt dates are stored as ISO `yyyy-MM-dd` text, which is what sorting and Insights rely on. */
object ReceiptDates {
    private val yearFirst = Regex("(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})")
    private val yearLast = Regex("(\\d{1,2})([-/.])(\\d{1,2})[-/.](\\d{4}|\\d{2})(?!\\d)")
    private val namedMonthFormats = listOf("d MMM uuuu", "d MMMM uuuu", "MMM d uuuu", "MMMM d uuuu").map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
    }
    private val monthFirstCurrencies = setOf("USD", "PHP")

    fun parseIso(text: String?): LocalDate? = try {
        text?.trim()?.takeIf { it.length == 10 }?.let(LocalDate::parse)
    } catch (_: DateTimeParseException) {
        null
    }

    /**
     * Converts the date formats models and tills commonly emit into ISO text, or returns null when
     * the text is not a real date. [currency] settles ambiguous dates such as 03/04/2026.
     */
    fun normalizeToIso(text: String?, currency: String = ""): String? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null

        yearFirst.find(raw)?.destructured?.let { (year, month, day) ->
            return isoOrNull(year.toInt(), month.toInt(), day.toInt())
        }
        yearLast.find(raw)?.destructured?.let { (first, separator, second, yearText) ->
            val year = yearText.toInt().let { if (yearText.length == 2) 2000 + it else it }
            val a = first.toInt()
            val b = second.toInt()
            val monthFirst = when {
                a > 12 -> false
                b > 12 -> true
                separator == "." -> false
                else -> currency.uppercase(Locale.US) in monthFirstCurrencies
            }
            return if (monthFirst) isoOrNull(year, a, b) else isoOrNull(year, b, a)
        }
        val words = raw.replace(",", " ").replace(".", " ").replace(Regex("\\s+"), " ").trim()
        return namedMonthFormats.firstNotNullOfOrNull { format ->
            try {
                LocalDate.parse(words, format).toString()
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    fun formatForDisplay(iso: String, locale: Locale = Locale.getDefault()): String =
        parseIso(iso)?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)) ?: iso

    /** Weekday, day and month, in the order the locale writes them. */
    fun formatDayForList(iso: String, locale: Locale = Locale.getDefault()): String {
        val localized = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
            FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, locale
        )
        val isMonthFirst = localized.indexOfFirst { it == 'M' || it == 'L' } < localized.indexOf('d')
        val pattern = if (isMonthFirst) "EEE, MMM d" else "EEE d MMM"
        return parseIso(iso)?.format(DateTimeFormatter.ofPattern(pattern, locale)) ?: iso
    }

    fun yearMonthOf(iso: String): YearMonth? = parseIso(iso)?.let { YearMonth.from(it) }

    fun formatMonth(month: YearMonth, locale: Locale = Locale.getDefault()): String =
        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))

    private fun isoOrNull(year: Int, month: Int, day: Int): String? = try {
        LocalDate.of(year, month, day).toString()
    } catch (_: DateTimeException) {
        null
    }
}
