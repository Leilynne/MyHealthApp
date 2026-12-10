package com.example.myhealth;

import static org.junit.Assert.*;

import android.view.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.myhealth.ui.registration.RegisterActivity;
import com.example.myhealth.validation.BoundedNumberEditText;
import org.junit.*;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class NumericInputUiTest {
    @Test
    public void everyNumericFormRejectsOverflowAndReplacementWithoutLosingOldText() {
        try (ActivityScenario<RegisterActivity> scenario =
                        ActivityScenario.launch(RegisterActivity.class)) {
            scenario.onActivity(activity -> {
                int[] count = {0};
                for (int layout : new int[] {R.layout.activity_registration, R.layout.edit_profile,
                             R.layout.fragment_activity, R.layout.fragment_heart,
                             R.layout.new_custom_dish, R.layout.new_custom_exercise,
                             R.layout.add_dish_diary}) {
                    visit(activity.getLayoutInflater().inflate(layout, null), count);
                }
                assertTrue(count[0] >= 12);
            });
        }
    }
    private void visit(View view, int[] count) {
        if (view instanceof BoundedNumberEditText) {
            count[0]++;
            BoundedNumberEditText field = (BoundedNumberEditText) view;
            field.setText("2147483647");
            field.getText().append("8");
            assertEquals("2147483647", field.getText().toString());
            field.getText().replace(0, field.length(), "9999999999");
            assertEquals("2147483647", field.getText().toString());
            field.getText().delete(0, field.length());
            assertEquals("", field.getText().toString());
            if ((field.getInputType() & android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0) {
                field.setText("72,123456");
                field.getText().append("7");
                assertEquals("72,123456", field.getText().toString());
                field.getText().replace(0, field.length(), "73.5");
                assertEquals("73.5", field.getText().toString());
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) visit(group.getChildAt(i), count);
        }
    }
}
