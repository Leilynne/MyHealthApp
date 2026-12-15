package com.example.myhealth.validation

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** Strict, locale-friendly parsing shared by forms. Never silently replaces invalid input with zero. */
object DecimalInput {
    private val decimal = Regex("[0-9]+(?:[.,][0-9]+)?")

    @JvmStatic
    @JvmOverloads
    fun parse(text: String, allowZero: Boolean = false): Double {
        val normalized = text.trim()
        require(decimal.matches(normalized)) { "Введите число, например 72,5" }
        val value = normalized.replace(',', '.').toDouble()
        require(value.isFinite() && (value > 0 || allowZero && value == 0.0)) {
            if (allowZero) "Введите число от 0" else "Введите число больше 0"
        }
        return value
    }

    @JvmStatic
    fun positiveInt(text: String): Int {
        val value = parse(text)
        require(value <= Int.MAX_VALUE && value % 1.0 == 0.0) { "Введите целое число больше 0" }
        return value.toInt()
    }

    /** Round only for display; keep the original value for storage and calculations. */
    @JvmStatic
    @JvmOverloads
    fun formatRounded(value: Double, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = 1
            minimumFractionDigits = 0
        }.format(value)

    /** Calories are whole numbers in the UI, including half values rounded up. */
    @JvmStatic
    @JvmOverloads
    fun formatCalories(value: Double, locale: Locale = Locale.getDefault()): String =
        NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = 0
            roundingMode = RoundingMode.HALF_UP
        }.format(value)

    @JvmStatic
    fun format(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
}
