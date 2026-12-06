package com.example.myhealth.ui.profile;

import android.content.Context;
import androidx.appcompat.app.AppCompatDelegate;

public final class AppTheme {
    private AppTheme() {}
    public static int selection(Context context) {
        int value = context.getSharedPreferences("appearance_prefs", Context.MODE_PRIVATE).getInt("theme", 0);
        return value >= 0 && value <= 2 ? value : 0;
    }
    public static void apply(Context context) {
        int selected = selection(context);
        AppCompatDelegate.setDefaultNightMode(selected == 1 ? AppCompatDelegate.MODE_NIGHT_NO
                : selected == 2 ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
    }
    public static void set(Context context, int selection) {
        context.getSharedPreferences("appearance_prefs", Context.MODE_PRIVATE).edit().putInt("theme", selection).apply();
        apply(context);
    }
}
