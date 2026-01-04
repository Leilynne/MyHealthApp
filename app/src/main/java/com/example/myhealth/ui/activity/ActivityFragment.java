package com.example.myhealth.ui.activity;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.myhealth.R;
import com.example.myhealth.databinding.FragmentActivityBinding;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.models.UserRepository;

import java.util.Locale;

public class ActivityFragment extends Fragment {

    private FragmentActivityBinding binding;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentActivityBinding.inflate(inflater, container, false);

        binding.buttonAddCalory.setOnClickListener(v ->
                NavHostFragment.findNavController(this)
                        .navigate(R.id.addExerciseDiaryFragment)
        );


        UserRepository repository = new UserRepository(
                requireContext(),
                ApiClient.getApiService()
        );

        ActivityViewModel viewModel = new ViewModelProvider(
                this,
                new ActivityViewModelFactory(repository)
        ).get(ActivityViewModel.class);

        viewModel.getTargetWeight().observe(getViewLifecycleOwner(), value -> {
            if (value != null) {
                binding.viewTargetWeight.setText(String.valueOf(value));
            }
        });

        viewModel.getImt().observe(getViewLifecycleOwner(), value -> {
            if (value == null) {
                binding.myIMT.setText("");
            } else {
                binding.myIMT.setText(String.format(Locale.US, "%.1f", value));
            }
        });

        binding.myWeightEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                viewModel.calculateImt(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        return binding.getRoot();
    }


    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
