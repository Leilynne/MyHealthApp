package com.example.myhealth.ui.activity;

import android.os.Bundle;
import android.view.*;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myhealth.R;
import com.example.myhealth.databinding.FragmentActivityDiaryBinding;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import com.example.myhealth.network.SessionScope;
import com.example.myhealth.validation.DecimalInput;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import retrofit2.*;

/** One account-scoped diary for manual activities and imported workouts. */
public final class ActivityDiaryFragment extends Fragment {
    private FragmentActivityDiaryBinding binding;
    private final com.example.myhealth.ui.export.DiaryExportControl exportControl =
            new com.example.myhealth.ui.export.DiaryExportControl(this, "activity", R.id.activityDiaryPeriod);
    private ApiService api;
    private final List<ActivityDiaryPage.Item> rows = new ArrayList<>();
    private final Rows adapter = new Rows();
    private Call<ActivityDiaryPage> request;
    private Call<Void> deletion;
    private int page = 1, total, generation;
    private boolean busy, deleting;
    private ZoneId viewingZone = ZoneId.systemDefault();
    private static final int SIZE = 30;

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        binding = FragmentActivityDiaryBinding.inflate(inflater, parent, false);
        api = ApiClient.getApiService();
        page = state == null ? 1 : state.getInt("page", 1);
        exportControl.attach(binding.getRoot(), R.id.exportActivityPdf, state, () -> { page = 1; load(); });
        binding.activityDiaryList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.activityDiaryList.setAdapter(adapter);
        binding.activityDiaryPrevious.setOnClickListener(v -> { if (!busy && page > 1) { page--; load(); } });
        binding.activityDiaryNext.setOnClickListener(v -> { if (!busy && page * SIZE < total) { page++; load(); } });
        binding.activityDiaryRetry.setOnClickListener(v -> load());
        load();
        return binding.getRoot();
    }
    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        exportControl.observe();
    }
    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out); out.putInt("page", page);
        exportControl.save(out);
    }
    private String session() { return requireContext().getSharedPreferences("MyHealthPrefs", 0).getString("health_session_id", null); }
    private boolean current(int id, String owner) { return binding != null && id == generation && Objects.equals(owner, session()); }
    private void controls() {
        binding.activityDiaryPrevious.setVisibility(total > SIZE ? View.VISIBLE : View.GONE);
        binding.activityDiaryNext.setVisibility(total > SIZE ? View.VISIBLE : View.GONE);
        binding.activityDiaryPrevious.setEnabled(!busy && !deleting && page > 1);
        binding.activityDiaryNext.setEnabled(!busy && !deleting && page * SIZE < total);
        binding.activityDiaryPeriod.setEnabled(!deleting);
    }
    private void failed(int code) {
        busy = false; controls();
        binding.activityDiaryStatus.setText(code == 404 ? R.string.activity_diary_unavailable : code == 400 ? R.string.watch_heart_range : R.string.request_failed);
        binding.activityDiaryRetry.setVisibility(View.VISIBLE);
    }
    private void load() {
        if (binding == null) return;
        if (request != null) request.cancel();
        int id = ++generation; String owner = session();
        if (owner == null) { failed(401); return; }
        Bundle dates = exportControl.snapshot(); viewingZone = ZoneId.of(dates.getString("zone")); busy = true; rows.clear(); adapter.notifyDataSetChanged(); controls();
        binding.activityDiaryStatus.setText(R.string.page_loading);
        binding.activityDiaryRetry.setVisibility(View.GONE);
        request = api.getActivityDiary(dates.getString("from"), dates.getString("to"), viewingZone.getId(), page, SIZE, new SessionScope(owner));
        request.enqueue(new Callback<ActivityDiaryPage>() {
            @Override public void onResponse(Call<ActivityDiaryPage> call, Response<ActivityDiaryPage> response) {
                if (!current(id, owner)) return;
                ActivityDiaryPage body = response.body();
                if (!response.isSuccessful() || body == null || body.member == null || body.totalItems < 0 || body.page != page || body.itemsPerPage != SIZE || body.member.size() > SIZE) { failed(response.code()); return; }
                for (ActivityDiaryPage.Item item : body.member) {
                    if (item == null || item.id < 1 || !("manual".equals(item.source) || "watch".equals(item.source)) || item.endMs <= item.startMs || item.durationSeconds <= 0
                            || ("watch".equals(item.source) && item.calories != null)) { failed(502); return; }
                }
                busy = false; total = body.totalItems;
                if (body.member.isEmpty() && page > 1) { page = Math.max(1, (total + SIZE - 1) / SIZE); load(); return; }
                rows.clear(); rows.addAll(body.member); adapter.notifyDataSetChanged(); controls();
                binding.activityDiaryStatus.setText(total == 0 ? getString(R.string.page_empty) : getString(R.string.page_position, page, Math.max(1, (total + SIZE - 1) / SIZE), total));
                binding.activityDiaryList.scrollToPosition(0);
            }
            @Override public void onFailure(Call<ActivityDiaryPage> call, Throwable error) { if (current(id, owner) && !call.isCanceled()) failed(0); }
        });
    }
    private void remove(ActivityDiaryPage.Item item) {
        if (deleting) return;
        new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.diary_delete_entry_title)
                .setMessage("watch".equals(item.source) ? R.string.activity_diary_delete_watch : R.string.activity_diary_delete)
                .setNegativeButton(R.string.diary_cancel, null).setPositiveButton(R.string.diary_delete, (dialog, which) -> {
                    String owner = session(); if (owner == null) return;
                    deleting = true; controls(); adapter.notifyDataSetChanged();
                    int id = generation;
                    deletion = api.deleteActivity(item.source, item.id, new SessionScope(owner));
                    deletion.enqueue(new Callback<Void>() {
                        @Override public void onResponse(Call<Void> call, Response<Void> response) {
                            if (!current(id, owner)) return;
                            deleting = false; adapter.notifyDataSetChanged();
                            if (response.isSuccessful() || response.code() == 404) load(); else deleteFailed();
                        }
                        @Override public void onFailure(Call<Void> call, Throwable error) {
                            if (current(id, owner) && !call.isCanceled()) { deleting = false; adapter.notifyDataSetChanged(); deleteFailed(); }
                        }
                    });
                }).show();
    }
    private void deleteFailed() { controls(); binding.activityDiaryStatus.setText(R.string.diary_delete_failed); }
    @Override public void onDestroyView() {
        generation++; if (request != null) request.cancel(); if (deletion != null) deletion.cancel();
        exportControl.destroyView(); binding = null; super.onDestroyView();
    }
    private final class Rows extends RecyclerView.Adapter<Rows.Holder> {
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_activity_diary, parent, false));
        }
        @Override public int getItemCount() { return rows.size(); }
        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            ActivityDiaryPage.Item item = rows.get(position);
            TextView name = holder.itemView.findViewById(R.id.activityEntryName);
            name.setText(item.name == null || item.name.trim().isEmpty() ? com.example.myhealth.health.WorkoutNames.forType(requireContext(), item.exerciseType) : item.name);
            ((TextView)holder.itemView.findViewById(R.id.activityEntryTime)).setText(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(viewingZone).format(Instant.ofEpochMilli(item.startMs)));
            ((TextView)holder.itemView.findViewById(R.id.activityEntryDuration)).setText(getString(R.string.activity_diary_duration, DecimalInput.formatRounded(item.durationSeconds / 60.0)));
            TextView calories = holder.itemView.findViewById(R.id.activityEntryCalories);
            calories.setVisibility(item.calories == null ? View.GONE : View.VISIBLE);
            if (item.calories != null) calories.setText(getString(R.string.activity_diary_kcal, DecimalInput.formatCalories(item.calories)));
            ((TextView)holder.itemView.findViewById(R.id.activityEntrySource)).setText("watch".equals(item.source) ? R.string.activity_diary_watch : R.string.activity_diary_manual);
            View button = holder.itemView.findViewById(R.id.deleteActivityEntry);
            button.setEnabled(!deleting && !busy); button.setOnClickListener(v -> remove(item));
        }
        final class Holder extends RecyclerView.ViewHolder { Holder(View view) { super(view); } }
    }
}
