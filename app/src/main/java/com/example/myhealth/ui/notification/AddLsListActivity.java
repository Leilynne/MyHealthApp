package com.example.myhealth.ui.notification;

import android.os.Bundle;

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
    private List<Medicine> medicineList;
    private String timeOfDay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.add_ls_diary);

        timeOfDay = getIntent().getStringExtra("time_of_day");

        rv = findViewById(R.id.rvLs);
        rv.setLayoutManager(new LinearLayoutManager(this));

        medicineList = new ArrayList<>();
        adapter = new LsAdapter(this, medicineList, timeOfDay);
        rv.setAdapter(adapter);

        loadMedicines();
    }

    private void loadMedicines() {
        ApiService apiService = RetrofitClient.getInstance().create(ApiService.class);

        apiService.getMedicines().enqueue(new Callback<MedicineResponse>() {
            @Override
            public void onResponse(Call<MedicineResponse> call, Response<MedicineResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    medicineList.clear();
                    medicineList.addAll(response.body().getMember());
                    adapter.notifyDataSetChanged();
                }
            }

            @Override
            public void onFailure(Call<MedicineResponse> call, Throwable t) {
            }
        });
    }
}
