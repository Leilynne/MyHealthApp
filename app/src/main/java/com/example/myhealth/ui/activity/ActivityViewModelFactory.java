package com.example.myhealth.ui.activity;

import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.models.UserRepository;

public class ActivityViewModelFactory implements ViewModelProvider.Factory {

    private final UserRepository repository;

    public ActivityViewModelFactory(UserRepository repository) {
        this.repository = repository;
    }

    @NonNull
    @Override
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        return (T) new ActivityViewModel(repository);
    }
}
