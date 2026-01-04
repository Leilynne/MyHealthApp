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
import androidx.navigation.fragment.NavHostFragment;

import com.example.myhealth.R;
import com.example.myhealth.models.ExerciseDetailResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class NewCustomExerciseFragment extends Fragment {

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.new_custom_exercise, container, false);

        EditText nameField = view.findViewById(R.id.neeExercise);
        EditText descriptionField = view.findViewById(R.id.editTextTextMultiLine);
        EditText kcalField = view.findViewById(R.id.editTextNumber2);
        Button saveBtn = view.findViewById(R.id.saveNewExercise);

        // Настройка NumberPicker

        saveBtn.setOnClickListener(v -> {
            String name = nameField.getText().toString().trim();
            String description = descriptionField.getText().toString().trim();
            String kcalText = kcalField.getText().toString().trim();

            if (name.isEmpty() || description.isEmpty() || kcalText.isEmpty()) {
                Toast.makeText(requireContext(), "Заполните все поля", Toast.LENGTH_SHORT).show();
                return;
            }

            int kcalPerHour;
            try {
                kcalPerHour = Integer.parseInt(kcalText);
            } catch (NumberFormatException e) {
                Toast.makeText(requireContext(), "Введите корректное число калорий", Toast.LENGTH_SHORT).show();
                return;
            }

            Map<String, Object> body = new HashMap<>();
            body.put("name", name);
            body.put("description", description);
            body.put("kcalPerHour", kcalPerHour);

            ApiService api = ApiClient.getApiService();
            Call<ExerciseDetailResponse> call = api.addCustomExercise("Bearer " + getToken(), body);
            call.enqueue(new Callback<ExerciseDetailResponse>() {
                @Override
                public void onResponse(Call<ExerciseDetailResponse> call, Response<ExerciseDetailResponse> response) {
                    if (!response.isSuccessful() || response.body() == null) {
                        Toast.makeText(requireContext(), "Ошибка при сохранении упражнения", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    ExerciseDetailResponse created = response.body();
                    Toast.makeText(requireContext(), "Упражнение сохранено", Toast.LENGTH_SHORT).show();

                    // Переход на экран карточки с новым упражнением
                    Bundle args = new Bundle();
                    args.putInt("exerciseId", created.id);
                    NavHostFragment.findNavController(NewCustomExerciseFragment.this)
                            .navigate(R.id.action_newCustomExercise_to_exerciseDetail, args);
                }

                @Override
                public void onFailure(Call<ExerciseDetailResponse> call, Throwable t) {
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
        picker.setDescendantFocusability(NumberPicker.FOCUS_BEFORE_DESCENDANTS);
        picker.setFocusable(true);
        picker.setFocusableInTouchMode(true);
    }

    private String getToken() {
        return requireContext().getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);
    }
}
