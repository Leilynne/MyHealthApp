package com.example.myhealth.validation

import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.util.AttributeSet
import com.google.android.material.textfield.TextInputEditText

class BoundedNumberEditText @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : TextInputEditText(context, attrs) {
    init {
        val declaredType = attrs?.getAttributeIntValue("http://schemas.android.com/apk/res/android", "inputType", inputType) ?: inputType
        val decimal = declaredType and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0
        keyListener = android.text.method.DigitsKeyListener.getInstance(if (decimal) "0123456789.," else "0123456789")
        setRawInputType(declaredType)
        filters = filters.filterNot { it is InputFilter.LengthFilter }.toTypedArray() + InputFilter { source, start, end, dest, dstart, dend ->
            if (start == end) null // Always allow deletion, including legacy values outside the limits.
            else {
                val result = dest.substring(0, dstart) + source.subSequence(start, end) + dest.substring(dend)
                if (NumericText.accepts(result, decimal)) null else dest.subSequence(dstart, dend)
            }
        }
    }
}
