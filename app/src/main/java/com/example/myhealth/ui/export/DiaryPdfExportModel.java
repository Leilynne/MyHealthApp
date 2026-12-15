package com.example.myhealth.ui.export;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.lifecycle.*;
import com.example.myhealth.R;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.ui.activity.WeightDiaryPdfExporter;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.ui.heart.*;
import java.io.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.*;

/** The export survives rotation without storing measurement rows in saved instance state. */
public final class DiaryPdfExportModel extends AndroidViewModel {
    public static final class State {
        public final boolean busy;
        public final int loaded, total, message;
        State(boolean busy, int loaded, int total, int message) {
            this.busy = busy;
            this.loaded = loaded;
            this.total = total;
            this.message = message;
        }
    }
    private final MutableLiveData<State> state = new MutableLiveData<>(new State(false, 0, 0, 0));
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile PagedExportRows<?> reader;
    private volatile boolean cleared;
    private Bundle job;
    public DiaryPdfExportModel(@NonNull Application application) {
        super(application);
    }
    public LiveData<State> state() {
        return state;
    }
    public boolean busy() {
        return state.getValue() != null && state.getValue().busy;
    }
    public void consumeMessage() {
        State current = state.getValue();
        if (current != null && current.message != 0)
            state.setValue(new State(false, current.loaded, current.total, 0));
    }
    public Bundle saveJob() {
        return busy() && job != null ? new Bundle(job) : null;
    }
    public void restoreJob(Bundle saved) {
        if (saved != null && job == null)
            start(saved.getBoolean("heart"), Uri.parse(saved.getString("uri")),
                    saved.getBundle("range"));
    }
    public void start(boolean heart, Uri uri, Bundle range) {
        if (busy() || cleared)
            return;
        job = new Bundle();
        job.putBoolean("heart", heart);
        job.putString("uri", uri.toString());
        job.putBundle("range", new Bundle(range));
        try {
            getApplication().getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
        state.setValue(new State(true, 0, 0, 0));
        Bundle snapshot = new Bundle(range);
        worker.submit(() -> export(heart, uri, snapshot));
    }
    private void export(boolean heart, Uri uri, Bundle snapshot) {
        File temporary = null;
        try {
            Map<String, String> filters = Map.of("datetimeFrom", snapshot.getString("datetimeFrom"),
                    "datetimeTo", snapshot.getString("datetimeTo"));
            ChartDateRange range = new ChartDateRange(LocalDate.parse(snapshot.getString("from")),
                    LocalDate.parse(snapshot.getString("to")), ZoneId.of(snapshot.getString("zone")));
            ZoneId zone = ZoneId.of(snapshot.getString("zone"));
            temporary =
                    File.createTempFile("diary-export-", ".pdf", getApplication().getCacheDir());
            if (heart) {
                PagedExportRows<HeartParameterDto> rows =
                        new PagedExportRows<>(ApiClient.getApiService(), "heart-parameters",
                                HeartParameterDto.class, filters, this::progress);
                reader = rows;
                rows.prepare();
                if (rows.size() == 0) {
                    finish(R.string.export_empty);
                    return;
                }
                try (OutputStream output = new FileOutputStream(temporary)) {
                    HeartDiaryPdfExporter.write(getApplication(), rows, range, zone, output);
                }
            } else {
                PagedExportRows<WeightParameterResponse> rows =
                        new PagedExportRows<>(ApiClient.getApiService(), "weight-parameters",
                                WeightParameterResponse.class, filters, this::progress);
                reader = rows;
                rows.prepare();
                if (rows.size() == 0) {
                    finish(R.string.export_empty);
                    return;
                }
                try (OutputStream output = new FileOutputStream(temporary)) {
                    WeightDiaryPdfExporter.write(getApplication(), rows, range, zone, output);
                }
            }
            reader.verifyComplete();
            checkCancelled();
            // Only publish a complete, successfully generated PDF to the chosen document.
            try (InputStream input = new FileInputStream(temporary);
                    OutputStream output =
                            getApplication().getContentResolver().openOutputStream(uri, "wt")) {
                if (output == null)
                    throw new IOException("Cannot open export document");
                byte[] buffer = new byte[32768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    checkCancelled();
                    output.write(buffer, 0, count);
                }
            }
            finish(R.string.export_saved);
        } catch (IOException | RuntimeException error) {
            finish(R.string.export_failed);
        } finally {
            reader = null;
            if (temporary != null)
                temporary.delete();
        }
    }
    private void progress(int loaded, int total) {
        if (!cleared)
            state.postValue(new State(true, loaded, total, 0));
    }
    private void finish(int message) {
        if (!cleared)
            state.postValue(new State(false, 0, 0, message));
    }
    private void checkCancelled() throws IOException {
        if (cleared || Thread.currentThread().isInterrupted())
            throw new IOException("Export cancelled");
    }
    @Override
    protected void onCleared() {
        cleared = true;
        PagedExportRows<?> current = reader;
        if (current != null)
            current.cancel();
        worker.shutdownNow();
    }
}
