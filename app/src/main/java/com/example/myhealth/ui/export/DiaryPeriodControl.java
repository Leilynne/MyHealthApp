package com.example.myhealth.ui.export;

import android.os.Bundle;
import androidx.core.util.Pair;
import androidx.fragment.app.Fragment;
import com.example.myhealth.R;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.ui.diary.DiaryDates;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.datepicker.MaterialDatePicker;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/** One calendar range shared by the diary list and its complete export. */
public final class DiaryPeriodControl {
    public static final String RANGE = "diary_range";
    private static final String PICKER = "diary-export-period";
    private final Fragment owner;
    private final MaterialButton button;
    private final Runnable changed;
    private ChartDateRange range;
    public DiaryPeriodControl(
            Fragment owner, MaterialButton button, Bundle state, Runnable changed) {
        this.owner = owner;
        this.button = button;
        this.changed = changed;
        Bundle saved = state == null ? null : state.getBundle(RANGE);
        if (saved == null && owner.getArguments() != null)
            saved = owner.getArguments().getBundle(RANGE);
        range = saved == null ? ChartDateRange.preset(LocalDate.now(), 0)
                              : new ChartDateRange(LocalDate.parse(saved.getString("from")),
                                        LocalDate.parse(saved.getString("to")));
        updateLabel();
        button.setOnClickListener(v -> showPicker());
    }
    public void setEnabled(boolean enabled) {
        button.setEnabled(enabled);
    }
    public Bundle save() {
        Bundle state = new Bundle();
        state.putString("from", range.from.toString());
        state.putString("to", range.to.toString());
        return state;
    }
    public Bundle snapshot() {
        Bundle state = save();
        ZoneId zone = ZoneId.systemDefault();
        state.putString("zone", zone.getId());
        state.putString("datetimeFrom", range.from.atStartOfDay(zone).toInstant().toString());
        state.putString(
                "datetimeTo", range.to.plusDays(1).atStartOfDay(zone).toInstant().toString());
        return state;
    }
    public Map<String, String> filters() {
        Bundle state = snapshot();
        return Map.of("datetimeFrom", state.getString("datetimeFrom"), "datetimeTo",
                state.getString("datetimeTo"));
    }
    private void updateLabel() {
        button.setText(owner.getString(R.string.diary_period_dates, DiaryDates.display(range.from),
                DiaryDates.display(range.to)));
    }
    private void showPicker() {
        if (owner.getChildFragmentManager().findFragmentByTag(PICKER) != null)
            return;
        MaterialDatePicker<Pair<Long, Long>> picker =
                MaterialDatePicker.Builder.dateRangePicker()
                        .setTitleText(R.string.diary_choose_period)
                        .setSelection(new Pair<>(DiaryDates.pickerValue(range.from),
                                DiaryDates.pickerValue(range.to)))
                        .build();
        attach(picker);
        picker.show(owner.getChildFragmentManager(), PICKER);
    }
    @SuppressWarnings("unchecked")
    public void reconnect() {
        Fragment restored = owner.getChildFragmentManager().findFragmentByTag(PICKER);
        if (restored instanceof MaterialDatePicker)
            attach((MaterialDatePicker<Pair<Long, Long>>) restored);
    }
    private void attach(MaterialDatePicker<Pair<Long, Long>> picker) {
        picker.clearOnPositiveButtonClickListeners();
        picker.addOnPositiveButtonClickListener(value -> {
            if (value.first == null || value.second == null || owner.getView() == null)
                return;
            range = new ChartDateRange(
                    DiaryDates.fromPicker(value.first), DiaryDates.fromPicker(value.second));
            updateLabel();
            changed.run();
        });
    }
}
