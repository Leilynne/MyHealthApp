package com.example.myhealth.ui.activity;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.models.UserRepository;
import com.example.myhealth.ui.activity.ExerciseRepository;
public class ActivityViewModelFactory implements ViewModelProvider.Factory {

    private final UserRepository repository;
    private final ExerciseRepository exerciseRepository;

    public ActivityViewModelFactory(UserRepository repository, ExerciseRepository exerciseRepository) {
        this.repository = repository;
        this.exerciseRepository = exerciseRepository;
    }

    @NonNull
    @Override
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        return (T) new ActivityViewModel(repository, exerciseRepository);
    }
}
