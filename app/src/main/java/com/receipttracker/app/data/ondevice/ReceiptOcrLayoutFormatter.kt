package com.receipttracker.app.data.ondevice

import kotlin.math.abs
import kotlin.math.max

data class OcrLine(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerY: Double get() = (top + bottom) / 2.0
    val height: Int get() = max(1, bottom - top)
}

/**
 * Reconstructs visual horizontal receipt rows from ML Kit OCR bounding boxes so
 * two-column layouts (item name on the left, price on the right) remain aligned
 * when fed into a text-only local LLM.
 */
object ReceiptOcrLayoutFormatter {

    fun formatPage(lines: List<OcrLine>): String {
        val cleaned = lines
            .map { it.copy(text = it.text.trim()) }
            .filter { it.text.isNotEmpty() }
            .sortedWith(compareBy<OcrLine> { it.centerY }.thenBy { it.left })

        if (cleaned.isEmpty()) return ""

        val rows = mutableListOf<MutableList<OcrLine>>()
        for (line in cleaned) {
            val currentRow = rows.lastOrNull()
            if (currentRow == null) {
                rows.add(mutableListOf(line))
                continue
            }
            val rowAvgCenterY = currentRow.map { it.centerY }.average()
            val rowAvgHeight = currentRow.map { it.height }.average()
            val threshold = max(rowAvgHeight, line.height.toDouble()) * 0.55
            if (abs(line.centerY - rowAvgCenterY) <= threshold) {
                currentRow.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        return rows.joinToString(separator = "\n") { row ->
            val sorted = row.sortedBy { it.left }
            val avgHeight = sorted.map { it.height }.average()
            buildString {
                sorted.forEachIndexed { index, fragment ->
                    if (index > 0) {
                        val prev = sorted[index - 1]
                        val gap = fragment.left - prev.right
                        append(if (gap > avgHeight * 1.5) "    " else "  ")
                    }
                    append(fragment.text)
                }
            }
        }
    }

    fun formatPages(pages: List<List<OcrLine>>): String {
        val formattedPages = pages
            .map { formatPage(it) }
            .filter { it.isNotBlank() }

        return when (formattedPages.size) {
            0 -> ""
            1 -> formattedPages.first()
            else -> formattedPages.mapIndexed { index, pageText ->
                "--- PAGE ${index + 1} ---\n$pageText"
            }.joinToString(separator = "\n\n")
        }
    }
}
