package com.example.myhealth.ui.common;

import androidx.fragment.app.Fragment;
import com.example.myhealth.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import java.util.function.Supplier;
import retrofit2.*;

/** Confirm first, keep the row until the server acknowledges, and ignore obsolete callbacks. */
public final class RecordDeletion {
    private final Fragment fragment;
    private final Set<Integer> pending = new HashSet<>();
    private final List<Call<Void>> calls = new ArrayList<>();
    private int generation;
    public RecordDeletion(Fragment fragment) {
        this.fragment = fragment;
    }
    public boolean pending(int id) {
        return pending.contains(id);
    }
    public void confirm(int id, String label, Supplier<Call<Void>> request, Runnable refresh,
            Runnable changed) {
        if (id <= 0 || pending(id))
            return;
        new MaterialAlertDialogBuilder(fragment.requireContext())
                .setTitle(R.string.diary_delete_entry_title)
                .setMessage(fragment.getString(R.string.measurement_delete_confirm, label))
                .setNegativeButton(R.string.diary_cancel, null)
                .setPositiveButton(R.string.diary_delete,
                        (dialog, which) -> {
                            if (!pending.add(id))
                                return;
                            int epoch = generation;
                            changed.run();
                            Call<Void> call = request.get();
                            calls.add(call);
                            call.enqueue(new Callback<Void>() {
                                boolean active() {
                                    return epoch == generation && fragment.isAdded()
                                            && fragment.getView() != null;
                                }
                                @Override
                                public void onResponse(Call<Void> call, Response<Void> response) {
                                    calls.remove(call);
                                    pending.remove(id);
                                    if (!active())
                                        return;
                                    changed.run();
                                    if (response.isSuccessful() || response.code() == 404)
                                        refresh.run();
                                    else
                                        failed();
                                }
                                @Override
                                public void onFailure(Call<Void> call, Throwable error) {
                                    calls.remove(call);
                                    pending.remove(id);
                                    if (!active() || call.isCanceled())
                                        return;
                                    changed.run();
                                    failed();
                                }
                                void failed() {
                                    android.widget.Toast
                                            .makeText(fragment.requireContext(),
                                                    R.string.diary_delete_failed,
                                                    android.widget.Toast.LENGTH_LONG)
                                            .show();
                                }
                            });
                        })
                .show();
    }
    public void cancel() {
        generation++;
        for (Call<?> call : new ArrayList<>(calls)) call.cancel();
        calls.clear();
        pending.clear();
    }
}
