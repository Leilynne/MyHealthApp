package com.example.myhealth.ui.login;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.MainActivity;
import com.example.myhealth.R;
import com.example.myhealth.ui.registration.RegisterActivity;

public class LoginActivity extends AppCompatActivity {

    private EditText email;
    private EditText password;
    private Button loginButton;

    private Button registerButton;

    private LoginViewModel viewModel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_MyHealth);
        super.onCreate(savedInstanceState);
        String token = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .getString("auth_token", null);
        if (token != null && !token.trim().isEmpty()) {
            openMain();
            return;
        }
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

                com.example.myhealth.network.ApiClient.saveSession(response.getToken(), response.getRefreshToken());

                openMain();
            } else {
                Toast.makeText(this, "Неправильный логин и/или пароль", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void openMain() {
        Intent intent = new Intent(this, MainActivity.class);
        String screen = getIntent().getStringExtra("open_screen");
        intent.putExtra("open_screen", "notification".equals(screen) ? "notification" : "heart");
        startActivity(intent);
        finish();
    }
}
