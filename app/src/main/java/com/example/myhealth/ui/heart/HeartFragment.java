package com.example.myhealth.ui.heart;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.databinding.FragmentHeartBinding;

public class HeartFragment extends Fragment {

    private FragmentHeartBinding binding;

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        HeartViewModel heartViewModel =
                new ViewModelProvider(this).get(HeartViewModel.class);

        binding = FragmentHeartBinding.inflate(inflater, container, false);
        View root = binding.getRoot();

        final TextView textView = binding.textHeart;
        heartViewModel.getText().observe(getViewLifecycleOwner(), textView::setText);
        return root;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}