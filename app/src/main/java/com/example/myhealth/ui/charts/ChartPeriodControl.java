package com.example.myhealth.ui.charts;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;
import com.example.myhealth.R;
import com.example.myhealth.ui.diary.DiaryDates;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.MaterialDatePicker;
import java.time.LocalDate;

/** The same presets and range picker as the nutrition summary. */
public final class ChartPeriodControl {
    private static final String PICKER = "chart-date-range";
    private final Fragment owner;
    private final Spinner spinner;
    private final MaterialButton button;
    private final Runnable changed;
    private int preset;
    private ChartDateRange range;

    public ChartPeriodControl(Fragment owner, Spinner spinner, MaterialButton button, Bundle state, Runnable changed) {
        this.owner=owner; this.spinner=spinner; this.button=button; this.changed=changed;
        preset=state==null?0:state.getInt("preset",0);
        range=state==null?ChartDateRange.preset(LocalDate.now(),0):new ChartDateRange(
                LocalDate.parse(state.getString("from")),LocalDate.parse(state.getString("to")));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(owner.requireContext(),android.R.layout.simple_spinner_item,
                new String[]{owner.getString(R.string.diary_day),owner.getString(R.string.diary_week),
                        owner.getString(R.string.diary_month),owner.getString(R.string.diary_custom_period)});
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter); spinner.setSelection(preset);
        updateLabel();
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent,View view,int position,long id) {
                if(position==preset)return;
                if(position==3){ showPicker(); return; }
                preset=position; range=ChartDateRange.preset(LocalDate.now(),preset);updateLabel();changed.run();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        button.setOnClickListener(v -> showPicker());
    }
    public ChartDateRange range() { return range; }
    public Bundle save() {
        Bundle state=new Bundle();state.putInt("preset",preset);
        state.putString("from",range.from.toString());state.putString("to",range.to.toString());return state;
    }
    private void updateLabel() {
        button.setText(owner.getString(R.string.diary_period_dates,DiaryDates.display(range.from),DiaryDates.display(range.to)));
    }
    private void showPicker() {
        if(owner.getChildFragmentManager().findFragmentByTag(PICKER)!=null)return;
        MaterialDatePicker<Pair<Long,Long>> picker=MaterialDatePicker.Builder.dateRangePicker()
                .setTitleText(R.string.chart_choose_period)
                .setSelection(new Pair<>(DiaryDates.pickerValue(range.from),DiaryDates.pickerValue(range.to))).build();
        attach(picker);picker.show(owner.getChildFragmentManager(),PICKER);
    }
    @SuppressWarnings("unchecked") public void reconnectPicker() {
        Fragment restored=owner.getChildFragmentManager().findFragmentByTag(PICKER);
        if(restored instanceof MaterialDatePicker)attach((MaterialDatePicker<Pair<Long,Long>>)restored);
    }
    private void attach(MaterialDatePicker<Pair<Long,Long>> picker) {
        picker.clearOnPositiveButtonClickListeners();picker.clearOnDismissListeners();
        picker.addOnPositiveButtonClickListener(value -> {
            if(value.first==null||value.second==null||owner.getView()==null)return;
            range=new ChartDateRange(DiaryDates.fromPicker(value.first),DiaryDates.fromPicker(value.second));
            preset=3;spinner.setSelection(preset);updateLabel();changed.run();
        });
        picker.addOnDismissListener(dialog -> { if(owner.getView()!=null)spinner.setSelection(preset); });
    }
}
