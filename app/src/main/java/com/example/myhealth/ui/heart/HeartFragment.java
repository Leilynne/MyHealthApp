package com.example.myhealth.ui.heart;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;

import com.example.myhealth.R;
import com.example.myhealth.time.ApiDateTime;
import com.example.myhealth.databinding.FragmentHeartBinding;
import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HeartFragment extends Fragment {

    private FragmentHeartBinding binding;
    private HeartViewModel heartViewModel;

    private final Map<String, String> armMapping = new HashMap<String, String>() {{
        put("Левая", "left");
        put("Правая", "right");
    }};

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {

        heartViewModel = new ViewModelProvider(
                this,
                ViewModelProvider.AndroidViewModelFactory.getInstance(requireActivity().getApplication())
        ).get(HeartViewModel.class);

        binding = FragmentHeartBinding.inflate(inflater, container, false);
        com.example.myhealth.ui.ChartAppearance.apply(binding.heartChart);

        binding.toHeartDiary.setOnClickListener(v -> {
            NavController navController = Navigation.findNavController(requireActivity(), R.id.nav_host_fragment_activity_main);
            navController.navigate(R.id.fragment_heart_diary);
        });



        setupArmSpinner();
        setupHeartParameterSpinner();
        setupDayWeekMonthSpinner();
        setupButton();
        setupSpinnerListeners();

        reloadChart();

        return binding.getRoot();
    }

    private void setupArmSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                new String[]{"Левая", "Правая"}
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.armEnum.setAdapter(adapter);
    }

    private void setupHeartParameterSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                new String[]{"АД", "ЧСС"}
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.heartParameterEnum.setAdapter(adapter);
    }

    private void setupDayWeekMonthSpinner() {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                new String[]{"День", "Неделя", "Месяц"}
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.dayWeekMonthEnum.setAdapter(adapter);
    }

    private void setupButton() {
        binding.buttonAddHeart.setOnClickListener(v -> {
            String armRus = binding.armEnum.getSelectedItem() != null
                    ? binding.armEnum.getSelectedItem().toString()
                    : "Левая";

            String arm = armMapping.getOrDefault(armRus, "left");

            String heartbeatStr = binding.hearbeat.getText().toString().trim();
            String systolaStr = binding.systola.getText().toString().trim();
            String dyastolaStr = binding.dyastola.getText().toString().trim();

            if (TextUtils.isEmpty(heartbeatStr)
                    || TextUtils.isEmpty(systolaStr)
                    || TextUtils.isEmpty(dyastolaStr)) {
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

    private String getSelectedPeriod() {
        String value = binding.dayWeekMonthEnum.getSelectedItem().toString();
        switch (value) {
            case "День": return "day";
            case "Неделя": return "week";
            case "Месяц": return "month";
        }
        return "day";
    }

    private String getSelectedParameter() {
        return binding.heartParameterEnum.getSelectedItem().toString();
    }

    private void setupSpinnerListeners() {
        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                reloadChart();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        };

        binding.heartParameterEnum.setOnItemSelectedListener(listener);
        binding.dayWeekMonthEnum.setOnItemSelectedListener(listener);
    }

    private void reloadChart() {
        String period = getSelectedPeriod();
        String parameter = getSelectedParameter();

        heartViewModel.loadHeartParameters(period, data -> {
            if (!isAdded() || binding == null) return;
            requireActivity().runOnUiThread(() -> drawChart(data, parameter));
        });
    }

    private void drawChart(List<HeartParameterDto> data, String parameter) {
        if (binding == null) return;

        if (data == null || data.isEmpty()) {
            binding.heartChart.clear();
            binding.heartChart.invalidate();
            return;
        }

        List<BarEntry> entries1 = new ArrayList<>();
        List<BarEntry> entries2 = new ArrayList<>();
        List<String> labels = new ArrayList<>();

        float minY = Float.MAX_VALUE;
        float maxY = Float.MIN_VALUE;

        for (int i = 0; i < data.size(); i++) {
            HeartParameterDto item = data.get(i);
            labels.add(ApiDateTime.format(item.datetime, "HH:mm"));

            float x = i;
            if ("АД".equals(parameter)) {
                entries1.add(new BarEntry(x, item.systola));
                entries2.add(new BarEntry(x, item.diastola));

                minY = Math.min(minY, Math.min(item.systola, item.diastola));
                maxY = Math.max(maxY, Math.max(item.systola, item.diastola));
            } else {
                entries1.add(new BarEntry(x, item.heartbeat));
                minY = Math.min(minY, item.heartbeat);
                maxY = Math.max(maxY, item.heartbeat);
            }
        }

        BarData barData = getBarData(parameter, entries1, entries2);
        binding.heartChart.setData(barData);
        com.example.myhealth.ui.ChartAppearance.apply(binding.heartChart);

        binding.heartChart.getDescription().setEnabled(false);
        binding.heartChart.getAxisRight().setEnabled(false);

        XAxis xAxis = binding.heartChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));
        xAxis.setLabelRotationAngle(-45f);
        xAxis.setDrawLabels(true);

        float offset = (maxY - minY) * 0.2f;
        if (offset == 0) offset = maxY * 0.2f;
        binding.heartChart.getAxisLeft().setAxisMinimum(Math.max(0, minY - offset));
        binding.heartChart.getAxisLeft().setAxisMaximum(maxY + offset);

        binding.heartChart.invalidate();
        binding.heartChart.animateXY(500, 500);
        binding.heartChart.animateY(800, Easing.EaseInOutCubic);

    }

    @NonNull
    private BarData getBarData(String parameter, List<BarEntry> entries1, List<BarEntry> entries2) {
        BarData barData;

        if ("АД".equals(parameter)) {
            BarDataSet systolaSet = new BarDataSet(entries1, "Систола");
            systolaSet.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.food_action));

            BarDataSet diastolaSet = new BarDataSet(entries2, "Диастола");
            diastolaSet.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.chart_secondary));

            barData = new BarData(systolaSet, diastolaSet);
            barData.setBarWidth(0.3f);
            barData.groupBars(0.1f, 0.2f, 0f);
        } else {
            BarDataSet heartbeatSet = new BarDataSet(entries1, "ЧСС");
            heartbeatSet.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.food_action));
            barData = new BarData(heartbeatSet);
            barData.setBarWidth(0.2f);
        }

        return barData;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
