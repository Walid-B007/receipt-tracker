package com.receipttracker.app

import com.receipttracker.app.data.model.ReceiptDates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ReceiptDatesTest {

    @Test
    fun normalizesCommonFormats() {
        mapOf(
            "2026-12-28" to "2026-12-28",
            "2026-12-28T18:04:00" to "2026-12-28",
            "2026/1/5" to "2026-01-05",
            "28/12/2026" to "2026-12-28",
            "12/28/2026 6:04 PM" to "2026-12-28",
            "28.12.26" to "2026-12-28",
            "28 Dec 2026" to "2026-12-28",
            "December 28, 2026" to "2026-12-28"
        ).forEach { (raw, iso) -> assertEquals(raw, iso, ReceiptDates.normalizeToIso(raw)) }
    }

    @Test
    fun currencySettlesAmbiguousDates() {
        assertEquals("2026-03-04", ReceiptDates.normalizeToIso("03/04/2026", "USD"))
        assertEquals("2026-04-03", ReceiptDates.normalizeToIso("03/04/2026", "EUR"))
        assertEquals("2026-04-03", ReceiptDates.normalizeToIso("03.04.2026", "USD"))
    }

    @Test
    fun listDatesFollowTheLocaleOrder() {
        assertEquals("Mon, Dec 28", ReceiptDates.formatDayForList("2026-12-28", Locale.US))
        assertEquals("Mon 28 Dec", ReceiptDates.formatDayForList("2026-12-28", Locale.UK))
        assertEquals("not a date", ReceiptDates.formatDayForList("not a date", Locale.US))
    }

    @Test
    fun impossibleDatesAreNotInvented() {
        listOf(null, "", "null", "2026-13-45", "31/02/2026", "yesterday").forEach {
            assertNull(it, ReceiptDates.normalizeToIso(it))
        }
        assertNull(ReceiptDates.parseIso("2026-02-30"))
    }
}
