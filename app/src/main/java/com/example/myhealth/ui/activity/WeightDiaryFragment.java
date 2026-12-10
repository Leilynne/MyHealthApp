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
import com.example.myhealth.models.WeightParameterResponse;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.time.ApiDateTime;
import com.example.myhealth.validation.DecimalInput;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;


public class WeightDiaryFragment extends Fragment {
    private static final String PENDING_EXPORT = "pending_weight_export";
    private FragmentWeightDiaryBinding binding;
    private com.example.myhealth.ui.paging.PagedCollection<WeightParameterResponse> pages;
    private final com.example.myhealth.ui.common.RecordDeletion deletion=new com.example.myhealth.ui.common.RecordDeletion(this);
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
        binding.weightDiaryRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.weightDiaryRecyclerView.setAdapter(new DiaryAdapter());
        binding.retryWeightDiary.setOnClickListener(v -> loadDiary());
        binding.exportWeightPdf.setOnClickListener(v -> exportPdf());
        com.example.myhealth.ui.paging.PagingBar bar=com.example.myhealth.ui.paging.PagingBar.below(binding.weightDiaryRecyclerView);
        pages=new com.example.myhealth.ui.paging.PagedCollection<>("weight-parameters",WeightParameterResponse.class,result->{
            rows.clear();rows.addAll(result.rows);binding.weightDiaryRecyclerView.getAdapter().notifyDataSetChanged();
            binding.weightDiaryRecyclerView.scrollToPosition(0);bar.render(result);
            binding.exportWeightPdf.setEnabled(!result.loading&&!result.failed&&!rows.isEmpty());
            binding.weightDiaryStatus.setText(result.loading?R.string.weight_diary_loading:result.failed?R.string.weight_diary_failed:R.string.weight_diary_empty);
            binding.weightDiaryStatus.setVisibility(rows.isEmpty()?View.VISIBLE:View.GONE);
            binding.retryWeightDiary.setVisibility(result.failed?View.VISIBLE:View.GONE);
        });bar.bind(pages);pages.reset(java.util.Collections.emptyMap());
        return binding.getRoot();
    }

    private void loadDiary(){pages.refresh();}

    private void deleteMeasurement(WeightParameterResponse item) {
        String label=ApiDateTime.format(item.datetime,"dd.MM.yyyy HH:mm")+" · "+DecimalInput.format(item.weight)+" кг";
        deletion.confirm(item.id,label,()->ApiClient.getApiService().deleteWeightParameter(item.id),
                ()->pages.refresh(),()->binding.weightDiaryRecyclerView.getAdapter().notifyDataSetChanged());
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
        if(pages!=null)pages.cancel();
        deletion.cancel();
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
            holder.row.deleteMeasurement.setEnabled(item.id>0&&!deletion.pending(item.id));
            holder.row.deleteMeasurement.setContentDescription(getString(R.string.measurement_delete,ApiDateTime.format(item.datetime,"dd.MM.yyyy HH:mm")));
            holder.row.deleteMeasurement.setOnClickListener(v->deleteMeasurement(item));
            holder.row.weightDiaryTime.setText(ApiDateTime.format(item.datetime, "HH:mm"));
            holder.row.weightDiaryDate.setText(ApiDateTime.format(item.datetime, "dd.MM.yyyy"));
            holder.row.weightDiaryValue.setText(DecimalInput.format(item.weight));
        }
        @Override public int getItemCount() { return rows.size(); }
    }
}
