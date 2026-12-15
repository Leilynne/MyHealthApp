package com.example.myhealth.ui.diary;

import com.example.myhealth.models.FoodItem;

import com.example.myhealth.validation.DecimalInput;
import java.util.List;
import java.util.Map;

/** Food values are per 100 g; keep full precision until displaying the final sum. */
final class NutritionTotals {
    final double calories;
    final double proteins;
    final double fats;
    final double carbohydrates;

    private NutritionTotals(double calories, double proteins, double fats, double carbohydrates) {
        this.calories = calories;
        this.proteins = proteins;
        this.fats = fats;
        this.carbohydrates = carbohydrates;
    }

    static NutritionTotals portion(FoodItem food, double grams) {
        double factor = grams / 100.0;
        return new NutritionTotals(food.getCalories() * factor, food.getProteins() * factor,
                food.getFats() * factor, food.getCarbohydrates() * factor);
    }

    /** null means some product data is missing: never present a partial sum as the total. */
    static NutritionTotals meal(List<FoodIntakeItem> items, Map<Integer, FoodItem> foods, String type) {
        double calories = 0, proteins = 0, fats = 0, carbohydrates = 0;
        for (FoodIntakeItem item : items) {
            if (!type.equals(item.getType())) continue;
            FoodItem food = foods.get(item.getFoodId());
            if (food == null) return null;
            NutritionTotals portion = portion(food, item.getAmount());
            calories += portion.calories;
            proteins += portion.proteins;
            fats += portion.fats;
            carbohydrates += portion.carbohydrates;
        }
        return new NutritionTotals(calories, proteins, fats, carbohydrates);
    }

    static String calories(double value) {
        return DecimalInput.formatCalories(value);
    }

    static String number(double value) {
        return DecimalInput.formatRounded(value);
    }
}
