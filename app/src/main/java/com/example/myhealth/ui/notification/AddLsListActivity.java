package com.example.myhealth.ui.notification;


import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.network.ApiService;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class AddLsListActivity extends AppCompatActivity {

    private RecyclerView rv;
    private LsAdapter adapter;
    private List<Medicine> allMedicines; // полный список
    private List<Medicine> medicineList;  // отфильтрованный
    private EditText etSearchLs;
    private String timeOfDay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.add_ls_diary);

        timeOfDay = getIntent().getStringExtra("time_of_day");

        rv = findViewById(R.id.rvLs);
        rv.setLayoutManager(new LinearLayoutManager(this));

        etSearchLs = findViewById(R.id.etSearchLs);

        medicineList = new ArrayList<>();
        allMedicines = new ArrayList<>();
        adapter = new LsAdapter(this, medicineList, timeOfDay);
        rv.setAdapter(adapter);

        setupSearch();
        loadMedicines();
    }

    private void setupSearch() {
        etSearchLs.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterMedicines(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });
    }

    private void filterMedicines(String query) {
        String lowerQuery = query.trim().toLowerCase();
        medicineList.clear();

        if (lowerQuery.isEmpty()) {
            medicineList.addAll(allMedicines);
        } else {
            for (Medicine med : allMedicines) {
                if (med.getName() != null && med.getName().toLowerCase().contains(lowerQuery)) {
                    medicineList.add(med);
                }
            }
        }

        adapter.notifyDataSetChanged();
    }

    private void loadMedicines() {
        ApiService apiService = RetrofitClient.getInstance().create(ApiService.class);

        apiService.getMedicines().enqueue(new Callback<MedicineResponse>() {
            @Override
            public void onResponse(Call<MedicineResponse> call, Response<MedicineResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    allMedicines.clear();
                    allMedicines.addAll(response.body().getMember());

                    medicineList.clear();
                    medicineList.addAll(allMedicines);

                    adapter.notifyDataSetChanged();
                }
            }

            @Override
            public void onFailure(Call<MedicineResponse> call, Throwable t) {}
        });
    }
}
