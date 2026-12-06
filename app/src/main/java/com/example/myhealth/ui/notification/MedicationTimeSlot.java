package com.example.myhealth.ui.notification;

import com.example.myhealth.R;

/** API values are deliberately separate from the keys used by older Android releases. */
public enum MedicationTimeSlot {
    MORNING("morning", "morning", R.string.morning, R.drawable.ic_day_morning, 100),
    NOON("noon", "lunch", R.string.lunch, R.drawable.ic_day_noon, 101),
    EVENING("evening", "dinner", R.string.dinner, R.drawable.ic_day_evening, 102);

    public final String apiValue;
    public final String legacyKey;
    public final int title;
    public final int icon;
    public final int requestCode;

    MedicationTimeSlot(String apiValue, String legacyKey, int title, int icon, int requestCode) {
        this.apiValue = apiValue;
        this.legacyKey = legacyKey;
        this.title = title;
        this.icon = icon;
        this.requestCode = requestCode;
    }

    public static MedicationTimeSlot fromExtra(String value) {
        for (MedicationTimeSlot slot : values()) {
            if (slot.apiValue.equals(value) || slot.legacyKey.equals(value)) return slot;
        }
        return null;
    }

    public static MedicationTimeSlot fromRequestCode(int code) {
        for (MedicationTimeSlot slot : values()) if (slot.requestCode == code) return slot;
        return null;
    }
}
