package com.example.myhealth.ui.activity;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.R;


import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ActivityViewModel extends ViewModel {

    private final UserRepository repository;
    private final ExerciseRepository exerciseRepository;

    private final MutableLiveData<Double> targetWeight = new MutableLiveData<>();
    private final MutableLiveData<Double> imt = new MutableLiveData<>();

    private int height = 0;
    private String currentWeightText = "";
    private final MutableLiveData<Boolean> savingWeight = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> weightSaveMessage = new MutableLiveData<>();

    public LiveData<Boolean> getSavingWeight() { return savingWeight; }
    public LiveData<Integer> getWeightSaveMessage() { return weightSaveMessage; }

    public void saveWeight(double weight) {
        if (Boolean.TRUE.equals(savingWeight.getValue())) return;
        Call<WeightParameterResponse> call = repository.saveWeight(weight);
        if (call == null) { weightSaveMessage.setValue(R.string.weight_save_failed); return; }
        savingWeight.setValue(true);
        weightSaveMessage.setValue(null);
        call.enqueue(new Callback<WeightParameterResponse>() {
            @Override public void onResponse(Call<WeightParameterResponse> call, Response<WeightParameterResponse> response) {
                savingWeight.setValue(false);
                weightSaveMessage.setValue(response.isSuccessful() && response.body() != null
                        ? R.string.weight_saved : R.string.weight_save_failed);
            }
            @Override public void onFailure(Call<WeightParameterResponse> call, Throwable error) {
                savingWeight.setValue(false);
                weightSaveMessage.setValue(R.string.weight_save_failed);
            }
        });
    }

    public ActivityViewModel(
            UserRepository repository,
            ExerciseRepository exerciseRepository
    ) {
        this.repository = repository;
        this.exerciseRepository = exerciseRepository;
        loadUser();
    }

    private final MutableLiveData<Integer> totalTodayKcal = new MutableLiveData<>();

    public LiveData<Integer> getTotalTodayKcal() {
        return totalTodayKcal;
    }

    public void loadTotalTodayKcal() {
        Call<TodayTotalResponse> call = exerciseRepository.getTodayTotal();
        if (call == null) return;

        call.enqueue(new Callback<TodayTotalResponse>() {
            @Override
            public void onResponse(Call<TodayTotalResponse> call, Response<TodayTotalResponse> response) {
                if (!response.isSuccessful() || response.body() == null) return;
                totalTodayKcal.postValue(response.body().totalTodayKcal);
            }

            @Override
            public void onFailure(Call<TodayTotalResponse> call, Throwable t) {
            }
        });
    }


    public LiveData<Double> getTargetWeight() {
        return targetWeight;
    }

    public LiveData<Double> getImt() {
        return imt;
    }

    public void calculateImt(String weightText) {
        if (!java.util.Objects.equals(currentWeightText, weightText)) weightSaveMessage.setValue(null);
        currentWeightText = weightText;
        if (weightText == null || weightText.isEmpty() || height <= 0) {
            imt.setValue(null);
            return;
        }

        double weight;
        try {
            weight = com.example.myhealth.validation.DecimalInput.parse(weightText);
            imt.setValue(Bmi.calculate(weight, height));
        }
        catch (IllegalArgumentException error) { imt.setValue(null); return; }
    }

    private void loadUser() {
        Call<CurrentUserResponse> call = repository.getCurrentUser();
        if (call == null) return;

        call.enqueue(new Callback<CurrentUserResponse>() {

            @Override
            public void onResponse(
                    Call<CurrentUserResponse> call,
                    Response<CurrentUserResponse> response
            ) {
                if (!response.isSuccessful() || response.body() == null) {
                    return;
                }

                height = response.body().getHeight();
                targetWeight.postValue(response.body().getTargetWeight());
                calculateImt(currentWeightText);
            }

            @Override
            public void onFailure(
                    Call<CurrentUserResponse> call,
                    Throwable t
            ) {
            }
        });
    }
}
