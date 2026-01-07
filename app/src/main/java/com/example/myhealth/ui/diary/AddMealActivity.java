package com.example.myhealth.ui.diary;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.FoodListResponse;
import com.example.myhealth.network.ApiClient;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AddMealActivity extends AppCompatActivity {

    private RecyclerView rvDishes;
    private EditText etSearch;
    private Button toAddDish;

    private DishAdapter adapter;
    private String mealType;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.add_meal);

        rvDishes = findViewById(R.id.rvDishes);
        etSearch = findViewById(R.id.etSearch);
        toAddDish = findViewById(R.id.ToAddDish);

        mealType = getIntent().getStringExtra("meal_type");

        rvDishes.setLayoutManager(new LinearLayoutManager(this));
        adapter = new DishAdapter(this, dish -> {
            Intent intent = new Intent(AddMealActivity.this, AddDishDiaryActivity.class);
            intent.putExtra("food_id", dish.getId());
            intent.putExtra("meal_type", mealType);
            startActivityForResult(intent, 102); // код запроса для AddDishDiaryActivity
        });

        Button toAddDishBtn = findViewById(R.id.ToAddDish);
        toAddDishBtn.setOnClickListener(v -> {
            Intent intent = new Intent(this, NewCustomDishActivity.class);
            startActivity(intent);
        });


        rvDishes.setAdapter(adapter);

        loadFoodList();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == 102 && resultCode == RESULT_OK) {
            setResult(RESULT_OK); // прокидываем результат обратно в DiaryFragment
            finish();
        }
    }


    private void loadFoodList() {
        String token = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .getString("auth_token", "");

        ApiClient.getApiService()
                .getAllFood("Bearer " + token)
                .enqueue(new Callback<FoodListResponse>() {
                    @Override
                    public void onResponse(Call<FoodListResponse> call, Response<FoodListResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            List<FoodItem> foods = response.body().getMember();
                            adapter.setData(foods);
                        }
                    }

                    @Override
                    public void onFailure(Call<FoodListResponse> call, Throwable t) { }
                });
    }
}
