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
import com.example.myhealth.ui.activity.CurrentUserResponse;

import java.util.HashMap;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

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

        Retrofit retrofit = new Retrofit.Builder()
                .baseUrl("https://project.nas.hellsingoff.org/")
                .addConverterFactory(GsonConverterFactory.create())
                .build();

        ApiService apiService = retrofit.create(ApiService.class);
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
            public void onFailure(Call<CurrentUserResponse> call, Throwable t) { }
        });
    }

    private void setupSaveButton() {
        saveProfile.setOnClickListener(v -> {
            String name = profileNameEdit.getText().toString().trim();
            String dateOfBirth = dateOfBirthProfileEdit.getText().toString().trim();
            String weightStr = weightProfileEdit.getText().toString().trim();
            String password = ProfilePassEdit.getText().toString().trim();

            Map<String, Object> body = new HashMap<>();
            if (!name.isEmpty()) body.put("name", name);
            if (!dateOfBirth.isEmpty()) body.put("dateOfBirth", dateOfBirth);
            if (!weightStr.isEmpty()) body.put("targetWeight", Integer.parseInt(weightStr));
            if (!password.isEmpty()) body.put("password", password);

            Call<CurrentUserResponse> call = userRepository.updateUser(body);
            call.enqueue(new Callback<CurrentUserResponse>() {
                @Override
                public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                    if (response.isSuccessful() && response.body() != null) {
                        CurrentUserResponse updatedUser = response.body();
                        Intent intent = new Intent(EditProfileActivity.this, ProfileActivity.class);
                        intent.putExtra("name", updatedUser.getName());
                        intent.putExtra("dateOfBirth", updatedUser.getDateOfBirth());
                        intent.putExtra("targetWeight", updatedUser.getTargetWeight());
                        intent.putExtra("email", updatedUser.getEmail());
                        Toast.makeText(EditProfileActivity.this, "Профиль успешно обновлен", Toast.LENGTH_SHORT).show();
                        startActivity(intent);
                        finish();
                    }
                }

                @Override
                public void onFailure(Call<CurrentUserResponse> call, Throwable t) { }
            });
        });
    }
}
