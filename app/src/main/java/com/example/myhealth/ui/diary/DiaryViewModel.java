package com.example.myhealth.ui.diary;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import java.util.List;

public class DiaryViewModel extends ViewModel {

    private final MutableLiveData<List<FoodIntakeItem>> foodIntakeLiveData = new MutableLiveData<>();

    public LiveData<List<FoodIntakeItem>> getFoodIntakeLiveData() {
        return foodIntakeLiveData;
    }

    public void setFoodIntake(List<FoodIntakeItem> items) {
        foodIntakeLiveData.setValue(items);
    }
}
