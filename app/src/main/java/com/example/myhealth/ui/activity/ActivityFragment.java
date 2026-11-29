package com.example.myhealth.ui.activity;

import android.os.Bundle;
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
import com.example.myhealth.databinding.FragmentActivityBinding;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.network.ApiClient;
import com.github.mikephil.charting.animation.Easing;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.ValueFormatter;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ActivityFragment extends Fragment {

    private FragmentActivityBinding binding;

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            ViewGroup container,
            Bundle savedInstanceState
    ) {
        binding = FragmentActivityBinding.inflate(inflater, container, false);
        com.example.myhealth.ui.ChartAppearance.apply(binding.barChart);

        binding.buttonAddCalory.setOnClickListener(v ->
                NavHostFragment.findNavController(this)
                        .navigate(R.id.addExerciseDiaryFragment)
        );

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

        viewModel.getCaloriesGraph().observe(getViewLifecycleOwner(), sessions -> {
            if (sessions == null || sessions.isEmpty()) {
                binding.barChart.clear();
                return;
            }

            List<BarEntry> entries = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            for (ExerciseSessionDto s : sessions) {
                labels.add(formatDate(s.performedAt)); // теперь будет "dd.MM"
            }

            for (int i = 0; i < sessions.size(); i++) {
                ExerciseSessionDto s = sessions.get(i);
                entries.add(new BarEntry(i, s.totalKcal));
                labels.add(formatDate(s.performedAt));
            }

            BarDataSet dataSet = new BarDataSet(entries, "Калории");
            BarData barData = new BarData(dataSet);
            barData.setBarWidth(0.2f);
            dataSet.setColor(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.food_action));


            binding.barChart.setData(barData);
            com.example.myhealth.ui.ChartAppearance.apply(binding.barChart);



            XAxis xAxis = binding.barChart.getXAxis();
            xAxis.setPosition(XAxis.XAxisPosition.BOTTOM);
            xAxis.setGranularity(1f);
            xAxis.setValueFormatter(new ValueFormatter() {
                @Override
                public String getFormattedValue(float value) {
                    int index = (int) value;
                    if (index >= 0 && index < labels.size()) {
                        return labels.get(index);
                    }
                    return "";
                }
            });


            binding.barChart.getAxisRight().setEnabled(false);
            binding.barChart.getDescription().setEnabled(false);
            binding.barChart.setFitBars(true);
            binding.barChart.invalidate();
            binding.barChart.animateXY(500, 500);
            binding.barChart.animateY(800, Easing.EaseInOutCubic);
        });

        TimePeriod[] periods = TimePeriod.values();
        ArrayAdapter<TimePeriod> adapterSpinner = new ArrayAdapter<>(
                requireContext(),
                android.R.layout.simple_spinner_item,
                periods
        );
        adapterSpinner.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );
        binding.timeForGraphic.setAdapter(adapterSpinner);

        binding.timeForGraphic.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent,
                            View view,
                            int position,
                            long id
                    ) {
                        viewModel.loadCaloriesForPeriod(periods[position]);
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                }
        );

        viewModel.getTotalTodayKcal().observe(getViewLifecycleOwner(), kcal -> {
            if (kcal != null) {
                binding.ViewTotalCalory.setText(String.valueOf(kcal));
            } else {
                binding.ViewTotalCalory.setText("0");
            }
        });

        viewModel.loadTotalTodayKcal();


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
                viewModel.calculateImt(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        return binding.getRoot();
    }


    private String formatDate(String datetime) {
        try {
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            SimpleDateFormat outputFormat = new SimpleDateFormat("dd.MM", Locale.US);
            Date date = inputFormat.parse(datetime);
            return outputFormat.format(date);
        } catch (ParseException e) {
            return "";
        }
    }


    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
