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
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;

import com.example.myhealth.R;
import com.example.myhealth.models.FoodItem;
import com.example.myhealth.models.NutrientsResponse;
import com.example.myhealth.network.ApiClient;
import com.github.mikephil.charting.charts.PieChart;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.PercentFormatter;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class DiaryFragment extends Fragment {
    private static final int REQ_DIARY = 100;
    private static final String DAY_PICKER = "diary-day";
    private static final String RANGE_PICKER = "diary-range";

    private TextView tvDescriptionMorning, tvDescriptionLunch, tvDescriptionDinner;
    private LinearLayout mealEntriesMorning, mealEntriesLunch, mealEntriesDinner;
    private TextView mealSummaryMorning, mealSummaryLunch, mealSummaryDinner;
    private TextView nutrientsCalories, nutrientsValues;
    private MaterialButton diaryDate, diaryToday, diaryRetry, nutrientsDateRange, nutrientsRetry;
    private Spinner timeForDishTv;
    private PieChart nutrientsPieChart;

    private LocalDate selectedDate = LocalDate.now();
    private boolean followsToday = true;
    private java.time.ZoneId viewingZone = java.time.ZoneId.systemDefault();
    private int summaryPreset;
    private LocalDate customFrom = selectedDate, customTo = selectedDate;
    private final List<Call<?>> foodCalls = new ArrayList<>();
    private final Set<Integer> deletingIds = new HashSet<>();
    private Call<NutrientsResponse> nutrientsCall;
    private int foodRequest, nutrientsRequest;
    private com.example.myhealth.ui.paging.PagedCollection<FoodIntakeItem> pages;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        if (state != null) {
            selectedDate = LocalDate.parse(state.getString("diaryDate", LocalDate.now().toString()));
            followsToday = state.getBoolean("followToday", false);
            summaryPreset = state.getInt("summaryPreset", 0);
            customFrom = LocalDate.parse(state.getString("summaryFrom", selectedDate.toString()));
            customTo = LocalDate.parse(state.getString("summaryTo", selectedDate.toString()));
        }
        if (followsToday) selectedDate = LocalDate.now();
        View view = inflater.inflate(R.layout.fragment_diary, container, false);
        tvDescriptionMorning = view.findViewById(R.id.tvDescriptionMorning);
        tvDescriptionLunch = view.findViewById(R.id.tvDescriptionLunch);
        tvDescriptionDinner = view.findViewById(R.id.tvDescriptionDinner);
        mealEntriesMorning = view.findViewById(R.id.mealEntriesMorning);
        mealEntriesLunch = view.findViewById(R.id.mealEntriesLunch);
        mealEntriesDinner = view.findViewById(R.id.mealEntriesDinner);
        mealSummaryMorning = view.findViewById(R.id.mealSummaryMorning);
        mealSummaryLunch = view.findViewById(R.id.mealSummaryLunch);
        mealSummaryDinner = view.findViewById(R.id.mealSummaryDinner);
        diaryDate = view.findViewById(R.id.diaryDate);
        diaryToday = view.findViewById(R.id.diaryToday);
        diaryRetry = view.findViewById(R.id.diaryRetry);
        nutrientsDateRange = view.findViewById(R.id.nutrientsDateRange);
        nutrientsCalories = view.findViewById(R.id.nutrientsCalories);
        nutrientsValues = view.findViewById(R.id.nutrientsValues);
        nutrientsRetry = view.findViewById(R.id.nutrientsRetry);
        timeForDishTv = view.findViewById(R.id.timeForDishTv);
        nutrientsPieChart = view.findViewById(R.id.nutrientsPieChart);
        com.example.myhealth.ui.ChartAppearance.apply(nutrientsPieChart);
        nutrientsPieChart.setNoDataText(getString(R.string.diary_no_nutrients));

        view.findViewById(R.id.diaryPreviousDay).setOnClickListener(v -> selectDate(selectedDate.minusDays(1)));
        view.findViewById(R.id.diaryNextDay).setOnClickListener(v -> selectDate(selectedDate.plusDays(1)));
        diaryDate.setOnClickListener(v -> showDayPicker());
        diaryToday.setOnClickListener(v -> selectDate(LocalDate.now()));
        diaryRetry.setOnClickListener(v -> loadFoodIntake());
        nutrientsDateRange.setOnClickListener(v -> showRangePicker());
        nutrientsRetry.setOnClickListener(v -> loadNutrients());
        view.findViewById(R.id.btnAddMorning).setOnClickListener(v -> openAddMeal("breakfast"));
        view.findViewById(R.id.btnAddLunch).setOnClickListener(v -> openAddMeal("lunch"));
        view.findViewById(R.id.btnAddDinner).setOnClickListener(v -> openAddMeal("dinner"));
        setupPeriodSpinner();
        updateDateControls();
        pages=com.example.myhealth.ui.paging.PagedCollection.allPages("food-intake",FoodIntakeItem.class,result->{
            int request=++foodRequest;
            for(Call<?> call:foodCalls)call.cancel();foodCalls.clear();
            diaryRetry.setVisibility(View.GONE);
            for(LinearLayout entries:new LinearLayout[]{mealEntriesMorning,mealEntriesLunch,mealEntriesDinner})entries.removeAllViews();
            if(result.loading){
                for(TextView description:new TextView[]{tvDescriptionMorning,tvDescriptionLunch,tvDescriptionDinner}){
                    description.setVisibility(View.VISIBLE);description.setText(R.string.diary_loading);
                }
                setMealSummaryStatus(R.string.nutrition_meal_loading);
            }else if(result.failed){foodLoadFailed();}
            else{
                showEntries(mealEntriesMorning,tvDescriptionMorning,"breakfast",result.rows);
                showEntries(mealEntriesLunch,tvDescriptionLunch,"lunch",result.rows);
                showEntries(mealEntriesDinner,tvDescriptionDinner,"dinner",result.rows);
                loadMealNutrition(result.rows,token(),request);
            }
        });
        loadFoodIntake();
        loadNutrients();
        return view;
    }

    @Override
    @SuppressWarnings("unchecked")
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        com.example.myhealth.time.DayChangeObserver.bind(this, () -> {
            java.time.ZoneId zone = java.time.ZoneId.systemDefault();
            LocalDate today = LocalDate.now(zone);
            boolean zoneChanged = !zone.equals(viewingZone);
            viewingZone = zone;
            if (followsToday && !selectedDate.equals(today)) selectDate(today);
            else if (zoneChanged) { updateDateControls(); loadFoodIntake(); loadNutrients(); }
            else updateDateControls();
        });
        // Reconnect listeners when an open picker is restored after rotation.
        Fragment day = getChildFragmentManager().findFragmentByTag(DAY_PICKER);
        if (day instanceof MaterialDatePicker) attachDayPicker((MaterialDatePicker<Long>) day);
        Fragment range = getChildFragmentManager().findFragmentByTag(RANGE_PICKER);
        if (range instanceof MaterialDatePicker) attachRangePicker((MaterialDatePicker<Pair<Long, Long>>) range);
    }

    private void setupPeriodSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item,
                new String[]{getString(R.string.diary_day), getString(R.string.diary_week),
                        getString(R.string.diary_month), getString(R.string.diary_custom_period)});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        timeForDishTv.setAdapter(adapter);
        timeForDishTv.setSelection(summaryPreset);
        timeForDishTv.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position == summaryPreset) return;
                if (position == 3) {
                    showRangePicker();
                } else {
                    summaryPreset = position;
                    updateDateControls();
                    loadNutrients();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
    }

    private LocalDate summaryFrom() {
        return summaryPreset == 3 ? customFrom : DiaryDates.rangeStart(selectedDate, summaryPreset);
    }

    private LocalDate summaryTo() {
        return summaryPreset == 3 ? customTo : selectedDate;
    }

    private void updateDateControls() {
        diaryDate.setText(DiaryDates.display(selectedDate));
        diaryDate.setContentDescription(getString(R.string.diary_entry_date, DiaryDates.display(selectedDate)));
        diaryToday.setEnabled(!selectedDate.equals(LocalDate.now()));
        nutrientsDateRange.setText(getString(R.string.diary_period_dates,
                DiaryDates.display(summaryFrom()), DiaryDates.display(summaryTo())));
    }

    private void selectDate(LocalDate date) {
        followsToday = date.equals(LocalDate.now());
        if (date.equals(selectedDate)) return;
        selectedDate = date;
        updateDateControls();
        loadFoodIntake();
        if (summaryPreset != 3) loadNutrients();
    }

    private void showDayPicker() {
        if (getChildFragmentManager().findFragmentByTag(DAY_PICKER) != null) return;
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.diary_choose_date)
                .setSelection(DiaryDates.pickerValue(selectedDate)).build();
        attachDayPicker(picker);
        picker.show(getChildFragmentManager(), DAY_PICKER);
    }

    private void attachDayPicker(MaterialDatePicker<Long> picker) {
        picker.clearOnPositiveButtonClickListeners();
        picker.addOnPositiveButtonClickListener(value -> selectDate(DiaryDates.fromPicker(value)));
    }

    private void showRangePicker() {
        if (getChildFragmentManager().findFragmentByTag(RANGE_PICKER) != null) return;
        MaterialDatePicker<Pair<Long, Long>> picker = MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.diary_choose_period)
                .setSelection(new Pair<>(DiaryDates.pickerValue(summaryFrom()), DiaryDates.pickerValue(summaryTo())))
                .build();
        attachRangePicker(picker);
        picker.show(getChildFragmentManager(), RANGE_PICKER);
    }

    private void attachRangePicker(MaterialDatePicker<Pair<Long, Long>> picker) {
        picker.clearOnPositiveButtonClickListeners();
        picker.clearOnDismissListeners();
        picker.addOnPositiveButtonClickListener(value -> {
            if (value.first == null || value.second == null) return;
            customFrom = DiaryDates.fromPicker(value.first);
            customTo = DiaryDates.fromPicker(value.second);
            summaryPreset = 3;
            timeForDishTv.setSelection(summaryPreset);
            updateDateControls();
            loadNutrients();
        });
        picker.addOnDismissListener(dialog -> {
            if (getView() != null) timeForDishTv.setSelection(summaryPreset);
        });
    }

    private void openAddMeal(String mealType) {
        Intent intent = new Intent(requireContext(), AddMealActivity.class);
        intent.putExtra("meal_type", mealType);
        intent.putExtra(DiaryDates.EXTRA_DATE, selectedDate.toString());
        startActivityForResult(intent, REQ_DIARY);
    }

    private void confirmDelete(FoodIntakeItem item) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.diary_delete_entry_title)
                .setMessage(getString(R.string.diary_delete_entry_message, item.getFoodName(), item.getAmount(),
                        DiaryDates.display(item.getDate() == null ? selectedDate : LocalDate.parse(item.getDate()))))
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.diary_delete, (dialog, which) -> deleteEntry(item.getId()))
                .show();
    }

    private void deleteEntry(int id) {
        if (!deletingIds.add(id)) return;
        String token = token();
        if (token == null) { deletingIds.remove(id); return; }
        ApiClient.getApiService().deleteFoodIntakeById("Bearer " + token, id).enqueue(new Callback<Void>() {
            @Override public void onResponse(Call<Void> call, Response<Void> response) {
                deletingIds.remove(id);
                if (!isAdded() || getView() == null) return;
                if (response.isSuccessful() || response.code() == 404) {
                    Toast.makeText(requireContext(), R.string.diary_entry_deleted, Toast.LENGTH_SHORT).show();
                    loadFoodIntake();
                    loadNutrients();
                } else deleteFailed();
            }
            @Override public void onFailure(Call<Void> call, Throwable error) {
                deletingIds.remove(id);
                if (isAdded() && getView() != null) deleteFailed();
            }
        });
    }

    private void deleteFailed() {
        Toast.makeText(requireContext(), R.string.diary_delete_failed, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_DIARY && resultCode == Activity.RESULT_OK && getView() != null) {
            loadFoodIntake();
            loadNutrients();
        }
    }

    private String token() {
        return requireContext().getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", null);
    }

    private void loadFoodIntake() {
        pages.reset(java.util.Collections.singletonMap("date",selectedDate.toString()));
    }

    private void showEntries(LinearLayout container, TextView empty, String type, List<FoodIntakeItem> items) {
        for (FoodIntakeItem item : items) {
            if (!type.equals(item.getType())) continue;
            View row = getLayoutInflater().inflate(R.layout.item_food_intake, container, false);
            ((TextView) row.findViewById(R.id.foodIntakeLabel)).setText(
                    getString(R.string.diary_food_entry, item.getFoodName(), item.getAmount()));
            ImageButton delete = row.findViewById(R.id.deleteFoodIntake);
            delete.setContentDescription(getString(R.string.diary_delete_entry, item.getFoodName()));
            delete.setEnabled(!deletingIds.contains(item.getId()));
            delete.setOnClickListener(v -> confirmDelete(item));
            container.addView(row);
        }
        empty.setText(R.string.page_empty_meal);
        empty.setVisibility(container.getChildCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void foodLoadFailed() {
        diaryRetry.setVisibility(View.VISIBLE);
        for (TextView description : new TextView[]{tvDescriptionMorning, tvDescriptionLunch, tvDescriptionDinner}) {
            description.setText(R.string.request_failed);
        }
        for (TextView summary : new TextView[]{mealSummaryMorning, mealSummaryLunch, mealSummaryDinner}) {
            summary.setVisibility(View.GONE);
        }
    }

    private boolean isCurrentFoodRequest(int request) {
        return request == foodRequest && isAdded() && getView() != null;
    }

    private void setMealSummaryStatus(int message) {
        for (TextView summary : new TextView[]{mealSummaryMorning, mealSummaryLunch, mealSummaryDinner}) {
            summary.setVisibility(View.VISIBLE);
            summary.setText(message);
        }
    }

    private void loadMealNutrition(List<FoodIntakeItem> items, String token, int request) {
        Map<Integer, FoodItem> foods = new HashMap<>();
        Set<Integer> failed = new HashSet<>();
        Set<Integer> ids = new HashSet<>();
        for (FoodIntakeItem item : items) ids.add(item.getFoodId());
        showMealNutrition(items, foods, failed);
        for (int id : ids) {
            Call<FoodItem> call = ApiClient.getApiService().getFoodById(id, "Bearer " + token);
            foodCalls.add(call);
            call.enqueue(new Callback<FoodItem>() {
                @Override public void onResponse(Call<FoodItem> call, Response<FoodItem> response) {
                    if (!isCurrentFoodRequest(request)) return;
                    if (response.isSuccessful() && response.body() != null) foods.put(id, response.body());
                    else failed.add(id);
                    showMealNutrition(items, foods, failed);
                }
                @Override public void onFailure(Call<FoodItem> call, Throwable error) {
                    if (!isCurrentFoodRequest(request) || call.isCanceled()) return;
                    failed.add(id);
                    showMealNutrition(items, foods, failed);
                }
            });
        }
    }

    private void showMealNutrition(List<FoodIntakeItem> items, Map<Integer, FoodItem> foods, Set<Integer> failed) {
        showMealNutrition(mealSummaryMorning, "breakfast", items, foods, failed);
        showMealNutrition(mealSummaryLunch, "lunch", items, foods, failed);
        showMealNutrition(mealSummaryDinner, "dinner", items, foods, failed);
    }

    private void showMealNutrition(TextView summary, String type, List<FoodIntakeItem> items,
                                   Map<Integer, FoodItem> foods, Set<Integer> failed) {
        boolean hasItems = false, hasFailure = false;
        for (FoodIntakeItem item : items) {
            if (type.equals(item.getType())) {
                hasItems = true;
                hasFailure |= failed.contains(item.getFoodId());
            }
        }
        summary.setVisibility(hasItems ? View.VISIBLE : View.GONE);
        if (!hasItems) return;
        NutritionTotals totals = NutritionTotals.meal(items, foods, type);
        if (totals == null) {
            summary.setText(hasFailure ? R.string.nutrition_meal_unavailable : R.string.nutrition_meal_loading);
        } else {
            summary.setText(getString(R.string.nutrition_page_summary,getString(R.string.nutrition_meal_summary,
                    NutritionTotals.calories(totals.calories), NutritionTotals.number(totals.proteins),
                    NutritionTotals.number(totals.fats), NutritionTotals.number(totals.carbohydrates))));
        }
    }

    private void loadNutrients() {
        int request = ++nutrientsRequest;
        if (nutrientsCall != null) nutrientsCall.cancel();
        nutrientsPieChart.clear();
        nutrientsPieChart.invalidate();
        nutrientsValues.setText("");
        nutrientsCalories.setText(R.string.diary_nutrients_loading);
        nutrientsRetry.setVisibility(View.GONE);
        String token = token();
        if (token == null) { nutrientsFailed(); return; }
        nutrientsCall = ApiClient.getApiService().getNutrientsForDates("Bearer " + token,
                summaryFrom().toString(), summaryTo().toString());
        nutrientsCall.enqueue(new Callback<NutrientsResponse>() {
            @Override public void onResponse(Call<NutrientsResponse> call, Response<NutrientsResponse> response) {
                if (!isCurrentNutrientsRequest(request)) return;
                if (!response.isSuccessful() || response.body() == null) { nutrientsFailed(); return; }
                NutrientsResponse data = response.body();
                if (data.getTotalCalories() == null) nutrientsCalories.setText(R.string.diary_calories_unavailable);
                else nutrientsCalories.setText(getString(R.string.diary_period_calories, data.getTotalCalories()));
                nutrientsValues.setText(getString(R.string.diary_nutrients_values,
                        NutritionTotals.number(data.getTotalProteins()), NutritionTotals.number(data.getTotalFats()),
                        NutritionTotals.number(data.getTotalCarbohydrates())));
                List<PieEntry> entries = new ArrayList<>();
                if (data.getTotalProteins() > 0) entries.add(new PieEntry(data.getTotalProteins(), getString(R.string.protein)));
                if (data.getTotalFats() > 0) entries.add(new PieEntry(data.getTotalFats(), getString(R.string.fats)));
                if (data.getTotalCarbohydrates() > 0) entries.add(new PieEntry(data.getTotalCarbohydrates(), getString(R.string.carbonites)));
                if (entries.isEmpty()) return;
                PieDataSet set = new PieDataSet(entries, "");
                List<Integer> colors = new ArrayList<>();
                if (data.getTotalProteins() > 0) colors.add(ContextCompat.getColor(requireContext(), R.color.protein_color));
                if (data.getTotalFats() > 0) colors.add(ContextCompat.getColor(requireContext(), R.color.fat_color));
                if (data.getTotalCarbohydrates() > 0) colors.add(ContextCompat.getColor(requireContext(), R.color.carb_color));
                set.setColors(colors);
                set.setValueTextSize(14f);
                set.setSliceSpace(3f);
                PieData pie = new PieData(set);
                pie.setValueFormatter(new PercentFormatter(nutrientsPieChart));
                nutrientsPieChart.setUsePercentValues(true);
                nutrientsPieChart.setData(pie);
                com.example.myhealth.ui.ChartAppearance.apply(nutrientsPieChart);
                nutrientsPieChart.animateY(500);
                nutrientsPieChart.invalidate();
            }
            @Override public void onFailure(Call<NutrientsResponse> call, Throwable error) {
                if (isCurrentNutrientsRequest(request) && !call.isCanceled()) nutrientsFailed();
            }
        });
    }

    private boolean isCurrentNutrientsRequest(int request) {
        return request == nutrientsRequest && isAdded() && getView() != null;
    }

    private void nutrientsFailed() {
        nutrientsCalories.setText(R.string.request_failed);
        nutrientsValues.setText("");
        nutrientsRetry.setVisibility(View.VISIBLE);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("diaryDate", selectedDate.toString());
        state.putBoolean("followToday", followsToday);
        state.putInt("summaryPreset", summaryPreset);
        state.putString("summaryFrom", customFrom.toString());
        state.putString("summaryTo", customTo.toString());
    }

    @Override
    public void onDestroyView() {
        if(pages!=null)pages.cancel();
        foodRequest++;
        nutrientsRequest++;
        for (Call<?> call : foodCalls) call.cancel();
        foodCalls.clear();
        if (nutrientsCall != null) nutrientsCall.cancel();
        super.onDestroyView();
    }
}
