package com.example.myhealth.validation

import java.math.BigDecimal

/** Limits apply to the resulting edit, including paste and selection replacement. */
object NumericText {
    const val MAX_VALUE = "2147483647"
    const val FRACTION_DIGITS = 6
    @JvmStatic fun accepts(text: String, decimal: Boolean): Boolean {
        if (text.isEmpty()) return true
        if (text.length > if (decimal) 17 else 10) return false
        if (!(if (decimal) Regex("[0-9]*(?:[.,][0-9]{0,6})?") else Regex("[0-9]+" )).matches(text)) return false
        val number = text.replace(',', '.').trimEnd('.')
        if (number.isEmpty()) return decimal
        return number.toBigDecimalOrNull()?.let { it <= BigDecimal(MAX_VALUE) } == true
    }
}
