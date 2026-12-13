package com.example.myhealth.ui.notification;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.example.myhealth.R;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.ui.activity.CurrentUserResponse;
import com.example.myhealth.ui.profile.AppTheme;
import com.example.myhealth.ui.profile.BirthDates;
import com.example.myhealth.ui.login.LoginActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.text.NumberFormat;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ProfileActivity extends AppCompatActivity {
    private Call<CurrentUserResponse> profileCall;
    private Button edit;
    private final int[] themeNames = {R.string.profile_theme_system, R.string.profile_theme_light, R.string.profile_theme_dark};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.my_profile);
        setTitle(R.string.ui_profile_title);
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        edit = findViewById(R.id.ToEditProfile);
        edit.setOnClickListener(v -> startActivity(new Intent(this, EditProfileActivity.class)));
        findViewById(R.id.profileHealthConnect).setOnClickListener(v -> startActivity(
                new Intent(this, com.example.myhealth.health.HealthConnectActivity.class)));
        findViewById(R.id.retryProfile).setOnClickListener(v -> loadProfile());
        Button theme = findViewById(R.id.profileTheme);
        theme.setText(getString(R.string.profile_theme_current, getString(themeNames[AppTheme.selection(this)])));
        theme.setOnClickListener(v -> new MaterialAlertDialogBuilder(this).setTitle(R.string.profile_theme)
                .setSingleChoiceItems(new String[]{getString(themeNames[0]), getString(themeNames[1]), getString(themeNames[2])},
                        AppTheme.selection(this), (dialog, which) -> {
                            dialog.dismiss();
                            theme.setText(getString(R.string.profile_theme_current, getString(themeNames[which])));
                            AppTheme.set(this, which);
                        }).setNegativeButton(R.string.diary_cancel, null).show());
        findViewById(R.id.profileLogout).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.profile_logout_confirm).setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.exit, (dialog, which) -> {
                    for (MedicationTimeSlot slot : MedicationTimeSlot.values()) MedicationReminders.clear(this, slot);
                    com.example.myhealth.health.HealthSync.disconnect(this);
                    ApiClient.clearSession();
                    startActivity(new Intent(this, LoginActivity.class)
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                    finish();
                }).show());
    }

    @Override protected void onResume() { super.onResume(); loadProfile(); }

    private void loadProfile() {
        if (profileCall != null) profileCall.cancel();
        findViewById(R.id.profileProgress).setVisibility(View.VISIBLE);
        findViewById(R.id.retryProfile).setVisibility(View.GONE);
        findViewById(R.id.profileStatus).setVisibility(View.GONE);
        profileCall = new UserRepository(this, ApiClient.getApiService()).getCurrentUser();
        if (profileCall == null) { showError(); return; }
        profileCall.enqueue(new Callback<CurrentUserResponse>() {
            @Override public void onResponse(Call<CurrentUserResponse> call, Response<CurrentUserResponse> response) {
                if (isDestroyed() || isFinishing() || call != profileCall) return;
                findViewById(R.id.profileProgress).setVisibility(View.GONE);
                if (!response.isSuccessful() || response.body() == null) { showError(); return; }
                CurrentUserResponse user = response.body();
                text(R.id.profileName, user.getName());
                text(R.id.ProfileEmailAddress, user.getEmail());
                text(R.id.dateOfBirthProfile, BirthDates.display(ProfileActivity.this, BirthDates.parse(user.getDateOfBirth())));
                NumberFormat numbers = NumberFormat.getNumberInstance(getResources().getConfiguration().getLocales().get(0));
                numbers.setMaximumFractionDigits(2);
                text(R.id.heightProfile, getString(R.string.profile_height_value, numbers.format(user.getHeight())));
                text(R.id.weightProfile, getString(R.string.profile_weight_value, numbers.format(user.getTargetWeight())));
                edit.setEnabled(true);
            }
            @Override public void onFailure(Call<CurrentUserResponse> call, Throwable error) {
                if (isDestroyed() || isFinishing() || call.isCanceled() || call != profileCall) return;
                showError();
            }
        });
    }
    private void text(int id, String value) { ((TextView) findViewById(id)).setText(value == null || value.isEmpty() ? "—" : value); }
    private void showError() {
        findViewById(R.id.profileProgress).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.profileStatus)).setText(R.string.request_failed);
        findViewById(R.id.profileStatus).setVisibility(View.VISIBLE);
        findViewById(R.id.retryProfile).setVisibility(View.VISIBLE);
    }
    @Override public boolean onSupportNavigateUp() { finish(); return true; }
    @Override protected void onDestroy() { if (profileCall != null) profileCall.cancel(); super.onDestroy(); }
}
