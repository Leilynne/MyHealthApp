package com.example.myhealth.validation

import org.junit.Assert.*
import org.junit.Test

class DecimalInputTest {
    @Test fun acceptsBothDecimalSeparators() {
        assertEquals(0.1, DecimalInput.parse("0.1", true), 0.0)
        assertEquals(72.55, DecimalInput.parse(" 72,55 "), 0.0)
        assertEquals(72.0, DecimalInput.parse("72"), 0.0)
        assertEquals(0.0, DecimalInput.parse("0", true), 0.0)
    }
    @Test fun rejectsInvalidOrAmbiguousInput() {
        listOf("", " ", "NaN", "Infinity", "1e3", "-1", "1,2.3", "1 000", "1.", ".1", "0x10")
            .forEach { value -> assertThrows(value, IllegalArgumentException::class.java) { DecimalInput.parse(value, true) } }
        assertThrows(IllegalArgumentException::class.java) { DecimalInput.parse("0") }
        assertThrows(IllegalArgumentException::class.java) { DecimalInput.parse("9".repeat(400)) }
    }
    @Test fun validatesIntegerApiFieldsWithoutTruncating() {
        assertEquals(100, DecimalInput.positiveInt("100"))
        assertEquals(100, DecimalInput.positiveInt("100,0"))
        listOf("0", "1.1", "2147483648", "-1").forEach {
            assertThrows(IllegalArgumentException::class.java) { DecimalInput.positiveInt(it) }
        }
    }
    @Test fun formatsWithoutLosingFractionalPrecisionOrAddingDotZero() {
        assertEquals("72.55", DecimalInput.format(72.55))
        assertEquals("72", DecimalInput.format(72.0))
        assertEquals("0.1", DecimalInput.format(0.1))
    }
    @Test fun roundsDisplayedValuesWithoutRoundingStoredPrecision() {
        assertEquals("123.5", DecimalInput.formatRounded(123.456789, java.util.Locale.US))
        assertEquals("123,5", DecimalInput.formatRounded(123.456789, java.util.Locale.forLanguageTag("ru")))
        assertEquals("0", DecimalInput.formatRounded(0.0, java.util.Locale.US))
        assertEquals("123", DecimalInput.formatRounded(123.0, java.util.Locale.US))
        assertEquals("123.456789", DecimalInput.format(123.456789))
    }

    @Test fun displaysCaloriesAsWholeNumbersAndRoundsHalvesUp() {
        assertEquals("1098", DecimalInput.formatCalories(1098.070596, java.util.Locale.US).replace(",", ""))
        assertEquals("1099", DecimalInput.formatCalories(1098.5, java.util.Locale.US).replace(",", ""))
        assertEquals("3", DecimalInput.formatCalories(2.5, java.util.Locale.US))
        assertEquals("3", DecimalInput.formatCalories(2.5, java.util.Locale.forLanguageTag("ru")))
        assertEquals("0", DecimalInput.formatCalories(0.1, java.util.Locale.US))
        assertEquals("2.5", DecimalInput.format(2.5))
    }

}
