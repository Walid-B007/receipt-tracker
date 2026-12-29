package com.receipttracker.app

import com.receipttracker.app.data.ondevice.OcrLine
import com.receipttracker.app.data.ondevice.ReceiptOcrLayoutFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class ReceiptOcrLayoutFormatterTest {

    @Test
    fun alignsTwoColumnReceiptRowsEvenWhenRightColumnComesLater() {
        val lines = listOf(
            // Left column detected first
            OcrLine(text = "GV 2% MILK", left = 20, top = 100, right = 180, bottom = 124),
            OcrLine(text = "BANANAS", left = 20, top = 140, right = 150, bottom = 164),
            // Right column prices detected later in ML Kit block order
            OcrLine(text = "3.49", left = 360, top = 102, right = 420, bottom = 126),
            OcrLine(text = "1.29", left = 360, top = 138, right = 420, bottom = 162)
        )

        val formatted = ReceiptOcrLayoutFormatter.formatPage(lines)
        assertEquals(
            "GV 2% MILK    3.49\nBANANAS    1.29",
            formatted
        )
    }

    @Test
    fun separatesDistinctVerticalRows() {
        val lines = listOf(
            OcrLine(text = "WHOLE FOODS", left = 100, top = 10, right = 300, bottom = 36),
            OcrLine(text = "DATE 2026-12-28", left = 100, top = 48, right = 300, bottom = 72)
        )

        val formatted = ReceiptOcrLayoutFormatter.formatPage(lines)
        assertEquals(
            "WHOLE FOODS\nDATE 2026-12-28",
            formatted
        )
    }

    @Test
    fun addsPageHeadersForMultiPageReceipts() {
        val page1 = listOf(OcrLine(text = "ITEM A", left = 10, top = 10, right = 100, bottom = 30))
        val page2 = listOf(OcrLine(text = "TOTAL 9.99", left = 10, top = 10, right = 120, bottom = 30))

        val formatted = ReceiptOcrLayoutFormatter.formatPages(listOf(page1, page2))
        assertEquals(
            "--- PAGE 1 ---\nITEM A\n\n--- PAGE 2 ---\nTOTAL 9.99",
            formatted
        )
    }
}
