package com.example.myhealth.validation

import org.junit.Assert.*
import org.junit.Test

class NumericTextTest {
    @Test fun integerStorageBoundaryIsEnforcedBeforeParsing() {
        assertTrue(NumericText.accepts("2147483647", false))
        assertFalse(NumericText.accepts("2147483648", false))
        assertFalse(NumericText.accepts("9".repeat(300), false))
        assertFalse(NumericText.accepts("12.5", false))
    }
    @Test fun fractionalInputAcceptsBothSeparatorsAndIntermediateEdits() {
        listOf("", "0", "0,", "72.5", "72,123456", "2147483647.000000").forEach { assertTrue(it, NumericText.accepts(it, true)) }
        listOf("2147483647.000001", "72,1234567", "1.2,3", "-1", "NaN", "Infinity", "1e9").forEach { assertFalse(it, NumericText.accepts(it, true)) }
    }
}
