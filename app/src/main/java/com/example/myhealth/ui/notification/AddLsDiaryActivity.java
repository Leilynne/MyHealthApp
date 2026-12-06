package com.example.myhealth.ui.notification;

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
    private retrofit2.Call<MedicationScheduleResponse> saveCall;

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

        saveLs.setOnClickListener(v -> saveMedicine());
    }

    private void saveMedicine() {
        MedicationTimeSlot slot = MedicationTimeSlot.fromExtra(timeOfDay);
        if (medicineId <= 0 || slot == null || medicineName == null) {
            Toast.makeText(this, R.string.medication_invalid_data, Toast.LENGTH_SHORT).show();
            return;
        }
        if (saveCall != null) return;
        saveLs.setEnabled(false);
        saveCall = com.example.myhealth.network.ApiClient.getApiService()
                .addMedicationSchedule(new MedicationScheduleRequest(slot.apiValue, medicineId));
        saveCall.enqueue(new retrofit2.Callback<MedicationScheduleResponse>() {
            @Override public void onResponse(retrofit2.Call<MedicationScheduleResponse> call,
                                              retrofit2.Response<MedicationScheduleResponse> response) {
                if (isFinishing() || isDestroyed()) return;
                saveCall = null;
                saveLs.setEnabled(true);
                if (response.isSuccessful() && response.body() != null) {
                    Toast.makeText(AddLsDiaryActivity.this, R.string.medication_added, Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                } else showSaveError();
            }
            @Override public void onFailure(retrofit2.Call<MedicationScheduleResponse> call, Throwable error) {
                if (isFinishing() || isDestroyed() || call.isCanceled()) return;
                saveCall = null;
                saveLs.setEnabled(true);
                showSaveError();
            }
        });
    }

    private void showSaveError() {
        Toast.makeText(this, R.string.medication_save_failed, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        if (saveCall != null) saveCall.cancel();
        super.onDestroy();
    }
}
