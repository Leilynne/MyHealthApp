package com.example.myhealth.ui.profile;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.myhealth.models.LoginRequest;
import com.example.myhealth.models.LoginResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MyProfileViewModel extends ViewModel {

    private final MutableLiveData<LoginResponse> loginResult = new MutableLiveData<>();

    public LiveData<LoginResponse> getLoginResult() {
        return loginResult;
    }

    public void login(String email, String password) {
        ApiService api = ApiClient.getClient().create(ApiService.class);
        LoginRequest request = new LoginRequest(email, password);

        api.login(request).enqueue(new Callback<LoginResponse>() {
            @Override
            public void onResponse(Call<LoginResponse> call, Response<LoginResponse> response) {
                if (response.isSuccessful()) {
                    loginResult.postValue(response.body());
                } else {
                    loginResult.postValue(null);
                }
            }

            @Override
            public void onFailure(Call<LoginResponse> call, Throwable t) {
                loginResult.postValue(null);
            }
        });
    }
}
