package com.receipttracker.app.data.model

import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.abs

object ReceiptJsonParser {
    private const val MAX_UNIT_LENGTH = 6

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val thinkBlockRegex = Regex(
        pattern = "<think>.*?</think>",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val isoCurrencyRegex = Regex("[A-Z]{3}")

    fun parseReceiptJson(rawText: String, defaultCurrency: String = "USD"): ReceiptExtractionResult {
        val withoutThinking = stripThinkingBlocks(rawText)
        val withoutFences = stripMarkdownCodeFences(withoutThinking)
        val extracted = extractOutermostJsonObject(withoutFences)
            ?: throw IllegalStateException("Model output did not contain a valid JSON object.")

        val parsed = json.decodeFromString<ReceiptExtractionResult>(extracted.text)
        val currency = normalizeCurrency(parsed.currency, defaultCurrency)

        return parsed.copy(
            storeName = parsed.storeName.trim(),
            purchaseDate = ReceiptDates.normalizeToIso(parsed.purchaseDate, currency),
            currency = currency,
            tax = abs(parsed.tax),
            discounts = abs(parsed.discounts),
            total = abs(parsed.total),
            items = parsed.items.map { item ->
                val trimmedRaw = item.rawText.trim()
                item.copy(
                    rawText = trimmedRaw,
                    name = item.name.trim().ifBlank { trimmedRaw.ifBlank { "Item" } },
                    quantity = if (item.quantity > 0.0) item.quantity else 1.0,
                    // "kg" is a unit; "200G" or "1,10" is a stray piece of the row.
                    unit = item.unit?.trim()?.takeIf { it.length in 1..MAX_UNIT_LENGTH && it.all(Char::isLetter) },
                    category = GroceryCategory.fromWireName(item.category).name
                )
            },
            isPartial = extracted.wasTruncated
        )
    }

    private fun normalizeCurrency(raw: String, defaultCurrency: String): String {
        val code = raw.trim().uppercase(Locale.US)
        return when {
            isoCurrencyRegex.matches(code) -> code
            code.contains('€') -> "EUR"
            code.contains('£') -> "GBP"
            // "$" and "¥" are shared by several currencies, so the user's default decides.
            else -> defaultCurrency.trim().uppercase(Locale.US).ifBlank { "USD" }
        }
    }

    private fun stripThinkingBlocks(text: String): String {
        var result = thinkBlockRegex.replace(text, "")
        // Handle an unclosed <think> tag if generation was truncated before </think>
        val openIdx = result.indexOf("<think>", ignoreCase = true)
        if (openIdx >= 0) {
            val braceAfterOpen = result.indexOf('{', startIndex = openIdx)
            result = if (braceAfterOpen >= 0) {
                result.substring(0, openIdx) + result.substring(braceAfterOpen)
            } else {
                result.substring(0, openIdx)
            }
        }
        return result.trim()
    }

    private fun stripMarkdownCodeFences(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val withoutOpening = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed
        val closingFence = withoutOpening.lastIndexOf("```")
        return if (closingFence >= 0) {
            withoutOpening.substring(0, closingFence).trim()
        } else {
            withoutOpening.trim()
        }
    }

    private data class ExtractedJson(val text: String, val wasTruncated: Boolean)

    /**
     * Finds the first balanced outermost `{ ... }` JSON object while respecting JSON string
     * literals and backslash escapes, tolerating extra prose before/after JSON.
     *
     * If the text ends before the object closes (long receipts can hit the model's token limit),
     * the answer is cut back to the last complete field or line item and closed there.
     */
    private fun extractOutermostJsonObject(text: String): ExtractedJson? {
        val start = text.indexOf('{')
        if (start < 0) return null

        val openClosers = ArrayDeque<Char>()
        var inString = false
        var escaped = false
        var safeEnd = -1
        var safeClosers = ""

        fun markSafe(endExclusive: Int) {
            safeEnd = endExclusive
            safeClosers = openClosers.reversed().joinToString("")
        }

        for (i in start until text.length) {
            val ch = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> openClosers.addLast('}')
                '[' -> openClosers.addLast(']')
                '}', ']' -> {
                    openClosers.removeLastOrNull()
                    if (openClosers.isEmpty()) {
                        return ExtractedJson(text.substring(start, i + 1), wasTruncated = false)
                    }
                    markSafe(i + 1)
                }
                // Only top-level commas: cutting inside a line item would keep it without its price.
                ',' -> if (openClosers.size == 1) markSafe(i)
            }
        }
        if (safeEnd < 0) return null
        return ExtractedJson(text.substring(start, safeEnd) + safeClosers, wasTruncated = true)
    }
}
