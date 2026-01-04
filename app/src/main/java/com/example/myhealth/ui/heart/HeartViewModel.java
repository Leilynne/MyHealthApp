package com.example.myhealth.ui.heart;

import android.app.Application;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;

import com.example.myhealth.models.HeartParameterRequest;
import com.example.myhealth.models.HeartParameterResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import org.json.JSONArray;
import org.json.JSONObject;

import retrofit2.Retrofit;
import retrofit2.Callback;

public class HeartViewModel extends AndroidViewModel {

    private final OkHttpClient client = new OkHttpClient();

    public HeartViewModel(@NonNull Application application) {
        super(application);
    }

    // ------------------- Retrofit: отправка данных -------------------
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

    // ------------------- OkHttp: получение данных -------------------
    public interface HeartDataCallback {
        void onDataLoaded(List<HeartParameterDto> data);
    }

    public void loadHeartParameters(String period, HeartDataCallback callback) {
        String token = getApplication().getSharedPreferences("MyHealthPrefs", 0)
                .getString("auth_token", null);

        if (token == null) {
            Toast.makeText(getApplication(), "Нет токена авторизации", Toast.LENGTH_SHORT).show();
            callback.onDataLoaded(new ArrayList<>());
            return;
        }

        String url = "https://project.nas.hellsingoff.org/api/heart-parameters?period=" + period;
        Request request = new Request.Builder()
                .url(url)
                .addHeader("accept", "application/ld+json")
                .addHeader("Authorization", "Bearer " + token)
                .build();

        client.newCall(request).enqueue(new okhttp3.Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                e.printStackTrace();
                callback.onDataLoaded(new ArrayList<>());
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                List<HeartParameterDto> list = new ArrayList<>();
                if (response.isSuccessful() && response.body() != null) {
                    try {
                        String bodyStr = response.body().string();
                        JSONObject json = new JSONObject(bodyStr);

                        if (json.has("member")) {
                            Object memberObj = json.get("member");

                            if (memberObj instanceof JSONArray) {
                                JSONArray members = (JSONArray) memberObj;
                                for (int i = 0; i < members.length(); i++) {
                                    JSONObject item = members.getJSONObject(i);
                                    list.add(parseHeartParameter(item));
                                }
                            } else if (memberObj instanceof JSONObject) {
                                JSONObject item = (JSONObject) memberObj;
                                list.add(parseHeartParameter(item));
                            }
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
                callback.onDataLoaded(list);
            }

            private HeartParameterDto parseHeartParameter(JSONObject item) throws Exception {
                HeartParameterDto dto = new HeartParameterDto();
                dto.arm = item.getString("arm");
                dto.heartbeat = item.getInt("heartbeat");
                dto.systola = item.getInt("systola");
                dto.diastola = item.getInt("diastola");
                dto.datetime = item.getString("datetime");
                return dto;
            }
        });
    }


}
