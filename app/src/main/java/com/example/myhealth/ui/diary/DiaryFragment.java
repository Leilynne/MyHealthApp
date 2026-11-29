package com.example.myhealth.ui.diary;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.myhealth.R;
import com.example.myhealth.models.NutrientsResponse;
import com.example.myhealth.network.ApiClient;
import com.github.mikephil.charting.charts.PieChart;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.PercentFormatter;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class DiaryFragment extends Fragment {

    private static final int REQ_DIARY = 100;

    private TextView tvDescriptionMorning, tvDescriptionLunch, tvDescriptionDinner;
    private ImageButton btnAddMorning, btnAddLunch, btnAddDinner;
    private ImageButton btnDeleteMorning, btnDeleteLunch, btnDeleteDinner;
    private Spinner timeForDishTv;
    private PieChart nutrientsPieChart;

    private String currentPeriod = "day";

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_diary, container, false);

        tvDescriptionMorning = view.findViewById(R.id.tvDescriptionMorning);
        tvDescriptionLunch = view.findViewById(R.id.tvDescriptionLunch);
        tvDescriptionDinner = view.findViewById(R.id.tvDescriptionDinner);

        btnAddMorning = view.findViewById(R.id.btnAddMorning);
        btnAddLunch = view.findViewById(R.id.btnAddLunch);
        btnAddDinner = view.findViewById(R.id.btnAddDinner);

        btnDeleteMorning = view.findViewById(R.id.DeleteMorningDish);
        btnDeleteLunch = view.findViewById(R.id.deleteLunchDish);
        btnDeleteDinner = view.findViewById(R.id.deleteDinnerDish);

        timeForDishTv = view.findViewById(R.id.timeForDishTv);
        nutrientsPieChart = view.findViewById(R.id.nutrientsPieChart);
        com.example.myhealth.ui.ChartAppearance.apply(nutrientsPieChart);

        setupPeriodSpinner();
        setupButtons(view);

        loadFoodIntake();
        loadNutrients(currentPeriod);

        return view;
    }

    private void setupPeriodSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                new String[]{"День", "Неделя", "Месяц"}
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        timeForDishTv.setAdapter(adapter);

        timeForDishTv.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                currentPeriod = getSelectedPeriod();
                loadNutrients(currentPeriod);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private String getSelectedPeriod() {
        String value = (String) timeForDishTv.getSelectedItem();
        switch (value) {
            case "Неделя": return "week";
            case "Месяц": return "month";
            default: return "day";
        }
    }

    private void setupButtons(View view) {
        btnAddMorning.setOnClickListener(v -> openAddMeal("breakfast"));
        btnAddLunch.setOnClickListener(v -> openAddMeal("lunch"));
        btnAddDinner.setOnClickListener(v -> openAddMeal("dinner"));

        btnDeleteMorning.setOnClickListener(v -> deleteMeal("breakfast"));
        btnDeleteLunch.setOnClickListener(v -> deleteMeal("lunch"));
        btnDeleteDinner.setOnClickListener(v -> deleteMeal("dinner"));
    }

    private void openAddMeal(String mealType) {
        Intent intent = new Intent(requireContext(), AddMealActivity.class);
        intent.putExtra("meal_type", mealType);
        startActivityForResult(intent, REQ_DIARY);
    }

    private void deleteMeal(String mealType) {
        String token = requireContext()
                .getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);
        if (token == null) return;

        ApiClient.getApiService()
                .deleteFoodIntake("Bearer " + token, mealType)
                .enqueue(new Callback<Void>() {
                    @Override
                    public void onResponse(Call<Void> call, Response<Void> response) {
                        if (response.isSuccessful()) {
                            Toast.makeText(requireContext(), "Блюдо удалено", Toast.LENGTH_SHORT).show();
                            loadFoodIntake();
                        } else {
                            Toast.makeText(requireContext(), "Ошибка при удалении", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(Call<Void> call, Throwable t) {
                        Toast.makeText(requireContext(), "Ошибка сети", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DIARY && resultCode == Activity.RESULT_OK) {
            loadFoodIntake();
            loadNutrients(currentPeriod);
        }
    }

    private void loadFoodIntake() {
        String token = requireContext()
                .getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);
        if (token == null) return;

        ApiClient.getApiService()
                .getFoodIntake("Bearer " + token)
                .enqueue(new Callback<FoodIntakeResponse>() {
                    @Override
                    public void onResponse(Call<FoodIntakeResponse> call, Response<FoodIntakeResponse> response) {
                        if (!response.isSuccessful() || response.body() == null) return;

                        StringBuilder breakfast = new StringBuilder();
                        StringBuilder lunch = new StringBuilder();
                        StringBuilder dinner = new StringBuilder();

                        for (FoodIntakeItem item : response.body().getMember()) {
                            String text = item.getFoodName() + " " + item.getAmount() + " г\n";
                            switch (item.getType()) {
                                case "breakfast": breakfast.append(text); break;
                                case "lunch": lunch.append(text); break;
                                case "dinner": dinner.append(text); break;
                            }
                        }

                        tvDescriptionMorning.setText(breakfast.toString().trim());
                        tvDescriptionLunch.setText(lunch.toString().trim());
                        tvDescriptionDinner.setText(dinner.toString().trim());
                    }

                    @Override
                    public void onFailure(Call<FoodIntakeResponse> call, Throwable t) {}
                });
    }

    private void loadNutrients(String period) {
        String token = requireContext()
                .getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);
        if (token == null) return;

        ApiClient.getApiService()
                .getNutrients("Bearer " + token, period)
                .enqueue(new Callback<NutrientsResponse>() {
                    @Override
                    public void onResponse(Call<NutrientsResponse> call, Response<NutrientsResponse> response) {
                        if (!response.isSuccessful() || response.body() == null) return;

                        NutrientsResponse data = response.body();
                        List<PieEntry> entries = new ArrayList<>();
                        entries.add(new PieEntry(data.getTotalProteins(), getString(R.string.protein)));
                        entries.add(new PieEntry(data.getTotalFats(), getString(R.string.fats)));
                        entries.add(new PieEntry(data.getTotalCarbohydrates(), getString(R.string.carbonites)));

                        PieDataSet dataSet = new PieDataSet(entries, "");
                        dataSet.setValueTextSize(14f);
                        dataSet.setSliceSpace(3f);
                        dataSet.setColors(
                                getResources().getColor(R.color.protein_color),
                                getResources().getColor(R.color.fat_color),
                                getResources().getColor(R.color.carb_color)
                        );

                        PieData pieData = new PieData(dataSet);
                        pieData.setValueFormatter(new PercentFormatter(nutrientsPieChart));

                        nutrientsPieChart.setUsePercentValues(true);
                        nutrientsPieChart.setData(pieData);
                        com.example.myhealth.ui.ChartAppearance.apply(nutrientsPieChart);
                        nutrientsPieChart.getDescription().setEnabled(false);
                        nutrientsPieChart.animateY(800);
                        nutrientsPieChart.invalidate();
                    }

                    @Override
                    public void onFailure(Call<NutrientsResponse> call, Throwable t) {}
                });
    }
}
