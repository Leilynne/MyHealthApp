package com.example.myhealth.ui.registration;



import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.myhealth.MainActivity;
import com.example.myhealth.R;




public class RegisterActivity extends AppCompatActivity  {
    private EditText name, email, dob, weight, password, height;
    private Button registerButton;
    private RegistrationViewModel viewModel;
    private java.time.LocalDate selectedBirthDate;
    private static final String DATE_PICKER = "registration-birth-date";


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

        selectedBirthDate = stateDate(savedInstanceState);
        selectBirthDate(selectedBirthDate);
        dob.setOnClickListener(v -> com.example.myhealth.ui.profile.BirthDates.show(
                this, DATE_PICKER, selectedBirthDate, this::selectBirthDate));
        com.example.myhealth.ui.profile.BirthDates.attachRestored(this, DATE_PICKER, this::selectBirthDate);

        registerButton.setOnClickListener(v -> {
            String sName = name.getText().toString();
            String sEmail = email.getText().toString();
            if (selectedBirthDate == null) { dob.setError(getString(R.string.profile_birthdate_required)); return; }
            String sDob = selectedBirthDate.toString();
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
    private java.time.LocalDate stateDate(Bundle state) {
        return state == null ? null : com.example.myhealth.ui.profile.BirthDates.parse(state.getString("birth_date_iso"));
    }
    private void selectBirthDate(java.time.LocalDate date) {
        selectedBirthDate = date;
        dob.setText(com.example.myhealth.ui.profile.BirthDates.display(this, date));
        dob.setError(null);
    }
    @Override protected void onSaveInstanceState(@androidx.annotation.NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("birth_date_iso", selectedBirthDate == null ? null : selectedBirthDate.toString());
    }

}
