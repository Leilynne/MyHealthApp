package com.example.myhealth.ui.activity;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.myhealth.models.UserRepository;

import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ActivityViewModel extends ViewModel {

    private final UserRepository repository;
    private final ExerciseRepository exerciseRepository;

    private final MutableLiveData<Double> targetWeight = new MutableLiveData<>();
    private final MutableLiveData<Double> imt = new MutableLiveData<>();

    private final MutableLiveData<List<ExerciseSessionDto>> caloriesGraph =
            new MutableLiveData<>();

    private int height = 0;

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

    public LiveData<List<ExerciseSessionDto>> getCaloriesGraph() {
        return caloriesGraph;
    }

    public void loadCaloriesForPeriod(TimePeriod period) {
        Call<ExerciseSessionResponse> call =
                exerciseRepository.getExerciseSessions(period.getApiValue());

        if (call == null) return;

        call.enqueue(new Callback<ExerciseSessionResponse>() {

            @Override
            public void onResponse(
                    Call<ExerciseSessionResponse> call,
                    Response<ExerciseSessionResponse> response
            ) {
                if (!response.isSuccessful() || response.body() == null) {
                    return;
                }

                caloriesGraph.postValue(response.body().member);
            }

            @Override
            public void onFailure(
                    Call<ExerciseSessionResponse> call,
                    Throwable t
            ) {
            }
        });
    }

    public void calculateImt(String weightText) {
        if (weightText == null || weightText.isEmpty() || height == 0) {
            imt.setValue(null);
            return;
        }

        double weight;
        try { weight = com.example.myhealth.validation.DecimalInput.parse(weightText); }
        catch (IllegalArgumentException error) { imt.setValue(null); return; }
        double h = height / 100.0;
        imt.setValue(weight / (h * h));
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
