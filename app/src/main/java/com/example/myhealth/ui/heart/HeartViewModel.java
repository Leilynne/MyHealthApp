package com.example.myhealth.ui.heart;

import android.app.Application;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;

import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;


import okhttp3.Call;
import okhttp3.Response;



public class HeartViewModel extends AndroidViewModel {


    public HeartViewModel(@NonNull Application application) {
        super(application);
    }

    public void sendHeartParameters(String arm, int heartbeat, int systola, int diastola) {
        String token = getApplication().getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);

        if (token == null) {
            Toast.makeText(getApplication(), "Нет токена авторизации", Toast.LENGTH_SHORT).show();
            return;
        }

        HeartParameterRequest request = new HeartParameterRequest(arm, heartbeat, systola, diastola);

        ApiService apiService = ApiClient.getClient().create(ApiService.class);
        apiService.addHeartParameter("Bearer " + token, request)
                .enqueue(new retrofit2.Callback<HeartParameterResponse>() {
                    @Override
                    public void onResponse(retrofit2.Call<HeartParameterResponse> call, retrofit2.Response<HeartParameterResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            Toast.makeText(getApplication(), "Данные успешно добавлены", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(getApplication(), "Ошибка при отправке данных", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(retrofit2.Call<HeartParameterResponse> call, Throwable t) {
                        Toast.makeText(getApplication(), "Ошибка сети: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
    }

}
