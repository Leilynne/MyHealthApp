package com.example.myhealth.ui.registration;


import android.app.DatePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.myhealth.MainActivity;
import com.example.myhealth.R;

import java.util.Calendar;


public class RegisterActivity extends AppCompatActivity  {
    private EditText name, email, dob, weight, password, height;
    private Button registerButton;
    private RegistrationViewModel viewModel;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_registration);

        name = findViewById(R.id.registrationName);
        email = findViewById(R.id.registrationEmailAddress);
        dob = findViewById(R.id.dateOfBirth);
        weight = findViewById(R.id.weight);
        registerButton = findViewById(R.id.Registration);
        password = findViewById(R.id.registrationPass);
        height = findViewById(R.id.myHeight);

        viewModel = new ViewModelProvider(this).get(RegistrationViewModel.class);

        dob.setOnClickListener(v -> {
            Calendar calendar = Calendar.getInstance();
            int year = calendar.get(Calendar.YEAR);
            int month = calendar.get(Calendar.MONTH);
            int day = calendar.get(Calendar.DAY_OF_MONTH);

            DatePickerDialog datePickerDialog = new DatePickerDialog(
                    RegisterActivity.this,
                    R.style.DatePickerGreyTheme,
                    (view, selectedYear, selectedMonth, selectedDay) -> {
                        String date = String.format("%04d-%02d-%02d", selectedYear, selectedMonth + 1, selectedDay);
                        dob.setText(date);
                    },
                    year, month, day
            );

            datePickerDialog.show();
        });


        registerButton.setOnClickListener(v -> {
            String sName = name.getText().toString();
            String sEmail = email.getText().toString();
            String sDob = dob.getText().toString();
            String sPassword = password.getText().toString();

            int sHeight;
            double sWeight;
            try {
                sWeight = com.example.myhealth.validation.DecimalInput.parse(weight.getText().toString());
                weight.setError(null);
            } catch (IllegalArgumentException error) { weight.setError(error.getMessage()); return; }
            try {
                sHeight = com.example.myhealth.validation.DecimalInput.positiveInt(height.getText().toString());
                height.setError(null);
            } catch (IllegalArgumentException error) { height.setError(error.getMessage()); return; }

            viewModel.register(sEmail, sName,sHeight, sWeight, sDob, sPassword);
        });

        viewModel.getRegisterResponse().observe(this, response -> {
            if (response != null) {
                com.example.myhealth.network.ApiClient.saveSession(response.getToken(), response.getRefreshToken());

                Intent intent = new Intent(this, MainActivity.class);
                intent.putExtra("open_screen", "heart");
                startActivity(intent);
                finish();


                Toast.makeText(this, "Регистрация успешна", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Пользователь с таким emal уже зарегистрирован", Toast.LENGTH_SHORT).show();
            }
        });
    }
}
