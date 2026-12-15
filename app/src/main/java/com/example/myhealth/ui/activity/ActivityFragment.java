package com.example.myhealth.ui.activity;

import android.os.Bundle;
import androidx.annotation.Nullable;
import com.example.myhealth.ui.charts.ChartPeriodControl;
import com.github.mikephil.charting.charts.BarLineChartBase;
import com.github.mikephil.charting.data.LineData;
import com.github.mikephil.charting.data.LineDataSet;
import com.github.mikephil.charting.formatter.ValueFormatter;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.myhealth.R;
import com.example.myhealth.time.ApiDateTime;
import com.example.myhealth.databinding.FragmentActivityBinding;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.validation.DecimalInput;
import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.interfaces.datasets.IBarDataSet;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ActivityFragment extends Fragment {

    private FragmentActivityBinding binding;
    private ActivityChartLoader chartLoader;
    private int selectedMode;
    private ChartPeriodControl periodControl;

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState
    ) {
        if (savedInstanceState != null) {
            selectedMode = savedInstanceState.getInt("chart_mode", 0);
        }
        binding = FragmentActivityBinding.inflate(inflater, container, false);
        com.example.myhealth.ui.ChartAppearance.apply(binding.barChart);
        chartLoader = new ActivityChartLoader(requireContext(), ApiClient.getApiService());

        binding.buttonAddCalory.setOnClickListener(v ->
                NavHostFragment.findNavController(this)
                        .navigate(R.id.addExerciseDiaryFragment)
        );

        binding.toWeightDiary.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putBundle(com.example.myhealth.ui.export.DiaryPeriodControl.RANGE, periodControl.save());
            NavHostFragment.findNavController(this).navigate(R.id.fragment_weight_diary, args);
        });

        UserRepository repository = new UserRepository(
                requireContext(),
                ApiClient.getApiService()
        );

        ExerciseRepository exerciseRepository = new ExerciseRepository(
                requireContext(),
                ApiClient.getApiService()
        );

        ActivityViewModel viewModel = new ViewModelProvider(
                this,
                new ActivityViewModelFactory(repository, exerciseRepository)
        ).get(ActivityViewModel.class);

        viewModel.getTargetWeight().observe(getViewLifecycleOwner(), value -> {
            if (value != null) {
                binding.viewTargetWeight.setText(getString(R.string.weight_kg_value, DecimalInput.format(value)));
            }
        });

        viewModel.getImt().observe(getViewLifecycleOwner(), value -> {
            if (value == null) {
                binding.myIMT.setText("—");
                binding.bmiCategory.setText("");
                binding.bmiCategory.setVisibility(View.GONE);
            } else {
                binding.myIMT.setText(String.format(Locale.getDefault(), "%.1f", value));
                binding.bmiCategory.setText(categoryLabel(Bmi.category(value)));
                binding.bmiCategory.setVisibility(View.VISIBLE);
            }
        });

        binding.buttonAddWeight.setOnClickListener(v -> {
            try {
                double weight = DecimalInput.parse(binding.myWeightEdit.getText().toString());
                binding.weightInput.setError(null);
                viewModel.saveWeight(weight);
            } catch (IllegalArgumentException error) {
                binding.weightInput.setError(error.getMessage());
            }
        });
        viewModel.getSavingWeight().observe(getViewLifecycleOwner(), saving -> {
            boolean pending = Boolean.TRUE.equals(saving);
            binding.buttonAddWeight.setEnabled(!pending);
            binding.myWeightEdit.setEnabled(!pending);
            binding.buttonAddWeight.setText(pending ? R.string.weight_saving : R.string.weight_record);
        });
        viewModel.getWeightSaveMessage().observe(getViewLifecycleOwner(), message -> {
            binding.weightSaveStatus.setVisibility(message == null ? View.GONE : View.VISIBLE);
            if (message != null) binding.weightSaveStatus.setText(message);
            if (message != null && message == R.string.weight_saved && selectedMode == 1) reloadChart();
        });

        setupChartControls(savedInstanceState);
        binding.toActivityDiary.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putBundle(com.example.myhealth.ui.export.DiaryPeriodControl.RANGE, periodControl.save());
            androidx.navigation.Navigation.findNavController(requireActivity(), R.id.nav_host_fragment_activity_main)
                    .navigate(R.id.fragment_activity_diary, args);
        });




        binding.myWeightEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after
            ) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count
            ) {
                binding.weightInput.setError(null);
                binding.weightInput.setErrorEnabled(false);
                viewModel.calculateImt(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        return binding.getRoot();
    }


    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        periodControl.reconnectPicker();
        com.example.myhealth.time.DayChangeObserver.bind(this, this::refreshTodayEnergy);
    }


    private void setupChartControls(Bundle state) {
        ArrayAdapter<String> modes = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item,
                new String[]{getString(R.string.activity_chart_mode), getString(R.string.activity_chart_weight)});
        modes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.activityParameterEnum.setAdapter(modes);
        binding.activityParameterEnum.setSelection(selectedMode);
        periodControl = new ChartPeriodControl(this, binding.timeForGraphic, binding.activityDateRange,
                state == null ? null : state.getBundle("chart_range"), this::reloadChart);
        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedMode = binding.activityParameterEnum.getSelectedItemPosition();
                reloadChart();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };
        binding.activityParameterEnum.setOnItemSelectedListener(listener);
        binding.retryActivityChart.setOnClickListener(v -> reloadChart());
    }

    @Override public void onResume() {
        super.onResume();
        if (binding != null && chartLoader != null && periodControl != null) { reloadChart(); }
    }

    private retrofit2.Call<?> todayRequest;
    private void refreshTodayEnergy() {
        if (binding == null) return;
        if (todayRequest != null) todayRequest.cancel();
        String owner = requireContext().getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null);
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        String day = java.time.LocalDate.now(zone).toString();
        binding.activityEnergyTitle.setText(R.string.activity_energy_total);
        binding.ViewTotalCalory.setText("—");
        retrofit2.Call<com.example.myhealth.health.ActivitySummary> call = ApiClient.getApiService().getActivitySummary(day, day,
                zone.getId(), owner == null ? null : new com.example.myhealth.network.SessionScope(owner));
        todayRequest = call;
        call.enqueue(new retrofit2.Callback<com.example.myhealth.health.ActivitySummary>() {
            private boolean current() { return binding != null && java.util.Objects.equals(owner,
                    requireContext().getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null)); }
            @Override public void onResponse(retrofit2.Call<com.example.myhealth.health.ActivitySummary> request,
                    retrofit2.Response<com.example.myhealth.health.ActivitySummary> response) {
                if (!current() || request != todayRequest) return;
                if (response.code() == 404) {
                    String token = requireContext().getSharedPreferences("MyHealthPrefs", 0).getString("auth_token", "");
                    retrofit2.Call<TodayTotalResponse> old = ApiClient.getApiService().getTodayTotal("Bearer " + token, day, zone.getId()); todayRequest = old;
                    old.enqueue(new retrofit2.Callback<TodayTotalResponse>() {
                        @Override public void onResponse(retrofit2.Call<TodayTotalResponse> c, retrofit2.Response<TodayTotalResponse> r) {
                            if (current() && c == todayRequest && r.isSuccessful() && r.body() != null) { binding.activityEnergyTitle.setText(R.string.activity_energy_manual); binding.ViewTotalCalory.setText(DecimalInput.formatCalories(r.body().totalTodayKcal)); }
                        }
                        @Override public void onFailure(retrofit2.Call<TodayTotalResponse> c, Throwable e) {}
                    }); return;
                }
                com.example.myhealth.health.ActivitySummary body = response.body();
                if (response.isSuccessful() && body != null && body.getDays() != null && body.getDays().size() == 1 && zone.getId().equals(body.getTimeZone())) {
                    com.example.myhealth.health.ActivitySummaryDay value = body.getDays().get(0);
                    if (value != null && day.equals(value.getDate()) && value.getTotalKcal() != null && Double.isFinite(value.getTotalKcal())) {
                        binding.activityEnergyTitle.setText(value.getHasWatchData() ? R.string.activity_energy_total : R.string.activity_energy_manual);
                        binding.ViewTotalCalory.setText(DecimalInput.formatCalories(value.getTotalKcal()));
                    }
                }
            }
            @Override public void onFailure(retrofit2.Call<com.example.myhealth.health.ActivitySummary> c, Throwable e) {}
        });
    }

    private void reloadChart() {
        if (binding == null || chartLoader == null) return;
        binding.barChart.setVisibility(selectedMode == 1 ? View.GONE : View.VISIBLE);
        binding.weightLineChart.setVisibility(selectedMode == 1 ? View.VISIBLE : View.GONE);
        activeChart().clear();
        com.example.myhealth.ui.ChartAppearance.apply(activeChart());
        activeChart().setNoDataText(getString(R.string.activity_chart_loading));
        activeChart().invalidate();
        binding.activityChartDetails.setVisibility(View.VISIBLE);
        binding.activityChartDetails.setText(R.string.activity_chart_loading);
        binding.retryActivityChart.setVisibility(View.GONE);
        chartLoader.load(selectedMode == 1, periodControl.range(), new ActivityChartLoader.Listener() {
            @Override public void loaded(ActivityChartData data) {
                if (binding != null) drawChart(data);
            }
            @Override public void failed() {
                if (binding == null) return;
                activeChart().setNoDataText(getString(R.string.activity_chart_failed));
                activeChart().invalidate();
                binding.activityChartDetails.setText(R.string.activity_chart_failed);
                binding.retryActivityChart.setVisibility(View.VISIBLE);
            }
        });
    }

    private BarLineChartBase<?> activeChart() {
        return selectedMode == 1 ? binding.weightLineChart : binding.barChart;
    }

    private void drawChart(ActivityChartData model) {
        final java.time.ZoneId zone = periodControl.range().zone;
        if (model.weightMode) { drawWeightLine(model); return; }
        binding.barChart.highlightValues(null);
        com.example.myhealth.ui.ChartAppearance.apply(binding.barChart);
        binding.activityChartDetails.setVisibility(model.points.isEmpty() ? View.GONE : View.VISIBLE);
        binding.activityChartDetails.setText(R.string.activity_chart_tap_hint);
        if (model.points.isEmpty()) {
            binding.barChart.clear();
            binding.barChart.invalidate();
            return;
        }
        List<BarEntry> first = new ArrayList<>(), second = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        float maxY = 0;
        for (int i = 0; i < model.points.size(); i++) {
            ActivityChartData.Point point = model.points.get(i);
            labels.add(point.label);
            float value = (float) (model.weightMode ? point.weight : point.spent);
            if (model.weightMode || point.spentKnown) first.add(new BarEntry(model.weightMode ? i : i - 0.18f, value, point));
            maxY = Math.max(maxY, value);
            if (!model.weightMode) {
                second.add(new BarEntry(i + 0.18f, (float) point.consumed, point));
                maxY = Math.max(maxY, (float) point.consumed);
            }
        }
        BarDataSet primary = new BarDataSet(first, getString(model.weightMode
                ? R.string.activity_chart_weight_series : R.string.activity_chart_spent));
        primary.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.food_action));
        List<IBarDataSet> sets = new ArrayList<>();
        sets.add(primary);
        if (!model.weightMode) {
            BarDataSet consumed = new BarDataSet(second, getString(R.string.activity_chart_consumed));
            consumed.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.chart_secondary));
            sets.add(consumed);
        }
        BarData data = new BarData(sets);
        data.setBarWidth(model.weightMode ? 0.4f : 0.3f);
        data.setDrawValues(false);
        binding.barChart.setData(data);
        com.example.myhealth.ui.ChartAppearance.apply(binding.barChart);
        binding.barChart.getLegend().setTextSize(12f);
        binding.barChart.getLegend().setWordWrapEnabled(true);
        binding.barChart.getLegend().setXEntrySpace(12f);
        binding.barChart.getLegend().setYEntrySpace(6f);
        XAxis xAxis = binding.barChart.getXAxis();
        xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
        xAxis.setGranularity(1f);
        xAxis.setAxisMinimum(-0.5f);
        xAxis.setAxisMaximum(model.points.size() - 0.5f);
        xAxis.setValueFormatter(new IndexAxisValueFormatter(labels));
        xAxis.setLabelRotationAngle(-45f);
        xAxis.setDrawLabels(true);
        xAxis.setLabelCount(Math.min(5, Math.max(2, labels.size())), false);
        binding.barChart.getAxisLeft().setGranularity(1f);
        binding.barChart.getAxisLeft().setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float value) {
                return DecimalInput.formatCalories(value);
            }
        });
        binding.barChart.getAxisLeft().setAxisMinimum(0);
        binding.barChart.getAxisLeft().setAxisMaximum(Math.max(1, maxY * 1.15f));
        binding.barChart.notifyDataSetChanged();
        binding.barChart.fitScreen();
        binding.barChart.setVisibleXRangeMaximum(periodControl.range().singleDay() ? 6f : 4f);
        // Daily calorie ranges include quiet days: open the most recent days first.
        binding.barChart.moveViewToX(model.weightMode ? 0 : Math.max(0,
                model.points.size() - (periodControl.range().singleDay() ? 6 : 4)));
        binding.barChart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override public void onValueSelected(Entry entry, Highlight highlight) {
                if (binding == null) return;
                ActivityChartData.Point point = (ActivityChartData.Point) entry.getData();
                binding.activityChartDetails.setText(model.weightMode
                        ? getString(R.string.activity_chart_weight_details,
                                ApiDateTime.format(point.datetime, "dd.MM.yyyy HH:mm", zone), DecimalInput.format(point.weight))
                        : getString(point.manualOnly ? R.string.activity_chart_manual_calorie_details : R.string.activity_chart_calorie_details,
                                java.time.LocalDate.parse(point.datetime).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")),
                                point.spentKnown ? DecimalInput.formatCalories(point.spent) : getString(R.string.activity_missing_energy), DecimalInput.formatCalories(point.consumed)));
            }
            @Override public void onNothingSelected() {
                if (binding != null) binding.activityChartDetails.setText(R.string.activity_chart_tap_hint);
            }
        });
        binding.barChart.invalidate();
        binding.barChart.animateY(500, Easing.EaseInOutCubic);
    }

    private void drawWeightLine(ActivityChartData model) {
        final java.time.ZoneId zone = periodControl.range().zone;
        com.example.myhealth.ui.ChartAppearance.apply(binding.weightLineChart);
        binding.weightLineChart.highlightValues(null);
        binding.activityChartDetails.setVisibility(model.points.isEmpty() ? View.GONE : View.VISIBLE);
        binding.activityChartDetails.setText(R.string.weight_chart_tap_hint);
        if (model.points.isEmpty()) {
            binding.weightLineChart.clear(); binding.weightLineChart.invalidate(); return;
        }
        java.time.Instant origin = ApiDateTime.parse(model.points.get(0).datetime);
        List<Entry> entries = new ArrayList<>();
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (ActivityChartData.Point point : model.points) {
            float x = java.time.Duration.between(origin, ApiDateTime.parse(point.datetime)).toMillis() / 3600000f;
            entries.add(new Entry(x, (float) point.weight, point));
            minY = Math.min(minY, (float) point.weight); maxY = Math.max(maxY, (float) point.weight);
        }
        LineDataSet series = new LineDataSet(entries, getString(R.string.activity_chart_weight_series));
        int color = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.food_action);
        series.setColor(color); series.setCircleColor(color); series.setHighLightColor(color);
        series.setLineWidth(2.5f); series.setCircleRadius(4f); series.setDrawCircleHole(false);
        series.setMode(LineDataSet.Mode.LINEAR); series.setDrawValues(false);
        binding.weightLineChart.setData(new LineData(series));
        XAxis axis = binding.weightLineChart.getXAxis();
        axis.setPosition(XAxis.XAxisPosition.BOTTOM);
        float lastX = entries.get(entries.size() - 1).getX();
        float pad = Math.max(0.1f, lastX * 0.04f);
        axis.setAxisMinimum(-pad); axis.setAxisMaximum(lastX + pad);
        axis.setLabelCount(4, false); axis.setLabelRotationAngle(-45f);
        boolean singleDay = periodControl.range().singleDay();
        axis.setValueFormatter(new ValueFormatter() {
            @Override public String getFormattedValue(float x) {
                return ApiDateTime.format(origin.plusMillis(Math.round(x * 3600000d)).toString(),
                        singleDay ? "HH:mm" : "dd.MM HH:mm", zone);
            }
        });
        float margin = Math.max(0.5f, (maxY - minY) * 0.15f);
        binding.weightLineChart.getAxisLeft().setAxisMinimum(Math.max(0, minY - margin));
        binding.weightLineChart.getAxisLeft().setAxisMaximum(maxY + margin);
        binding.weightLineChart.getLegend().setTextSize(12f);
        binding.weightLineChart.setExtraBottomOffset(20f);
        binding.weightLineChart.notifyDataSetChanged(); binding.weightLineChart.fitScreen();
        binding.weightLineChart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override public void onValueSelected(Entry entry, Highlight highlight) {
                if (binding == null) return;
                ActivityChartData.Point point = (ActivityChartData.Point) entry.getData();
                binding.activityChartDetails.setText(getString(R.string.activity_chart_weight_details,
                        ApiDateTime.format(point.datetime, "dd.MM.yyyy HH:mm", zone), DecimalInput.format(point.weight)));
            }
            @Override public void onNothingSelected() {
                if (binding != null) binding.activityChartDetails.setText(R.string.weight_chart_tap_hint);
            }
        });
        binding.weightLineChart.invalidate(); binding.weightLineChart.animateY(500);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("chart_mode", selectedMode);
        if (periodControl != null) state.putBundle("chart_range", periodControl.save());
    }

    private int categoryLabel(Bmi.Category category) {
        switch (category) {
            case UNDERWEIGHT: return R.string.bmi_underweight;
            case NORMAL: return R.string.bmi_normal;
            case OVERWEIGHT: return R.string.bmi_overweight;
            case OBESITY_I: return R.string.bmi_obesity_i;
            case OBESITY_II: return R.string.bmi_obesity_ii;
            default: return R.string.bmi_obesity_iii;
        }
    }


    @Override
    public void onDestroyView() {
        if (todayRequest != null) todayRequest.cancel();
        if (chartLoader != null) chartLoader.cancel();
        chartLoader = null;
        super.onDestroyView();
        binding = null;
    }
}
