package com.example.myhealth.ui.registration;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import com.example.myhealth.models.RegisterRequest;
import com.example.myhealth.models.RegisterResponse;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.network.ApiClient;
public class RegistrationViewModel extends ViewModel {


    private MutableLiveData<RegisterResponse> registerResponse = new MutableLiveData<>();

    public LiveData<RegisterResponse> getRegisterResponse() {
        return registerResponse;
    }

    public void register(String email, String name, int height, double targetWeight, String dateOfBirth, String password) {
        ApiService apiService = ApiClient.getClient().create(ApiService.class);
        RegisterRequest request = new RegisterRequest(email, name, height, targetWeight, dateOfBirth, password);

        apiService.register(request).enqueue(new Callback<RegisterResponse>() {
            @Override
            public void onResponse(Call<RegisterResponse> call, Response<RegisterResponse> response) {
                if (response.isSuccessful() && response.body() != null) {
                    registerResponse.postValue(response.body());
                } else {
                    registerResponse.postValue(null);
                }
            }

            @Override
            public void onFailure(Call<RegisterResponse> call, Throwable t) {
                registerResponse.postValue(null);
            }
        });
    }
}