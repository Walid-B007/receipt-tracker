package com.receipttracker.app

import com.receipttracker.app.data.model.MoneyUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyUtilsTest {

    private fun cents(text: String) = MoneyUtils.parseAmountToCents(text)

    @Test
    fun readsBothDecimalConventions() {
        assertEquals(1250L, cents("12.50"))
        assertEquals(1250L, cents("12,50"))
        assertEquals(123456L, cents("1,234.56"))
        assertEquals(123456L, cents("1.234,56"))
        assertEquals(123456L, cents("1 234,56"))
        assertEquals(123456L, cents("1\u202F234,56"))
        assertEquals(50L, cents(",5"))
    }

    @Test
    fun loneCommaWithThreeDigitsIsAThousandsSeparator() {
        assertEquals(125000L, cents("1,250"))
        assertEquals(125000000L, cents("1,250,000"))
        assertEquals(25L, cents("0,250"))
        assertEquals(350L, cents("3.499"))
    }

    @Test
    fun readsSignsAndCurrencySymbols() {
        assertEquals(1234L, cents("$12.34"))
        assertEquals(1234L, cents("12,34 €"))
        assertEquals(-1284L, cents("12.84-"))
        assertEquals(-1284L, cents("-$12.84"))
        assertEquals(-1284L, cents("(12.84)"))
        assertEquals(150L, cents("COCA-COLA 1.50"))
    }

    @Test
    fun rejectsTextThatIsNotOneAmount() {
        listOf("", "-", ".", "abc", "1-2", "12345678901234567890").forEach { assertNull(it, cents(it)) }
    }

    @Test
    fun sanitizesTypingAndFlagsInvalidInput() {
        assertEquals("12.5", MoneyUtils.sanitizeAmountInput("1a2.5-"))
        assertEquals("5", MoneyUtils.sanitizeAmountInput("-5"))
        assertEquals("-5", MoneyUtils.sanitizeAmountInput("-5", allowNegative = true))
        assertTrue(MoneyUtils.isAcceptableAmount(""))
        assertFalse(MoneyUtils.isAcceptableAmount("."))
    }
}
