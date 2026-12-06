package com.example.myhealth.ui.activity;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The displayed value and category use the same precision, so their boundaries agree. */
public final class Bmi {
    public enum Category { UNDERWEIGHT, NORMAL, OVERWEIGHT, OBESITY_I, OBESITY_II, OBESITY_III }

    private Bmi() {}

    public static double calculate(double weightKg, int heightCm) {
        if (!Double.isFinite(weightKg) || weightKg <= 0 || heightCm <= 0) throw new IllegalArgumentException();
        double meters = heightCm / 100.0;
        return rounded(weightKg / (meters * meters));
    }

    public static double rounded(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException();
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }

    public static Category category(double value) {
        double shown = rounded(value);
        if (shown < 18.5) return Category.UNDERWEIGHT;
        if (shown < 25) return Category.NORMAL;
        if (shown < 30) return Category.OVERWEIGHT;
        if (shown < 35) return Category.OBESITY_I;
        if (shown < 40) return Category.OBESITY_II;
        return Category.OBESITY_III;
    }
}
