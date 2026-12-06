package com.example.myhealth.ui.heart;

import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.myhealth.R;
import com.google.android.material.textfield.TextInputLayout;

/** Advisory thresholds for this form; warnings do not prevent recording a measurement. */
final class HeartFormWarnings {
    private final TextInputLayout pulse, systolic, diastolic;
    private final TextView pressureWarning;
    private final ColorStateList normalStroke, warningStroke;

    HeartFormWarnings(TextInputLayout pulse, TextInputLayout systolic, TextInputLayout diastolic,
                      TextView pressureWarning, Spinner arm) {
        this.pulse = pulse;
        this.systolic = systolic;
        this.diastolic = diastolic;
        this.pressureWarning = pressureWarning;
        normalStroke = ContextCompat.getColorStateList(pulse.getContext(), R.color.heart_input_stroke);
        warningStroke = ContextCompat.getColorStateList(pulse.getContext(), R.color.heart_input_warning_stroke);
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { clear(); }
            @Override public void afterTextChanged(Editable s) {}
        };
        pulse.getEditText().addTextChangedListener(watcher);
        systolic.getEditText().addTextChangedListener(watcher);
        diastolic.getEditText().addTextChangedListener(watcher);
        arm.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) { clear(); }
            @Override public void onNothingSelected(AdapterView<?> parent) { clear(); }
        });
    }

    void show() {
        clear();
        Integer heartbeat = value(pulse);
        if (heartbeat != null && (heartbeat < 50 || heartbeat > 90)) {
            pulse.setError(pulse.getContext().getString(heartbeat < 50
                    ? R.string.heart_pulse_low : R.string.heart_pulse_high));
        }
        Integer upper = value(systolic);
        Integer lower = value(diastolic);
        StringBuilder warning = new StringBuilder();
        if (upper != null && (upper < 90 || upper > 130)) {
            systolic.setBoxStrokeColorStateList(warningStroke);
            warning.append(pressureWarning.getContext().getString(upper < 90
                    ? R.string.heart_systolic_low : R.string.heart_systolic_high));
        }
        if (lower != null && (lower < 50 || lower > 90)) {
            diastolic.setBoxStrokeColorStateList(warningStroke);
            if (warning.length() > 0) warning.append('\n');
            warning.append(pressureWarning.getContext().getString(lower < 50
                    ? R.string.heart_diastolic_low : R.string.heart_diastolic_high));
        }
        pressureWarning.setText(warning);
        pressureWarning.setVisibility(warning.length() > 0 ? View.VISIBLE : View.GONE);
    }

    void clear() {
        pulse.setError(null);
        pulse.setErrorEnabled(false);
        systolic.setBoxStrokeColorStateList(normalStroke);
        diastolic.setBoxStrokeColorStateList(normalStroke);
        pressureWarning.setText("");
        pressureWarning.setVisibility(View.GONE);
    }

    private Integer value(TextInputLayout field) {
        try {
            return Integer.valueOf(field.getEditText().getText().toString().trim());
        } catch (NumberFormatException error) {
            return null; // Existing required/numeric validation handles incomplete input.
        }
    }
}
