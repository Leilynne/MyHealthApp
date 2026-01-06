package com.example.myhealth.ui.notification;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myhealth.R;

public class AddLsDiaryActivity extends AppCompatActivity {

    private int medicineId;
    private String medicineName;
    private String medicineDescription;
    private String timeOfDay;

    private TextView nameLs;
    private EditText viewDescriptionLs;
    private Button saveLs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.card_ls);

        nameLs = findViewById(R.id.nameLs);
        viewDescriptionLs = findViewById(R.id.viewDiscriptionLs);
        saveLs = findViewById(R.id.saveLs);

        medicineId = getIntent().getIntExtra("medicine_id", 0);
        medicineName = getIntent().getStringExtra("medicine_name");
        medicineDescription = getIntent().getStringExtra("medicine_description");
        timeOfDay = getIntent().getStringExtra("time_of_day");

        if (medicineName != null) {
            nameLs.setText(medicineName);
        }

        if (medicineDescription != null) {
            viewDescriptionLs.setText(medicineDescription);
        }

        saveLs.setOnClickListener(v -> saveMedicineLocally());
    }

    private void saveMedicineLocally() {
        if (medicineId == 0 || timeOfDay == null || medicineName == null) {
            Toast.makeText(this, "Ошибка данных лекарства", Toast.LENGTH_SHORT).show();
            return;
        }

        getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .edit()
                .putString(timeOfDay + "_medicine_name", medicineName)
                .putString(timeOfDay + "_medicine_description", medicineDescription)
                .apply();
        Toast.makeText(this, "Лекарство сохранено", Toast.LENGTH_SHORT).show();
        finish();
    }
}
