package com.example.myhealth.ui.activity;

import org.junit.Test;
import static org.junit.Assert.*;

public class BmiTest {
    @Test
    public void categoriesIncludeTheirDisplayedBoundaryValues() {
        double[] values = {18.4, 18.5, 24.9, 25, 29.9, 30, 34.9, 35, 39.9, 40, 45};
        Bmi.Category[] expected = {Bmi.Category.UNDERWEIGHT, Bmi.Category.NORMAL, Bmi.Category.NORMAL,
                Bmi.Category.OVERWEIGHT, Bmi.Category.OVERWEIGHT, Bmi.Category.OBESITY_I, Bmi.Category.OBESITY_I,
                Bmi.Category.OBESITY_II, Bmi.Category.OBESITY_II, Bmi.Category.OBESITY_III, Bmi.Category.OBESITY_III};
        for (int i = 0; i < values.length; i++) assertEquals(expected[i], Bmi.category(values[i]));
    }

    @Test
    public void calculationUsesHeightInMetersAndKeepsCategoryConsistentWithRounding() {
        assertEquals(22.4, Bmi.calculate(72.5, 180), 0);
        assertEquals(25, Bmi.calculate(100, 200), 0);
        assertEquals(25, Bmi.rounded(24.95), 0);
        assertEquals(Bmi.Category.OVERWEIGHT, Bmi.category(24.95));
        assertEquals(Bmi.Category.OBESITY_III, Bmi.category(39.95));
        assertEquals(Bmi.Category.UNDERWEIGHT, Bmi.category(Bmi.calculate(0.1, 200)));
    }

    @Test
    public void invalidWeightOrHeightCannotProduceAnApparentlyValidBmi() {
        for (double weight : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> Bmi.calculate(weight, 180));
        }
        assertThrows(IllegalArgumentException.class, () -> Bmi.calculate(72.5, 0));
    }
}
