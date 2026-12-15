package com.example.myhealth.ui.export;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.example.myhealth.R;
import com.google.android.material.button.MaterialButton;
import java.util.Map;

/** UI and document-picker lifecycle shared by the weight and heart diaries. */
public final class DiaryExportControl {
    private static final String PENDING = "pdf_pending_range", JOB = "pdf_export_job";
    private final Fragment owner;
    private final boolean heart;
    private final ActivityResultLauncher<String> createPdf;
    private DiaryPdfExportModel model;
    private DiaryPeriodControl period;
    private MaterialButton button;
    private Bundle pendingRange, cachedPeriod;

    public DiaryExportControl(Fragment owner, boolean heart) {
        this.owner = owner;
        this.heart = heart;
        createPdf = owner.registerForActivityResult(
                new ActivityResultContracts.CreateDocument("application/pdf"), this::chosen);
    }
    public void attach(View root, int buttonId, Bundle state, Runnable periodChanged) {
        button = root.findViewById(buttonId);
        Bundle restored = state;
        if (restored == null && cachedPeriod != null) {
            restored = new Bundle();
            restored.putBundle(DiaryPeriodControl.RANGE, cachedPeriod);
        }
        period = new DiaryPeriodControl(
                owner, root.findViewById(R.id.diaryDateRange), restored, periodChanged);
        if (state != null && pendingRange == null)
            pendingRange = state.getBundle(PENDING);
        model = new ViewModelProvider(owner).get(DiaryPdfExportModel.class);
        model.restoreJob(state == null ? null : state.getBundle(JOB));
        button.setEnabled(!model.busy());
        button.setOnClickListener(v -> {
            if (model.busy())
                return;
            pendingRange = period.snapshot();
            createPdf.launch((heart ? "HeartDiary-" : "WeightDiary-")
                    + pendingRange.getString("from") + "-" + pendingRange.getString("to") + ".pdf");
        });
    }
    public java.time.ZoneId zone() { return java.time.ZoneId.of(period.snapshot().getString("zone")); }
    public Map<String, String> filters() {
        return period.filters();
    }
    public void observe() {
        period.reconnect();
        model.state().observe(owner.getViewLifecycleOwner(), state -> {
            button.setEnabled(!state.busy);
            period.setEnabled(!state.busy);
            button.setText(state.busy
                            ? owner.getString(R.string.export_loading, state.loaded, state.total)
                            : owner.getString(R.string.ui_export_pdf));
            if (state.message != 0) {
                Toast.makeText(owner.requireContext(), state.message, Toast.LENGTH_LONG).show();
                model.consumeMessage();
            }
        });
    }
    public void save(Bundle state) {
        Bundle range = period == null ? cachedPeriod : period.save();
        if (range != null)
            state.putBundle(DiaryPeriodControl.RANGE, range);
        if (pendingRange != null)
            state.putBundle(PENDING, pendingRange);
        if (model != null && model.saveJob() != null)
            state.putBundle(JOB, model.saveJob());
    }
    public void destroyView() {
        if (period != null)
            cachedPeriod = period.save();
        period = null;
        button = null;
    }
    private void chosen(Uri uri) {
        Bundle snapshot = pendingRange;
        pendingRange = null;
        if (uri != null && snapshot != null)
            model.start(heart, uri, snapshot);
    }
}
