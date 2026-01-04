package com.example.myhealth.ui.heart;

import static android.content.Context.MODE_PRIVATE;

import android.app.Application;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;

import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;

import java.util.List;
import java.util.function.Consumer;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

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
                .enqueue(new Callback<HeartParameterResponse>() {
                    @Override
                    public void onResponse(Call<HeartParameterResponse> call, Response<HeartParameterResponse> response) {
                        if (response.isSuccessful() && response.body() != null) {
                            Toast.makeText(getApplication(), "Данные успешно добавлены", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(getApplication(), "Ошибка при отправке данных", Toast.LENGTH_SHORT).show();
                        }
                    }

                    @Override
                    public void onFailure(Call<HeartParameterResponse> call, Throwable t) {
                        Toast.makeText(getApplication(), "Ошибка сети: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
    }

    public void loadHeartParameters(
            String period,
            Consumer<List<HeartParameterDto>> onSuccess
    ) {
        String token = getApplication()
                .getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
                .getString("auth_token", null);

        if (token == null) {
            Toast.makeText(getApplication(), "Нет токена", Toast.LENGTH_SHORT).show();
            return;
        }

        ApiService apiService = ApiClient.getClient().create(ApiService.class);

        apiService.getHeartParameters("Bearer " + token, period)
                .enqueue(new Callback<HeartParameterListResponse>() {
                    @Override
                    public void onResponse(
                            Call<HeartParameterListResponse> call,
                            Response<HeartParameterListResponse> response
                    ) {
                        if (response.isSuccessful() && response.body() != null) {
                            onSuccess.accept(response.body().member);
                        }
                    }

                    @Override
                    public void onFailure(Call<HeartParameterListResponse> call, Throwable t) {
                        Toast.makeText(getApplication(), "Ошибка загрузки", Toast.LENGTH_SHORT).show();
                    }
                });
    }

}
