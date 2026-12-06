package com.example.myhealth.ui.activity;

import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;
import com.example.myhealth.databinding.FragmentWeightDiaryBinding;
import com.example.myhealth.databinding.ItemWeightDiaryBinding;
import com.example.myhealth.models.UserRepository;
import com.example.myhealth.models.WeightParameterListResponse;
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.time.ApiDateTime;
import com.example.myhealth.validation.DecimalInput;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class WeightDiaryFragment extends Fragment {
    private static final String PENDING_EXPORT = "pending_weight_export";
    private FragmentWeightDiaryBinding binding;
    private UserRepository repository;
    private Call<WeightParameterListResponse> request;
    private final List<WeightParameterResponse> rows = new ArrayList<>();
    private ArrayList<Bundle> pendingExport;
    private final ActivityResultLauncher<String> createPdf = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/pdf"), this::savePdf);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            pendingExport = state.getParcelableArrayList(PENDING_EXPORT);
        }
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        if (pendingExport != null) state.putParcelableArrayList(PENDING_EXPORT, pendingExport);
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        binding = FragmentWeightDiaryBinding.inflate(inflater, container, false);
        repository = new UserRepository(requireContext(), ApiClient.getApiService());
        binding.weightDiaryRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.weightDiaryRecyclerView.setAdapter(new DiaryAdapter());
        binding.retryWeightDiary.setOnClickListener(v -> loadDiary());
        binding.exportWeightPdf.setOnClickListener(v -> exportPdf());
        loadDiary();
        return binding.getRoot();
    }

    private void loadDiary() {
        if (request != null) request.cancel();
        rows.clear();
        binding.weightDiaryRecyclerView.getAdapter().notifyDataSetChanged();
        binding.exportWeightPdf.setEnabled(false);
        binding.retryWeightDiary.setVisibility(View.GONE);
        binding.weightDiaryStatus.setVisibility(View.VISIBLE);
        binding.weightDiaryStatus.setText(R.string.weight_diary_loading);
        request = repository.getWeightParameters("day");
        if (request == null) { showError(); return; }
        request.enqueue(new Callback<WeightParameterListResponse>() {
            @Override public void onResponse(Call<WeightParameterListResponse> call,
                                             Response<WeightParameterListResponse> response) {
                if (binding == null || call != request) return;
                if (!response.isSuccessful() || response.body() == null || response.body().member == null) {
                    showError(); return;
                }
                rows.addAll(response.body().member);
                binding.weightDiaryRecyclerView.getAdapter().notifyDataSetChanged();
                binding.weightDiaryStatus.setText(R.string.weight_diary_empty);
                binding.weightDiaryStatus.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
                binding.exportWeightPdf.setEnabled(!rows.isEmpty());
            }
            @Override public void onFailure(Call<WeightParameterListResponse> call, Throwable error) {
                if (binding != null && call == request && !call.isCanceled()) showError();
            }
        });
    }

    private void showError() {
        binding.weightDiaryStatus.setText(R.string.weight_diary_failed);
        binding.retryWeightDiary.setVisibility(View.VISIBLE);
    }

    private void exportPdf() {
        if (rows.isEmpty()) return;
        pendingExport = new ArrayList<>();
        for (WeightParameterResponse item : rows) {
            Bundle row = new Bundle();
            row.putString("datetime", item.datetime);
            row.putDouble("weight", item.weight);
            pendingExport.add(row);
        }
        createPdf.launch("WeightDiary-" + LocalDate.now() + ".pdf");
    }

    private void savePdf(Uri uri) {
        ArrayList<Bundle> snapshot = pendingExport;
        pendingExport = null;
        if (uri == null || snapshot == null || !isAdded()) return;
        List<WeightParameterResponse> exportRows = new ArrayList<>();
        for (Bundle row : snapshot) {
            WeightParameterResponse item = new WeightParameterResponse();
            item.datetime = row.getString("datetime");
            item.weight = row.getDouble("weight");
            exportRows.add(item);
        }
        try (OutputStream output = requireContext().getContentResolver().openOutputStream(uri, "w")) {
            if (output == null) throw new IOException("Cannot open document");
            WeightDiaryPdfExporter.write(requireContext(), exportRows, output);
            Toast.makeText(requireContext(), R.string.weight_export_saved, Toast.LENGTH_LONG).show();
        } catch (IOException | SecurityException error) {
            Toast.makeText(requireContext(), R.string.weight_export_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onDestroyView() {
        if (request != null) request.cancel();
        request = null;
        binding = null;
        super.onDestroyView();
    }

    private static class RowHolder extends RecyclerView.ViewHolder {
        final ItemWeightDiaryBinding row;
        RowHolder(ItemWeightDiaryBinding row) { super(row.getRoot()); this.row = row; }
    }

    private class DiaryAdapter extends RecyclerView.Adapter<RowHolder> {
        @NonNull @Override public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new RowHolder(ItemWeightDiaryBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }
        @Override public void onBindViewHolder(@NonNull RowHolder holder, int position) {
            WeightParameterResponse item = rows.get(position);
            holder.row.weightDiaryTime.setText(ApiDateTime.format(item.datetime, "HH:mm"));
            holder.row.weightDiaryDate.setText(ApiDateTime.format(item.datetime, "dd.MM.yyyy"));
            holder.row.weightDiaryValue.setText(DecimalInput.format(item.weight));
        }
        @Override public int getItemCount() { return rows.size(); }
    }
}
