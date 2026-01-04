package com.example.myhealth.ui.heart;

import android.graphics.Color;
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

import com.example.myhealth.databinding.FragmentHeartBinding;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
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

        setupArmSpinner();
        setupHeartParameterSpinner();
        setupDayWeekMonthSpinner();
        setupButton();

        setupSpinnerListeners();
        reloadChart(); // сразу загружаем график при старте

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
            if (!isAdded() || binding == null) return; // защита от падения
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

        List<Entry> entries1 = new ArrayList<>();
        List<Entry> entries2 = new ArrayList<>();
        List<String> labels = new ArrayList<>();

        for (int i = 0; i < data.size(); i++) {
            HeartParameterDto item = data.get(i);
            String[] parts = item.datetime.split(" ");
            labels.add(parts.length > 1 ? parts[1] : item.datetime);

            if ("АД".equals(parameter)) {
                entries1.add(new Entry(i, item.systola));
                entries2.add(new Entry(i, item.diastola));
            } else {
                entries1.add(new Entry(i, item.heartbeat));
            }
        }

        BarData barData = getBarData(parameter, entries1, entries2);
        binding.heartChart.setData(barData);

        binding.heartChart.getDescription().setEnabled(false);
        binding.heartChart.getAxisRight().setEnabled(false);

        XAxis xAxis = binding.heartChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));

        binding.heartChart.invalidate();
    }

    @NonNull
    private static BarData getBarData(String parameter, List<Entry> entries1, List<Entry> entries2) {
        BarData barData;

        List<BarEntry> barEntries1 = new ArrayList<>();
        List<BarEntry> barEntries2 = new ArrayList<>();

        for (Entry e : entries1) {
            barEntries1.add(new BarEntry(e.getX(), e.getY()));
        }
        for (Entry e : entries2) {
            barEntries2.add(new BarEntry(e.getX(), e.getY()));
        }

        if ("АД".equals(parameter)) {
            BarDataSet systolaSet = new BarDataSet(barEntries1, "Систола");
            systolaSet.setColor(Color.parseColor("#716A6D"));
            BarDataSet diastolaSet = new BarDataSet(barEntries2, "Диастола");
            diastolaSet.setColor(Color.parseColor("#51797d"));

            barData = new BarData(systolaSet, diastolaSet);
            barData.setBarWidth(0.1f);
            barData.groupBars(0f, 0.1f, 0f); // группировка систола/диастола
        } else {
            BarDataSet heartbeatSet = new BarDataSet(barEntries1, "ЧСС");
            heartbeatSet.setColor(Color.parseColor("#9B4C4C"));
            barData = new BarData(heartbeatSet);
            barData.setBarWidth(0.1f);
        }

        return barData;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
