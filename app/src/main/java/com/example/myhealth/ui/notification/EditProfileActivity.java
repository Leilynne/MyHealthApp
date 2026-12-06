package com.example.myhealth.ui.notification;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import com.example.myhealth.R;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.ui.login.LoginActivity;
import com.example.myhealth.ui.profile.BirthDates;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class EditProfileActivity extends AppCompatActivity {
    private static final String DATE_PICKER = "profile-birth-date";
    private EditText name, birthDate, height, weight, password;
    private Button save;
    private LocalDate selectedBirthDate;
    private UserRepository repository;
    private Call<CurrentUserResponse> loadCall, saveCall;
    private boolean loaded;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.edit_profile);
        setTitle(R.string.editProfile);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        name = findViewById(R.id.profileNameEdit);
        birthDate = findViewById(R.id.dateOfBirthProfileEdit);
        height = findViewById(R.id.heightProfileEdit);
        weight = findViewById(R.id.weightProfileEdit);
        password = findViewById(R.id.ProfilePassEdit);
        save = findViewById(R.id.saveProfile);
        repository = new UserRepository(this, ApiClient.getApiService());
        birthDate.setOnClickListener(v -> BirthDates.show(this, DATE_PICKER, selectedBirthDate, this::selectDate));
        BirthDates.attachRestored(this, DATE_PICKER, this::selectDate);
        save.setOnClickListener(v -> saveProfile());
        loaded = state != null && state.getBoolean("profile_loaded", false);
        if (loaded) {
            name.setText(state.getString("profile_name"));
            height.setText(state.getString("profile_height"));
            weight.setText(state.getString("profile_weight"));
            selectDate(BirthDates.parse(state.getString("profile_date")));
        } else loadProfile();
        save.setEnabled(loaded);
    }

    private void selectDate(LocalDate date) {
        selectedBirthDate = date;
        birthDate.setText(BirthDates.display(this, date));
        birthDate.setError(null);
    }

    private void loadProfile() {
        loadCall = repository.getCurrentUser();
        if (loadCall == null) { showError(); return; }
        loadCall.enqueue(new Callback<CurrentUserResponse>() {
            @Override public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                if (isDestroyed() || isFinishing()) return;
                if (!response.isSuccessful() || response.body() == null) { showError(); return; }
                CurrentUserResponse user = response.body();
                name.setText(user.getName());
                height.setText(Integer.toString(user.getHeight()));
                weight.setText(Double.toString(user.getTargetWeight()));
                selectDate(BirthDates.parse(user.getDateOfBirth()));
                loaded = true;
                save.setEnabled(true);
            }
            @Override public void onFailure(Call<CurrentUserResponse> call, Throwable error) {
                if (!isDestroyed() && !isFinishing() && !call.isCanceled()) showError();
            }
        });
    }

    private void saveProfile() {
        if (!loaded || saveCall != null) return;
        String newName = name.getText().toString().trim();
        if (newName.length() < 2) { name.setError(getString(R.string.profile_name_invalid)); return; }
        name.setError(null);
        if (selectedBirthDate == null) { birthDate.setError(getString(R.string.profile_birthdate_required)); return; }
        if (selectedBirthDate.isAfter(LocalDate.now())) { birthDate.setError(getString(R.string.profile_birthdate_invalid)); return; }
        int newHeight;
        double newWeight;
        try {
            newHeight = com.example.myhealth.validation.DecimalInput.positiveInt(height.getText().toString());
            height.setError(null);
        } catch (IllegalArgumentException error) { height.setError(error.getMessage()); return; }
        try {
            newWeight = com.example.myhealth.validation.DecimalInput.parse(weight.getText().toString());
            if (newWeight <= 0) throw new IllegalArgumentException(getString(R.string.profile_positive_required));
            weight.setError(null);
        } catch (IllegalArgumentException error) { weight.setError(error.getMessage()); return; }
        String newPassword = password.getText().toString();
        if (!newPassword.isEmpty() && newPassword.length() < 8) { password.setError(getString(R.string.profile_password_short)); return; }
        password.setError(null);
        Map<String, Object> body = new HashMap<>();
        body.put("name", newName);
        body.put("dateOfBirth", selectedBirthDate.toString());
        body.put("height", newHeight);
        body.put("targetWeight", newWeight);
        if (!newPassword.isEmpty()) body.put("password", newPassword);
        saveCall = repository.updateUser(body);
        if (saveCall == null) { showError(); return; }
        save.setEnabled(false);
        saveCall.enqueue(new Callback<CurrentUserResponse>() {
            @Override public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                if (isDestroyed() || isFinishing()) return;
                saveCall = null;
                save.setEnabled(true);
                if (!response.isSuccessful() || response.body() == null) { showError(); return; }
                if (!newPassword.isEmpty()) {
                    for (MedicationTimeSlot slot : MedicationTimeSlot.values()) MedicationReminders.clear(EditProfileActivity.this, slot);
                    ApiClient.clearSession();
                    startActivity(new Intent(EditProfileActivity.this, LoginActivity.class)
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                    Toast.makeText(EditProfileActivity.this, R.string.password_changed_sign_in, Toast.LENGTH_LONG).show();
                } else {
                    setResult(RESULT_OK);
                    Toast.makeText(EditProfileActivity.this, R.string.profile_updated, Toast.LENGTH_SHORT).show();
                }
                finish();
            }
            @Override public void onFailure(Call<CurrentUserResponse> call, Throwable error) {
                if (isDestroyed() || isFinishing() || call.isCanceled()) return;
                saveCall = null;
                save.setEnabled(true);
                showError();
            }
        });
    }

    private void showError() { Toast.makeText(this, R.string.request_failed, Toast.LENGTH_LONG).show(); }
    @Override protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("profile_loaded", loaded);
        state.putString("profile_name", name.getText().toString());
        state.putString("profile_height", height.getText().toString());
        state.putString("profile_weight", weight.getText().toString());
        state.putString("profile_date", selectedBirthDate == null ? null : selectedBirthDate.toString());
    }
    @Override public boolean onSupportNavigateUp() { finish(); return true; }
    @Override protected void onDestroy() {
        if (loadCall != null) loadCall.cancel();
        if (saveCall != null) saveCall.cancel();
        super.onDestroy();
    }
}
