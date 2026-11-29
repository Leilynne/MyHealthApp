package com.example.myhealth.ui.notification;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.myhealth.R;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.ui.activity.CurrentUserResponse;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import android.app.DatePickerDialog;
import java.util.Calendar;

public class EditProfileActivity extends AppCompatActivity {

    private EditText profileNameEdit;
    private EditText dateOfBirthProfileEdit;
    private EditText weightProfileEdit;
    private EditText ProfilePassEdit;
    private Button saveProfile;

    private UserRepository userRepository;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.edit_profile);

        profileNameEdit = findViewById(R.id.profileNameEdit);
        dateOfBirthProfileEdit = findViewById(R.id.dateOfBirthProfileEdit);
        weightProfileEdit = findViewById(R.id.weightProfileEdit);
        ProfilePassEdit = findViewById(R.id.ProfilePassEdit);
        saveProfile = findViewById(R.id.saveProfile);

        dateOfBirthProfileEdit.setOnClickListener(v -> {
            Calendar calendar = Calendar.getInstance();

            String existingDate = dateOfBirthProfileEdit.getText().toString().trim();
            if (!existingDate.isEmpty()) {
                String[] parts = existingDate.split("-");
                if (parts.length == 3) {
                    try {
                        calendar.set(Calendar.YEAR, Integer.parseInt(parts[0]));
                        calendar.set(Calendar.MONTH, Integer.parseInt(parts[1]) - 1);
                        calendar.set(Calendar.DAY_OF_MONTH, Integer.parseInt(parts[2]));
                    } catch (NumberFormatException ignored) {}
                }
            }

            int year = calendar.get(Calendar.YEAR);
            int month = calendar.get(Calendar.MONTH);
            int day = calendar.get(Calendar.DAY_OF_MONTH);

            DatePickerDialog datePickerDialog = new DatePickerDialog(
                    EditProfileActivity.this,
                    R.style.DatePickerGreyTheme,
                    (view, selectedYear, selectedMonth, selectedDay) -> {
                        String date = String.format("%04d-%02d-%02d", selectedYear, selectedMonth + 1, selectedDay);
                        dateOfBirthProfileEdit.setText(date);
                    },
                    year, month, day
            );

            datePickerDialog.show();
        });

        ApiService apiService = ApiClient.getApiService();
        userRepository = new UserRepository(getApplicationContext(), apiService);



        loadCurrentUser();
        setupSaveButton();
    }

    private void loadCurrentUser() {
        Call<CurrentUserResponse> call = userRepository.getCurrentUser();
        if (call == null) return;

        call.enqueue(new Callback<CurrentUserResponse>() {
            @Override
            public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    CurrentUserResponse user = response.body();
                    profileNameEdit.setText(user.getName());
                    dateOfBirthProfileEdit.setText(user.getDateOfBirth());
                    weightProfileEdit.setText(String.valueOf(user.getTargetWeight()));
                }
            }

            @Override
            public void onFailure(Call<CurrentUserResponse> call, Throwable t) {
                Toast.makeText(EditProfileActivity.this, R.string.request_failed, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void setupSaveButton() {
        saveProfile.setOnClickListener(v -> {
            String name = profileNameEdit.getText().toString().trim();
            String dateOfBirth = dateOfBirthProfileEdit.getText().toString().trim();
            String weightStr = weightProfileEdit.getText().toString().trim();
            String password = ProfilePassEdit.getText().toString();

            Map<String, Object> body = new HashMap<>();
            if (!name.isEmpty()) body.put("name", name);
            if (!dateOfBirth.isEmpty()) body.put("dateOfBirth", dateOfBirth);
            if (!weightStr.isEmpty()) {
                try {
                    body.put("targetWeight", com.example.myhealth.validation.DecimalInput.parse(weightStr));
                    weightProfileEdit.setError(null);
                } catch (IllegalArgumentException error) { weightProfileEdit.setError(error.getMessage()); return; }
            }
            if (!password.isEmpty()) body.put("password", password);

            Call<CurrentUserResponse> call = userRepository.updateUser(body);
            if (call == null) return;
            saveProfile.setEnabled(false);
            call.enqueue(new Callback<CurrentUserResponse>() {
                @Override
                public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                    saveProfile.setEnabled(true);
                    if (response.isSuccessful() && response.body() != null) {
                        if (!password.isEmpty()) {
                            com.example.myhealth.network.ApiClient.clearSession();
                            Intent login = new Intent(EditProfileActivity.this, com.example.myhealth.ui.login.LoginActivity.class);
                            login.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            Toast.makeText(EditProfileActivity.this, R.string.password_changed_sign_in, Toast.LENGTH_LONG).show();
                            startActivity(login);
                            finish();
                            return;
                        }
                        CurrentUserResponse updatedUser = response.body();
                        Intent intent = new Intent(EditProfileActivity.this, ProfileActivity.class);
                        intent.putExtra("name", updatedUser.getName());
                        intent.putExtra("dateOfBirth", updatedUser.getDateOfBirth());
                        intent.putExtra("targetWeight", updatedUser.getTargetWeight());
                        intent.putExtra("email", updatedUser.getEmail());
                        Toast.makeText(EditProfileActivity.this, "Профиль успешно обновлен", Toast.LENGTH_SHORT).show();
                        startActivity(intent);
                        finish();
                    } else { Toast.makeText(EditProfileActivity.this, R.string.request_failed, Toast.LENGTH_LONG).show(); }
                }

                @Override
                public void onFailure(Call<CurrentUserResponse> call, Throwable t) {
                    saveProfile.setEnabled(true);
                    Toast.makeText(EditProfileActivity.this, R.string.request_failed, Toast.LENGTH_LONG).show();
                }
            });
        });
    }
}
