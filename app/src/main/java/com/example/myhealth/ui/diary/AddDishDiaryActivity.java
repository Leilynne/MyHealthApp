package com.example.myhealth.ui.diary;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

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

    private int foodId = -1;
    private String mealType;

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

        Intent intent = getIntent();
        if (intent != null) {
            foodId = intent.getIntExtra("food_id", -1);
            mealType = intent.getStringExtra("meal_type");
        }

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

        ApiClient.getApiService()
                .getFoodById(id, "Bearer " + token)
                .enqueue(new Callback<FoodItem>() {
                    @Override
                    public void onResponse(Call<FoodItem> call, Response<FoodItem> response) {
                        if (!response.isSuccessful() || response.body() == null) {
                            Toast.makeText(AddDishDiaryActivity.this,
                                    "Ошибка загрузки блюда", Toast.LENGTH_SHORT).show();
                            return;
                        }

                        FoodItem food = response.body();

                        nameDish.setText(food.getName());
                        caloriesValue.setText(String.valueOf(food.getCalories()));
                        fatsValue.setText(String.valueOf(food.getFats()));
                        proteinsValue.setText(String.valueOf(food.getProteins()));
                        carbsValue.setText(String.valueOf(food.getCarbohydrates()));
                    }

                    @Override
                    public void onFailure(Call<FoodItem> call, Throwable t) {
                        Toast.makeText(AddDishDiaryActivity.this,
                                "Ошибка сети", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void saveFoodIntake() {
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

        AddFoodIntakeRequest body = new AddFoodIntakeRequest(mealType, foodId, amount);

        saveNewDish.setEnabled(false);
        ApiClient.getApiService()
                .addFoodIntake("Bearer " + token, body)
                .enqueue(new Callback<FoodIntakeResponse>() {
                    @Override
                    public void onResponse(Call<FoodIntakeResponse> call, Response<FoodIntakeResponse> response) {
                        saveNewDish.setEnabled(true);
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
                        saveNewDish.setEnabled(true);
                        Toast.makeText(AddDishDiaryActivity.this,
                                "Ошибка сети", Toast.LENGTH_SHORT).show();
                    }
                });
    }
}
