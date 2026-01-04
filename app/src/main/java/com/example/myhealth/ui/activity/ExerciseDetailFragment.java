package com.example.myhealth.ui.activity;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.example.myhealth.R;
import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ExerciseDetailFragment extends Fragment {

    private int exerciseId;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.card_exercise, container, false);

        // Получаем ID упражнения из аргументов
        Bundle args = getArguments();
        if (args == null || !args.containsKey("exerciseId")) {
            throw new IllegalArgumentException("Exercise ID must be passed to ExerciseDetailFragment");
        }
        exerciseId = args.getInt("exerciseId");

        TextView name = view.findViewById(R.id.nameExercise);
        EditText description = view.findViewById(R.id.viewDiscription);
        NumberPicker hoursPicker = view.findViewById(R.id.hoursPicker);
        NumberPicker minutesPicker = view.findViewById(R.id.minutesPicker);
        Button saveBtn = view.findViewById(R.id.saveExercise);

        // Настройка редактируемых NumberPicker
        setupNumberPicker(hoursPicker, 0, 23);
        setupNumberPicker(minutesPicker, 0, 59);

        // Загружаем данные упражнения с API
        ExerciseRepository repository = new ExerciseRepository(requireContext(), ApiClient.getApiService());
        Call<ExerciseDetailResponse> call = repository.getExerciseById(exerciseId);
        if (call != null) {
            call.enqueue(new Callback<ExerciseDetailResponse>() {
                @Override
                public void onResponse(Call<ExerciseDetailResponse> call, Response<ExerciseDetailResponse> response) {
                    ExerciseDetailResponse body = response.body();
                    if (body == null) return;
                    name.setText(body.name);
                    description.setText(body.description);
                }

                @Override
                public void onFailure(Call<ExerciseDetailResponse> call, Throwable t) {}
            });
        }

        // Сохраняем выполнение упражнения
        saveBtn.setOnClickListener(v -> {
            int hours = hoursPicker.getValue();
            int minutes = minutesPicker.getValue();
            int totalMinutes = hours * 60 + minutes;

            if (totalMinutes <= 0) {
                Toast.makeText(requireContext(), "Введите длительность упражнения", Toast.LENGTH_SHORT).show();
                return;
            }

            ApiService api = ApiClient.getApiService();
            Map<String, Object> body = new HashMap<>();
            body.put("exerciseId", exerciseId);
            body.put("duration", totalMinutes);

            Call<Void> saveCall = api.addExerciseSession("Bearer " + getToken(), body);
            saveCall.enqueue(new Callback<Void>() {
                @Override
                public void onResponse(Call<Void> call, Response<Void> response) {
                    if (response.isSuccessful()) {
                        Toast.makeText(requireContext(), "Упражнение сохранено", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(requireContext(), "Ошибка: " + response.code(), Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onFailure(Call<Void> call, Throwable t) {
                    Toast.makeText(requireContext(), "Ошибка сети", Toast.LENGTH_SHORT).show();
                }
            });
        });

        return view;
    }

    private void setupNumberPicker(NumberPicker picker, int min, int max) {
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setWrapSelectorWheel(false);
        picker.setDescendantFocusability(NumberPicker.FOCUS_BEFORE_DESCENDANTS); // чтобы можно было вводить вручную
        picker.setFocusable(true);
        picker.setFocusableInTouchMode(true);
    }

    private String getToken() {
        return requireContext().getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);
    }
}
