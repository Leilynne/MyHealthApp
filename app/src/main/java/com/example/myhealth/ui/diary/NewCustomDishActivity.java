package com.example.myhealth.ui.diary;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myhealth.R;
import com.example.myhealth.models.BrandResponse;
import com.example.myhealth.models.CategoryResponse;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.FoodRequest;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.notification.RetrofitClient;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class NewCustomDishActivity extends AppCompatActivity {

    private Spinner brandSpinner, categorySpinner;
    private EditText nameDish, caloriesInput, proteinsInput, fatsInput, carbsInput;
    private Button saveButton;

    private ApiService apiService;
    private Map<String, Integer> brandMap = new HashMap<>();
    private Map<String, Integer> categoryMap = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.new_custom_dish);

        brandSpinner = findViewById(R.id.brandSpinner);
        categorySpinner = findViewById(R.id.categorySpinner);

        nameDish = findViewById(R.id.nameDish);
        caloriesInput = findViewById(R.id.caloriesInput);
        proteinsInput = findViewById(R.id.proteinsInput);
        fatsInput = findViewById(R.id.fatsInput);
        carbsInput = findViewById(R.id.carbsInput);

        saveButton = findViewById(R.id.saveNewCustomDish);

        apiService = RetrofitClient.getApiService();

        String token = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .getString("auth_token", null);
        if (token == null) {
            Toast.makeText(this, "Не найден токен авторизации", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        String bearerToken = "Bearer " + token;

        loadBrands(bearerToken);
        loadCategories(bearerToken);

        saveButton.setOnClickListener(v -> saveNewDish(bearerToken));
    }

    private void loadBrands(String token) {
        apiService.getBrands(token).enqueue(new Callback<BrandResponse>() {
            @Override
            public void onResponse(Call<BrandResponse> call, Response<BrandResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    List<String> names = new ArrayList<>();
                    brandMap.clear();
                    for (BrandResponse.Member m : response.body().member) {
                        names.add(m.name);
                        brandMap.put(m.name, m.id);
                    }
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(NewCustomDishActivity.this,
                            android.R.layout.simple_spinner_item, names);
                    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                    brandSpinner.setAdapter(adapter);
                }
            }

            @Override
            public void onFailure(Call<BrandResponse> call, Throwable t) {
                Toast.makeText(NewCustomDishActivity.this, "Ошибка загрузки брендов", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadCategories(String token) {
        apiService.getCategories(token).enqueue(new Callback<CategoryResponse>() {
            @Override
            public void onResponse(Call<CategoryResponse> call, Response<CategoryResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    List<String> names = new ArrayList<>();
                    categoryMap.clear();
                    for (CategoryResponse.Member m : response.body().member) {
                        names.add(m.name);
                        categoryMap.put(m.name, m.id);
                    }
                    ArrayAdapter<String> adapter = new ArrayAdapter<>(NewCustomDishActivity.this,
                            android.R.layout.simple_spinner_item, names);
                    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                    categorySpinner.setAdapter(adapter);
                }
            }

            @Override
            public void onFailure(Call<CategoryResponse> call, Throwable t) {
                Toast.makeText(NewCustomDishActivity.this, "Ошибка загрузки категорий", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void saveNewDish(String token) {
        String name = nameDish.getText().toString().trim();
        int calories = parseInt(caloriesInput.getText().toString());
        int proteins = parseInt(proteinsInput.getText().toString());
        int fats = parseInt(fatsInput.getText().toString());
        int carbs = parseInt(carbsInput.getText().toString());

        String selectedBrand = (String) brandSpinner.getSelectedItem();
        String selectedCategory = (String) categorySpinner.getSelectedItem();

        int brandId = brandMap.getOrDefault(selectedBrand, 0);
        int categoryId = categoryMap.getOrDefault(selectedCategory, 0);

        if (name.isEmpty() || brandId == 0 || categoryId == 0) {
            Toast.makeText(this, "Заполните все поля", Toast.LENGTH_SHORT).show();
            return;
        }

        FoodRequest request = new FoodRequest(
                name,
                "",
                proteins,
                fats,
                carbs,
                calories,
                brandId,
                categoryId
        );

        apiService.createFood(token, request).enqueue(new Callback<FoodItem>() {
            @Override
            public void onResponse(Call<FoodItem> call, Response<FoodItem> response) {
                if (response.isSuccessful() && response.body() != null) {
                    FoodItem food = response.body();

                    // Передаем все данные в карточку AddDishDiaryActivity
                    Intent intent = new Intent(NewCustomDishActivity.this, AddMealActivity.class);
                    intent.putExtra("food_id", food.getId());
                    intent.putExtra("food_name", food.getName());
                    intent.putExtra("food_calories", food.getCalories());
                    intent.putExtra("food_fats", food.getFats());
                    intent.putExtra("food_proteins", food.getProteins());
                    intent.putExtra("food_carbs", food.getCarbohydrates());
                    startActivity(intent);
                    finish();
                }
            }

            @Override
            public void onFailure(Call<FoodItem> call, Throwable t) {
                Toast.makeText(NewCustomDishActivity.this, "Ошибка при сохранении", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int parseInt(String s) {
        try { return Integer.parseInt(s); }
        catch (NumberFormatException e) { return 0; }
    }
}
