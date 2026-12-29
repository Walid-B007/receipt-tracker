package com.receipttracker.app.data.model

import java.util.Locale

/** What a price is for. Weights and volumes use the larger unit, as shelf labels do. */
enum class PriceMeasure(val suffix: String) {
    EACH(""),
    KILOGRAM(" per kg"),
    POUND(" per lb"),
    LITRE(" per L"),
    PIECE(" per piece")
}

/** The contents of one pack, e.g. 12 x 1 L. */
data class PackSize(val count: Int, val amount: Double, val unit: String) {
    val measure: PriceMeasure
        get() = when (unit) {
            "kg", "g" -> PriceMeasure.KILOGRAM
            "lb", "oz" -> PriceMeasure.POUND
            "L", "ml" -> PriceMeasure.LITRE
            else -> PriceMeasure.PIECE
        }

    /** In kilograms, pounds, litres or pieces. */
    val total: Double
        get() = count * amount / when (unit) {
            "g", "ml" -> 1000.0
            "oz" -> 16.0
            else -> 1.0
        }

    val label: String
        get() {
            val number = amount.toBigDecimal().stripTrailingZeros().toPlainString()
            return when {
                unit == PIECES -> "$number pack"
                count > 1 -> "$count x $number $unit"
                else -> "$number $unit"
            }
        }

    companion object {
        const val PIECES = "pk"
        private const val UNITS = "kgs?|grams?|gm|g|ml|litres?|liters?|ltr|lt|l|oz|lbs?"
        private val multi = Regex("(\\d{1,3})\\s*x\\s*(\\d+(?:\\.\\d+)?)\\s*($UNITS)(?![a-z])", RegexOption.IGNORE_CASE)
        private val single = Regex("(\\d+(?:\\.\\d+)?)\\s*($UNITS)(?![a-z])", RegexOption.IGNORE_CASE)
        private val pack = Regex("(\\d{1,3})\\s*-?\\s*(?:pk|pack|pcs|pieces)(?![a-z])", RegexOption.IGNORE_CASE)

        /** "30Og": the letter O read in place of a zero. */
        private val letterO = Regex("(?<=\\d)[oO](?=[oO]?(?:g|ml)(?![a-z]))")

        fun parse(text: String): PackSize? {
            val clean = letterO.replace(text, "0")
            multi.find(clean)?.destructured?.let { (count, amount, unit) ->
                return of(count.toInt(), amount.toDouble(), unit)
            }
            single.find(clean)?.destructured?.let { (amount, unit) -> return of(1, amount.toDouble(), unit) }
            return pack.find(clean)?.let { of(1, it.groupValues[1].toDouble(), PIECES) }
        }

        /** The name without its size, which is shown separately. */
        fun removeFrom(name: String): String {
            val withoutSize = single.replace(multi.replace(name, " "), " ")
            val short = if (withoutSize != name) withoutSize else pack.replace(name, " ")
            return short.replace(Regex("\\(\\s*\\)"), " ").replace(Regex("\\s+"), " ")
                .trim(' ', '-', ',', '/').ifEmpty { name.trim() }
        }

        private fun of(count: Int, amount: Double, unit: String): PackSize? {
            if (count <= 0 || amount <= 0.0) return null
            val name = unit.lowercase(Locale.ROOT)
            return PackSize(
                count = count,
                amount = amount,
                unit = when {
                    name == PIECES -> PIECES
                    name.startsWith("kg") -> "kg"
                    name.startsWith("g") -> "g"
                    name == "ml" -> "ml"
                    name == "oz" -> "oz"
                    name.startsWith("lb") -> "lb"
                    else -> "L"
                }
            )
        }
    }
}

/** The parts of a printed receipt line that identify the product, without amounts and till codes. */
data class PrintedLine(
    /** The shop's own article number, which identifies a product exactly. */
    val code: String?,
    val text: String,
    val weighed: Weighed?
) {
    data class Weighed(val weight: Double, val measure: PriceMeasure, val unitPriceCents: Long)

    companion object {
        private val leadingCode = Regex("^(\\d{5,14})\\s*(?=\\D)")
        private val weighing = Regex(
            "(\\d+[.,]\\d+)\\s*(kg|lb)\\s*[@x]\\s*[$€£]?\\s*(\\d+[.,]\\d{2})", RegexOption.IGNORE_CASE
        )

        /** Where the description ends and weights, amounts or the next line begin. */
        private val descriptionEnd = Regex(
            "\\s+NET\\s+\\d|\\s+\\d+[.,]\\d+\\s*(?:kg|lb)\\s*[@x]|\\s+\\d+\\s*(?:each|eac|ea|ctn)?\\s*@|\\s{2,}\\d{5,}",
            RegexOption.IGNORE_CASE
        )
        private val trailingPrice = Regex("\\s+[$€£]?-?\\d+[.,]\\d{2}(?:\\s+[A-Z%*])?\\s*$")
        private val trailingUnit = Regex("\\s+(?:each|eac|ea)\\.?\\s*$|\\s*\\((?:KG|EA|LB)\\)\\s*$|\\s*\\([A-Z]{0,2}\\s*$", RegexOption.IGNORE_CASE)

        fun parse(rawText: String): PrintedLine {
            val weighed = weighing.find(rawText)?.destructured?.let { (weight, unit, price) ->
                val cents = MoneyUtils.parseAmountToCents(price) ?: return@let null
                Weighed(
                    weight = weight.replace(',', '.').toDouble(),
                    measure = if (unit.equals("kg", ignoreCase = true)) PriceMeasure.KILOGRAM else PriceMeasure.POUND,
                    unitPriceCents = cents
                )
            }
            var line = rawText.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                .trimStart('%', '*', '#', ' ')
            val code = leadingCode.find(line)?.groupValues?.get(1)
            if (code != null) line = line.removePrefix(code).trim()
            descriptionEnd.find(line)?.let { line = line.substring(0, it.range.first) }
            line = trailingPrice.replace(line, "")
            line = trailingUnit.replace(trailingUnit.replace(line, ""), "")
            return PrintedLine(code, line.trim(), weighed)
        }
    }
}
