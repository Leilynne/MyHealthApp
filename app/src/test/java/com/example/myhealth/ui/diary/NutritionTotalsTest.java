package com.example.myhealth.ui.diary;

import com.example.myhealth.models.FoodItem;
import com.google.gson.Gson;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class NutritionTotalsTest {
    private FoodItem food(int calories, double proteins, double fats, double carbs) {
        FoodItem food = new FoodItem();
        food.setCalories(calories);
        food.setProteins(proteins);
        food.setFats(fats);
        food.setCarbohydrates(carbs);
        return food;
    }

    private FoodIntakeItem intake(String type, int id, int amount) {
        return new Gson().fromJson("{\"type\":\"" + type + "\",\"foodId\":" + id
                + ",\"amount\":" + amount + "}", FoodIntakeItem.class);
    }

    @Test
    public void portionScalesAllFourValuesFrom100Grams() {
        FoodItem food = food(240, 12.5, 8.2, 30);
        NutritionTotals portion = NutritionTotals.portion(food, 150);
        assertEquals(360, portion.calories, 0.00001);
        assertEquals(18.75, portion.proteins, 0.00001);
        assertEquals(12.3, portion.fats, 0.00001);
        assertEquals(45, portion.carbohydrates, 0.00001);
        assertEquals(240, food.getCalories());
        assertEquals(240, NutritionTotals.portion(food, 100).calories, 0);
    }

    @Test
    public void mealSumsMultiplePortionsAndKeepsOtherMealsSeparate() {
        Map<Integer, FoodItem> foods = new HashMap<>();
        foods.put(1, food(200, 10, 5, 25));
        foods.put(2, food(100, 2, 1, 20));
        java.util.List<FoodIntakeItem> items = Arrays.asList(intake("breakfast", 1, 150),
                intake("breakfast", 2, 250), intake("breakfast", 1, 50), intake("lunch", 1, 100));
        NutritionTotals breakfast = NutritionTotals.meal(items, foods, "breakfast");
        assertNotNull(breakfast);
        assertEquals(650, breakfast.calories, 0);
        assertEquals(25, breakfast.proteins, 0);
        assertEquals(12.5, breakfast.fats, 0);
        assertEquals(100, breakfast.carbohydrates, 0);
        assertEquals(200, NutritionTotals.meal(items, foods, "lunch").calories, 0);
        assertEquals(0, NutritionTotals.meal(items, foods, "dinner").calories, 0);
    }

    @Test
    public void roundsOnlyAfterSummingSmallPortions() {
        Map<Integer, FoodItem> foods = Collections.singletonMap(1, food(123, 1.25, 0.5, 2.5));
        NutritionTotals total = NutritionTotals.meal(Arrays.asList(intake("dinner", 1, 1),
                intake("dinner", 1, 1), intake("dinner", 1, 1)), foods, "dinner");
        assertEquals(3.69, total.calories, 0.00001);
        assertEquals(0.0375, total.proteins, 0.00001);
    }

    @Test
    public void missingProductDoesNotProduceAMisleadingPartialTotal() {
        Map<Integer, FoodItem> foods = Collections.singletonMap(1, food(200, 10, 5, 25));
        assertNull(NutritionTotals.meal(Arrays.asList(intake("breakfast", 1, 100),
                intake("breakfast", 2, 100)), foods, "breakfast"));
        assertNotNull(NutritionTotals.meal(Collections.singletonList(intake("lunch", 2, 100)), foods, "breakfast"));
    }
}
