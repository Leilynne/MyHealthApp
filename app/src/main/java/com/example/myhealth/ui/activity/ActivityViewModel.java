package com.example.myhealth.ui.activity;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.models.UserRepository;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ActivityViewModel extends ViewModel {

    private final UserRepository repository;

    private final MutableLiveData<Integer> targetWeight = new MutableLiveData<>();
    private final MutableLiveData<Double> imt = new MutableLiveData<>();

    private int height = 0;

    public ActivityViewModel(UserRepository repository) {
        this.repository = repository;
        loadUser();
    }

    public LiveData<Integer> getTargetWeight() {
        return targetWeight;
    }

    public LiveData<Double> getImt() {
        return imt;
    }

    public void calculateImt(String weightText) {
        if (weightText == null || weightText.isEmpty() || height == 0) {
            imt.setValue(null);
            return;
        }

        double weight = Double.parseDouble(weightText);
        double h = height / 100.0;
        imt.setValue(weight / (h * h));
    }

    private void loadUser() {
        Call<CurrentUserResponse> call = repository.getCurrentUser();
        if (call == null) {
            return;
        }

        call.enqueue(new Callback<CurrentUserResponse>() {
            @Override
            public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                if (!response.isSuccessful() || response.body() == null) {
                    return;
                }

                height = response.body().height;
                targetWeight.postValue(response.body().targetWeight);
            }

            @Override
            public void onFailure(Call<CurrentUserResponse> call, Throwable t) {
            }
        });
    }
}
