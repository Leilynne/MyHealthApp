package com.example.myhealth.ui.notification;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myhealth.R;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.ui.activity.CurrentUserResponse;


import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProfileActivity extends AppCompatActivity {

    private EditText profileName;
    private EditText dateOfBirthProfile;
    private EditText weightProfile;
    private EditText ProfileEmailAddress;

    private UserRepository userRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.my_profile);

        profileName = findViewById(R.id.profileName);
        dateOfBirthProfile = findViewById(R.id.dateOfBirthProfile);
        weightProfile = findViewById(R.id.weightProfile);
        ProfileEmailAddress = findViewById(R.id.ProfileEmailAddress);

        ApiService apiService = RetrofitClient.getInstance().create(ApiService.class);
        userRepository = new UserRepository(getApplicationContext(), apiService);

        loadUserProfile();

        Button toEditProfileBtn = findViewById(R.id.ToEditProfile);
        toEditProfileBtn.setOnClickListener(v -> {
            startActivity(new Intent(ProfileActivity.this, EditProfileActivity.class));
        });



    }



    private void loadUserProfile() {
        Call<CurrentUserResponse> call = userRepository.getCurrentUser();
        if (call == null) {
            Toast.makeText(this, "Пользователь не авторизован", Toast.LENGTH_SHORT).show();
            return;
        }

        call.enqueue(new Callback<CurrentUserResponse>() {
            @Override
            public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    CurrentUserResponse user = response.body();
                    profileName.setText(user.getName());
                    dateOfBirthProfile.setText(user.getDateOfBirth());
                    weightProfile.setText(String.valueOf(user.getTargetWeight()));
                    ProfileEmailAddress.setText(user.getEmail());
                } else {
                    Toast.makeText(ProfileActivity.this, "Ошибка загрузки профиля", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<CurrentUserResponse> call, Throwable t) {
                Toast.makeText(ProfileActivity.this, "Ошибка сети", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
