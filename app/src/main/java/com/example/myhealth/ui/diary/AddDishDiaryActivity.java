package com.example.myhealth.ui.diary;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.myhealth.R;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.network.ApiClient;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AddDishDiaryActivity extends AppCompatActivity {

    private TextView nameDish;
    private TextView caloriesValue;
    private TextView fatsValue;
    private TextView proteinsValue;
    private TextView carbsValue;
    private EditText editTextNumber;
    private Button saveNewDish;
    private TextView portionTitle, portionNutrition;
    private FoodItem selectedFood;
    private boolean saving;
    private Call<FoodItem> foodCall;

    private int foodId = -1;
    private String mealType;
    private LocalDate mealDate;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.add_dish_diary);

        nameDish = findViewById(R.id.nameDish);
        caloriesValue = findViewById(R.id.caloriesValue);
        fatsValue = findViewById(R.id.fatsValue);
        proteinsValue = findViewById(R.id.proteinsValue);
        carbsValue = findViewById(R.id.carbsValue);
        editTextNumber = findViewById(R.id.editTextNumber);
        saveNewDish = findViewById(R.id.saveNewDish);
        portionTitle = findViewById(R.id.portionTitle);
        portionNutrition = findViewById(R.id.portionNutrition);
        saveNewDish.setEnabled(false);
        editTextNumber.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updatePortion();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        Intent intent = getIntent();
        if (intent != null) {
            foodId = intent.getIntExtra("food_id", -1);
            mealType = intent.getStringExtra("meal_type");
        }

        String date = intent == null ? null : intent.getStringExtra(DiaryDates.EXTRA_DATE);
        try {
            mealDate = date == null ? LocalDate.now() : LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            Toast.makeText(this, R.string.diary_invalid_date, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        ((TextView) findViewById(R.id.foodDiaryDate)).setText(
                getString(R.string.diary_entry_date, DiaryDates.display(mealDate)));

        if (foodId == -1) {
            Toast.makeText(this, "Не передан id блюда", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        loadFoodById(foodId);

        saveNewDish.setOnClickListener(v -> saveFoodIntake());
    }

    private void loadFoodById(int id) {
        String token = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .getString("auth_token", null);

        if (token == null) return;

        foodCall = ApiClient.getApiService().getFoodById(id, "Bearer " + token);
        foodCall.enqueue(new Callback<FoodItem>() {
                    @Override
                    public void onResponse(Call<FoodItem> call, Response<FoodItem> response) {
                        if (isDestroyed() || isFinishing()) return;
                        if (!response.isSuccessful() || response.body() == null) {
                            portionNutrition.setText(R.string.request_failed);
                            Toast.makeText(AddDishDiaryActivity.this,
                                    "Ошибка загрузки блюда", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        FoodItem food = response.body();
                        selectedFood = food;

                        nameDish.setText(food.getName());
                        caloriesValue.setText(getString(R.string.nutrition_kcal, NutritionTotals.calories(food.getCalories())));
                        fatsValue.setText(getString(R.string.nutrition_grams, NutritionTotals.number(food.getFats())));
                        proteinsValue.setText(getString(R.string.nutrition_grams, NutritionTotals.number(food.getProteins())));
                        carbsValue.setText(getString(R.string.nutrition_grams, NutritionTotals.number(food.getCarbohydrates())));
                        updatePortion();
                    }

                    @Override
                    public void onFailure(Call<FoodItem> call, Throwable t) {
                        if (call.isCanceled() || isDestroyed() || isFinishing()) return;
                        portionNutrition.setText(R.string.request_failed);
                        Toast.makeText(AddDishDiaryActivity.this,
                                "Ошибка сети", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void updatePortion() {
        saveNewDish.setEnabled(false);
        portionTitle.setText(R.string.nutrition_your_portion);
        if (selectedFood == null) return;
        int grams;
        try {
            grams = com.example.myhealth.validation.DecimalInput.positiveInt(editTextNumber.getText().toString());
        } catch (IllegalArgumentException e) {
            portionNutrition.setText(R.string.nutrition_enter_weight);
            return;
        }
        NutritionTotals totals = NutritionTotals.portion(selectedFood, grams);
        portionTitle.setText(getString(R.string.nutrition_portion_weight, grams));
        portionNutrition.setText(getString(R.string.nutrition_portion_summary,
                NutritionTotals.calories(totals.calories), NutritionTotals.number(totals.proteins),
                NutritionTotals.number(totals.fats), NutritionTotals.number(totals.carbohydrates)));
        saveNewDish.setEnabled(!saving);
    }

    private void saveFoodIntake() {
        if (selectedFood == null || saving) return;
        String amountStr = editTextNumber.getText().toString().trim();
        if (amountStr.isEmpty()) {
            Toast.makeText(this, "Введите количество", Toast.LENGTH_SHORT).show();
            return;
        }

        int amount;
        try {
            amount = com.example.myhealth.validation.DecimalInput.positiveInt(amountStr);
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, "Неверное количество", Toast.LENGTH_SHORT).show();
            return;
        }

        String token = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .getString("auth_token", null);

        if (token == null || mealType == null) return;

        AddFoodIntakeRequest body = new AddFoodIntakeRequest(mealType, foodId, amount, mealDate.toString());

        saving = true;
        saveNewDish.setEnabled(false);
        ApiClient.getApiService()
                .addFoodIntake("Bearer " + token, body)
                .enqueue(new Callback<FoodIntakeResponse>() {
                    @Override
                    public void onResponse(Call<FoodIntakeResponse> call, Response<FoodIntakeResponse> response) {
                        if (isDestroyed() || isFinishing()) return;
                        saving = false;
                        updatePortion();
                        if (response.isSuccessful()) {
                            Toast.makeText(AddDishDiaryActivity.this,
                                    "Блюдо добавлено", Toast.LENGTH_SHORT).show();
                            setResult(RESULT_OK);
                            finish();
                        } else {
                            Toast.makeText(AddDishDiaryActivity.this,
                                    "Ошибка сохранения", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(Call<FoodIntakeResponse> call, Throwable t) {
                        if (isDestroyed() || isFinishing()) return;
                        saving = false;
                        updatePortion();
                        Toast.makeText(AddDishDiaryActivity.this,
                                "Ошибка сети", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @Override
    protected void onDestroy() {
        if (foodCall != null) foodCall.cancel();
        super.onDestroy();
    }
}
