package com.example.myhealth.ui.heart;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.myhealth.databinding.FragmentHeartBinding;

import java.util.HashMap;
import java.util.Map;

public class HeartFragment extends Fragment {

    private FragmentHeartBinding binding;
    private HeartViewModel heartViewModel;

    private final Map<String, String> armMapping = new HashMap<String, String>() {{
        put("Левая", "left");
        put("Правая", "right");
    }};

    private final Map<String, String> timeMapping = new HashMap<String, String>() {{
        put("День", "day");
        put("Неделя", "week");
        put("Месяц", "month");
    }};

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        heartViewModel = new ViewModelProvider(this,
                ViewModelProvider.AndroidViewModelFactory.getInstance(requireActivity().getApplication()))
                .get(HeartViewModel.class);

        binding = FragmentHeartBinding.inflate(inflater, container, false);
        View root = binding.getRoot();

        setupArmSpinner();
        setupTimeSpinner();
        setupButton();

        return root;
    }

    private void setupArmSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                new String[]{"Левая", "Правая"}  // отображение для пользователя
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.armEnum.setAdapter(adapter);
    }
    private void setupTimeSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                new String[]{"День", "Неделя", "Месяц"}  // отображение для пользователя
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.armEnum.setAdapter(adapter);
    }


    private void setupButton() {
        binding.buttonAddHeart.setOnClickListener(v -> {
            String armRus = binding.armEnum.getSelectedItem() != null
                    ? binding.armEnum.getSelectedItem().toString()
                    : "Левая";

            String arm = armMapping.getOrDefault(armRus, "left");  // для бэка

            String heartbeatStr = binding.hearbeat.getText().toString().trim();
            String systolaStr = binding.systola.getText().toString().trim();
            String dyastolaStr = binding.dyastola.getText().toString().trim();

            if (TextUtils.isEmpty(heartbeatStr) || TextUtils.isEmpty(systolaStr) || TextUtils.isEmpty(dyastolaStr)) {
                Toast.makeText(requireContext(), "Заполните все поля", Toast.LENGTH_SHORT).show();
                return;
            }

            int heartbeat, systola, dyastola;
            try {
                heartbeat = Integer.parseInt(heartbeatStr);
                systola = Integer.parseInt(systolaStr);
                dyastola = Integer.parseInt(dyastolaStr);
            } catch (NumberFormatException e) {
                Toast.makeText(requireContext(), "Введите корректные числа", Toast.LENGTH_SHORT).show();
                return;
            }

            heartViewModel.sendHeartParameters(arm, heartbeat, systola, dyastola);
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
