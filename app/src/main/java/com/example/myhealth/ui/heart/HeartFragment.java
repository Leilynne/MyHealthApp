package com.example.myhealth.ui.heart;

import android.os.Bundle;
import androidx.annotation.Nullable;
import com.example.myhealth.ui.charts.ChartPeriodControl;
import com.example.myhealth.network.ApiClient;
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
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.interfaces.datasets.IBarDataSet;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class HeartFragment extends Fragment {

    private FragmentHeartBinding binding;
    private HeartViewModel heartViewModel;
    private HeartFormWarnings formWarnings;
    private int chartRequest = 0;
    private ChartPeriodControl periodControl;
    private HeartChartLoader chartLoader;
    private WatchHeartChartLoader watchChartLoader;
    private boolean watchMode;
    private int manualMetric;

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
            Bundle args = new Bundle();
            args.putBundle(com.example.myhealth.ui.export.DiaryPeriodControl.RANGE, periodControl.save());
            navController.navigate(R.id.fragment_heart_diary, args);
        });



        setupArmSpinner();
        formWarnings = new HeartFormWarnings(binding.pulseInput, binding.systolicInput,
                binding.diastolicInput, binding.pressureWarning, binding.armEnum);
        setupHeartParameterSpinner();
        chartLoader = new HeartChartLoader(requireContext(), ApiClient.getApiService());
        watchChartLoader = new WatchHeartChartLoader(requireContext(), ApiClient.getApiService());
        periodControl = new ChartPeriodControl(this, binding.dayWeekMonthEnum, binding.heartDateRange,
                savedInstanceState == null ? null : savedInstanceState.getBundle("heart_chart_range"), this::reloadChart);
        setupButton();
        setupSpinnerListeners();
        setupSourceSpinner(savedInstanceState);
        binding.watchHeartConnection.setOnClickListener(v -> startActivity(new android.content.Intent(
                requireContext(), com.example.myhealth.health.HealthConnectActivity.class)));
        binding.retryHeartChart.setOnClickListener(v -> reloadChart());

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

    private void setupSourceSpinner(Bundle state) {
        watchMode = state != null && state.getBoolean("watch_heart_mode", false);
        manualMetric = state == null ? 0 : state.getInt("manual_heart_metric", 0);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item,
                new String[]{getString(R.string.watch_heart_manual), getString(R.string.watch_heart_watch)});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.heartChartMode.setAdapter(adapter);
        binding.heartChartMode.setSelection(watchMode ? 1 : 0);
        binding.heartParameterEnum.setSelection(watchMode ? 1 : manualMetric);
        binding.heartParameterEnum.setEnabled(!watchMode);
        binding.heartChartMode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                boolean selected = position == 1;
                if (selected == watchMode) return;
                if (selected) manualMetric = binding.heartParameterEnum.getSelectedItemPosition();
                watchMode = selected;
                binding.heartParameterEnum.setEnabled(!selected);
                binding.heartParameterEnum.setSelection(selected ? 1 : manualMetric);
                reloadChart();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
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

    private void setupButton() {
        binding.buttonAddHeart.setOnClickListener(v -> {
            formWarnings.show();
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

    private String getSelectedParameter() {
        return binding.heartParameterEnum.getSelectedItem().toString();
    }

    private void setupSpinnerListeners() {
        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                formWarnings.clear();
                reloadChart();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        };

        binding.heartParameterEnum.setOnItemSelectedListener(listener);
    }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state); periodControl.reconnectPicker();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        if (periodControl != null) state.putBundle("heart_chart_range", periodControl.save());
        state.putBoolean("watch_heart_mode", watchMode);
        state.putInt("manual_heart_metric", watchMode ? manualMetric : binding == null ? manualMetric : binding.heartParameterEnum.getSelectedItemPosition());
    }

    private void reloadChart() {
        if (binding == null || periodControl == null || chartLoader == null) return;
        chartLoader.cancel();
        watchChartLoader.cancel();
        binding.heartChart.setVisibility(watchMode ? View.GONE : View.VISIBLE);
        binding.watchHeartChart.setVisibility(watchMode ? View.VISIBLE : View.GONE);
        binding.watchHeartConnection.setVisibility(watchMode ? View.VISIBLE : View.GONE);
        binding.heartMetricLabel.setVisibility(watchMode ? View.GONE : View.VISIBLE);
        binding.heartParameterEnum.setVisibility(watchMode ? View.GONE : View.VISIBLE);
        binding.watchHeartPlaceholder.setVisibility(View.GONE);
        binding.heartChartDetails.setVisibility(View.VISIBLE);
        boolean singleDay = periodControl.range().singleDay();
        String parameter = getSelectedParameter();
        binding.heartChart.clear();
        binding.heartChart.setNoDataText(getString(R.string.activity_chart_loading));
        binding.heartChartDetails.setText(R.string.activity_chart_loading);
        binding.retryHeartChart.setVisibility(View.GONE);
        binding.heartChart.invalidate();
        int request = ++chartRequest;
        if (watchMode) {
            binding.watchHeartChart.clear();
            binding.watchHeartChart.setNoDataText(getString(R.string.activity_chart_loading));
            binding.watchHeartChart.invalidate();
            android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
            int plotWidthDp = binding.watchHeartChart.getWidth() > 0
                    ? Math.round(binding.watchHeartChart.getWidth() / metrics.density) - 48
                    : Math.round(metrics.widthPixels / metrics.density) - 120;
            watchChartLoader.load(periodControl.range(), plotWidthDp, data -> {
                if (binding != null && request == chartRequest)
                    WatchHeartChart.draw(binding.watchHeartChart, binding.watchHeartPlaceholder, binding.heartChartDetails, data, periodControl.range().singleDay(), periodControl.range().zone);
            }, code -> {
                if (binding == null || request != chartRequest) return;
                int message = code == 404 || code == 405 || code == 501 ? R.string.watch_heart_unavailable
                        : code == 400 ? R.string.watch_heart_range : R.string.activity_chart_failed;
                binding.watchHeartChart.setVisibility(View.GONE);
                binding.watchHeartPlaceholder.setText(message);
                binding.watchHeartPlaceholder.setVisibility(View.VISIBLE);
                binding.heartChartDetails.setVisibility(View.GONE);
                binding.retryHeartChart.setVisibility(View.VISIBLE);
                binding.watchHeartChart.invalidate();
            });
            return;
        }
        chartLoader.load(periodControl.range(), data -> {
            if (binding != null && request == chartRequest) drawChart(data, parameter, singleDay);
        }, () -> {
            if (binding == null || request != chartRequest) return;
            binding.heartChart.setNoDataText(getString(R.string.activity_chart_failed));
            binding.heartChartDetails.setText(R.string.activity_chart_failed);
            binding.retryHeartChart.setVisibility(View.VISIBLE);
            binding.heartChart.invalidate();
        });
    }

    private void drawChart(List<HeartParameterDto> data, String parameter, boolean singleDay) {
        if (binding == null) return;
        com.example.myhealth.ui.ChartAppearance.apply(binding.heartChart);
        binding.heartChart.highlightValues(null);
        binding.heartChartDetails.setVisibility(data == null || data.isEmpty() ? View.GONE : View.VISIBLE);
        binding.heartChartDetails.setText(R.string.heart_chart_tap_hint);
        if (data == null || data.isEmpty()) {
            binding.heartChart.clear();
            binding.heartChart.invalidate();
            return;
        }

        final java.time.ZoneId zone = periodControl.range().zone;
        boolean pressure = "АД".equals(parameter);
        HeartChartData model = HeartChartData.build(data, pressure, singleDay, zone);
        List<IBarDataSet> sets = new ArrayList<>();
        float maxY = 0;
        for (HeartChartData.Series series : model.series) {
            List<BarEntry> entries = new ArrayList<>();
            for (HeartChartData.Point point : series.points) {
                entries.add(new BarEntry(point.x, point.value, point.measurement));
                maxY = Math.max(maxY, point.value);
            }
            BarDataSet set = new BarDataSet(entries, series.label);
            int color = R.color.food_action;
            if (pressure) {
                if ("left".equals(series.arm)) {
                    color = series.upper ? R.color.heart_left_upper : R.color.heart_left_lower;
                } else if ("right".equals(series.arm)) {
                    color = series.upper ? R.color.heart_right_upper : R.color.heart_right_lower;
                } else {
                    color = series.upper ? R.color.app_text : R.color.app_text_secondary;
                }
            }
            set.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), color));
            sets.add(set);
        }
        BarData barData = new BarData(sets);
        barData.setBarWidth(pressure ? 0.3f : 0.4f);
        barData.setDrawValues(false);
        binding.heartChart.setData(barData);
        com.example.myhealth.ui.ChartAppearance.apply(binding.heartChart);
        binding.heartChart.getLegend().setTextSize(12f);
        binding.heartChart.getLegend().setWordWrapEnabled(true);
        binding.heartChart.getLegend().setXEntrySpace(12f);
        binding.heartChart.getLegend().setYEntrySpace(6f);

        XAxis xAxis = binding.heartChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setAxisMinimum(-0.5f);
        xAxis.setAxisMaximum(model.labels.size() - 0.5f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(model.labels));
        xAxis.setLabelRotationAngle(-45f);
        xAxis.setDrawLabels(true);
        xAxis.setLabelCount(Math.min(5, Math.max(2, model.labels.size())), false);

        // Bars represent absolute values, so their baseline stays at zero.
        binding.heartChart.getAxisLeft().setAxisMinimum(0);
        binding.heartChart.getAxisLeft().setAxisMaximum(Math.max(1, maxY * 1.15f));
        binding.heartChart.notifyDataSetChanged();
        binding.heartChart.fitScreen();
        binding.heartChart.setVisibleXRangeMaximum(singleDay ? 6f : 4f);
        binding.heartChart.moveViewToX(0);
        binding.heartChart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry entry, Highlight highlight) {
                HeartParameterDto item = (HeartParameterDto) entry.getData();
                String time = ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", zone);
                binding.heartChartDetails.setText(pressure
                        ? getString(R.string.heart_chart_pressure_details, time,
                                HeartChartData.armLabel(item.arm), item.systola, item.diastola)
                        : getString(R.string.heart_chart_pulse_details, time, item.heartbeat));
            }

            @Override
            public void onNothingSelected() {
                binding.heartChartDetails.setText(R.string.heart_chart_tap_hint);
            }
        });
        binding.heartChart.invalidate();
        binding.heartChart.animateY(500, Easing.EaseInOutCubic);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        chartRequest++;
        if (chartLoader != null) chartLoader.cancel();
        if (watchChartLoader != null) watchChartLoader.cancel();
        chartLoader = null;
        watchChartLoader = null;
        formWarnings = null;
        binding = null;
    }
}
