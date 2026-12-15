package com.example.myhealth.ui.activity;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
import java.util.ArrayList;
import java.util.List;

public class WeightDiaryFragment extends Fragment {
    private final com.example.myhealth.ui.export.DiaryExportControl exportControl =
            new com.example.myhealth.ui.export.DiaryExportControl(this, false);
    private FragmentWeightDiaryBinding binding;
    private java.time.ZoneId viewingZone = java.time.ZoneId.systemDefault();
    private com.example.myhealth.ui.paging.PagedCollection<WeightParameterResponse> pages;
    private final com.example.myhealth.ui.common.RecordDeletion deletion =
            new com.example.myhealth.ui.common.RecordDeletion(this);
    private final List<WeightParameterResponse> rows = new ArrayList<>();
    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        exportControl.save(state);
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        exportControl.observe();
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        binding = FragmentWeightDiaryBinding.inflate(inflater, container, false);
        binding.weightDiaryRecyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.weightDiaryRecyclerView.setAdapter(new DiaryAdapter());
        binding.retryWeightDiary.setOnClickListener(v -> loadDiary());
        exportControl.attach(binding.getRoot(), R.id.exportWeightPdf, state, this::loadDiary);
        com.example.myhealth.ui.paging.PagingBar bar =
                com.example.myhealth.ui.paging.PagingBar.below(binding.weightDiaryRecyclerView);
        pages = new com.example.myhealth.ui.paging.PagedCollection<>(
                "weight-parameters", WeightParameterResponse.class, result -> {
                    rows.clear();
                    rows.addAll(result.rows);
                    binding.weightDiaryRecyclerView.getAdapter().notifyDataSetChanged();
                    binding.weightDiaryRecyclerView.scrollToPosition(0);
                    bar.render(result);
                    binding.weightDiaryStatus.setText(result.loading ? R.string.weight_diary_loading
                                    : result.failed                  ? R.string.weight_diary_failed
                                                                     : R.string.weight_diary_empty);
                    binding.weightDiaryStatus.setVisibility(
                            rows.isEmpty() ? View.VISIBLE : View.GONE);
                    binding.retryWeightDiary.setVisibility(
                            result.failed ? View.VISIBLE : View.GONE);
                });
        bar.bind(pages);
        loadDiary();
        return binding.getRoot();
    }

    private void loadDiary() {
        viewingZone = exportControl.zone();
        pages.reset(exportControl.filters());
    }

    private void deleteMeasurement(WeightParameterResponse item) {
        String label = ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", viewingZone) + " · "
                + DecimalInput.format(item.weight) + " кг";
        deletion.confirm(item.id, label,
                ()
                        -> ApiClient.getApiService().deleteWeightParameter(item.id),
                ()
                        -> pages.refresh(),
                () -> binding.weightDiaryRecyclerView.getAdapter().notifyDataSetChanged());
    }

    @Override
    public void onDestroyView() {
        if (pages != null)
            pages.cancel();
        deletion.cancel();
        exportControl.destroyView();
        binding = null;
        super.onDestroyView();
    }

    private static class RowHolder extends RecyclerView.ViewHolder {
        final ItemWeightDiaryBinding row;
        RowHolder(ItemWeightDiaryBinding row) {
            super(row.getRoot());
            this.row = row;
        }
    }

    private class DiaryAdapter extends RecyclerView.Adapter<RowHolder> {
        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new RowHolder(ItemWeightDiaryBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false));
        }
        @Override
        public void onBindViewHolder(@NonNull RowHolder holder, int position) {
            WeightParameterResponse item = rows.get(position);
            holder.row.deleteMeasurement.setEnabled(item.id > 0 && !deletion.pending(item.id));
            holder.row.deleteMeasurement.setContentDescription(
                    getString(R.string.measurement_delete,
                            ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", viewingZone)));
            holder.row.deleteMeasurement.setOnClickListener(v -> deleteMeasurement(item));
            holder.row.weightDiaryTime.setText(ApiDateTime.format(item.datetime, "HH:mm", viewingZone));
            holder.row.weightDiaryDate.setText(ApiDateTime.format(item.datetime, "dd.MM.yyyy", viewingZone));
            holder.row.weightDiaryValue.setText(DecimalInput.format(item.weight));
        }
        @Override
        public int getItemCount() {
            return rows.size();
        }
    }
}
