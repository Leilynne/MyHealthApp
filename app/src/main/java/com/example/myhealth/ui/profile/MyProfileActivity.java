package com.example.myhealth.ui.profile;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.MainActivity;
import com.example.myhealth.R;
import com.example.myhealth.ui.login.LoginViewModel;
import com.example.myhealth.ui.registration.RegisterActivity;

public class MyProfileActivity extends AppCompatActivity {

    private EditText email;
    private EditText password;
    private Button loginButton;

    private Button registerButton;

    private LoginViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        email = findViewById(R.id.registrationEmail);
        password = findViewById(R.id.registrationPassword);
        loginButton = findViewById(R.id.buttonNewRegistration);
        registerButton = findViewById(R.id.buttonRegistration);

        viewModel = new ViewModelProvider(this).get(LoginViewModel.class);

        loginButton.setOnClickListener(v -> {
            viewModel.login(
                    email.getText().toString(),
                    password.getText().toString()
            );
        });

        registerButton.setOnClickListener(v -> {
            Intent intent = new Intent(this, RegisterActivity.class);
            startActivity(intent);
        });

        viewModel.getLoginResult().observe(this, response -> {
            if (response != null && response.getToken() != null) {

                getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                        .edit()
                        .putString("auth_token", response.getToken())
                        .apply();

                Intent intent = new Intent(this, MainActivity.class);
                intent.putExtra("open_screen", "heart");
                startActivity(intent);
                finish();


            } else {
                Toast.makeText(this, "Ошибка авторизации", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
