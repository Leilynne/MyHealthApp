package com.example.myhealth.ui.profile;

import android.content.Context;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.example.myhealth.R;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.function.Consumer;

public final class BirthDates {
    private BirthDates() {}
    public static LocalDate parse(String iso) {
        try { return iso == null || iso.isEmpty() ? null : LocalDate.parse(iso); }
        catch (DateTimeParseException error) { return null; }
    }
    public static String display(Context context, LocalDate date) {
        if (date == null) return "";
        Date value = Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
        return android.text.format.DateFormat.getDateFormat(context).format(value);
    }
    public static long pickerValue(LocalDate date) { return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(); }
    public static LocalDate fromPicker(long value) { return Instant.ofEpochMilli(value).atZone(ZoneOffset.UTC).toLocalDate(); }
    @SuppressWarnings("unchecked")
    public static void attachRestored(AppCompatActivity activity, String tag, Consumer<LocalDate> listener) {
        Fragment existing = activity.getSupportFragmentManager().findFragmentByTag(tag);
        if (existing instanceof MaterialDatePicker) attach((MaterialDatePicker<Long>) existing, listener);
    }
    private static void attach(MaterialDatePicker<Long> picker, Consumer<LocalDate> listener) {
        picker.clearOnPositiveButtonClickListeners();
        picker.addOnPositiveButtonClickListener(value -> listener.accept(fromPicker(value)));
    }
    public static void show(AppCompatActivity activity, String tag, LocalDate selected, Consumer<LocalDate> listener) {
        if (activity.getSupportFragmentManager().findFragmentByTag(tag) != null) return;
        LocalDate today = LocalDate.now();
        LocalDate initial = selected == null ? today.minusYears(25) : selected;
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setEnd(pickerValue(today)).setOpenAt(pickerValue(initial))
                .setValidator(DateValidatorPointBackward.before(pickerValue(today))).build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTheme(R.style.ThemeOverlay_MyHealth_DatePicker)
                .setTitleText(R.string.dateOfBirth).setSelection(pickerValue(initial))
                .setCalendarConstraints(constraints).build();
        attach(picker, listener);
        picker.show(activity.getSupportFragmentManager(), tag);
    }
}
