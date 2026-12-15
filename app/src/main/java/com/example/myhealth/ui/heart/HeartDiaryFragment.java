package com.example.myhealth.ui.heart;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myhealth.R;
import java.util.ArrayList;
import java.util.List;

public class HeartDiaryFragment extends Fragment {
    private final com.example.myhealth.ui.export.DiaryExportControl exportControl =
            new com.example.myhealth.ui.export.DiaryExportControl(this, true);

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

    private com.example.myhealth.ui.paging.PagedCollection<HeartParameterDto> pages;
    private final com.example.myhealth.ui.common.RecordDeletion deletion =
            new com.example.myhealth.ui.common.RecordDeletion(this);
    private HeartDiaryAdapter adapter;
    private List<HeartParameterDto> dataList = new ArrayList<>();

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_heart_diary, container, false);

        RecyclerView recyclerView = root.findViewById(R.id.heartDiaryRecyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new HeartDiaryAdapter(dataList, this::deleteMeasurement, deletion::pending);
        recyclerView.setAdapter(adapter);

        exportControl.attach(root, R.id.exportPdfButton, savedInstanceState, this::loadDiary);

        com.example.myhealth.ui.paging.PagingBar bar =
                com.example.myhealth.ui.paging.PagingBar.below(recyclerView);
        pages = new com.example.myhealth.ui.paging.PagedCollection<>(
                "heart-parameters", HeartParameterDto.class, result -> {
                    dataList.clear();
                    dataList.addAll(result.rows);
                    adapter.notifyDataSetChanged();
                    bar.render(result);
                    recyclerView.scrollToPosition(0);
                });
        bar.bind(pages);
        loadDiary();

        return root;
    }

    private void deleteMeasurement(HeartParameterDto item) {
        String label =
                com.example.myhealth.time.ApiDateTime.format(item.datetime, "dd.MM.yyyy HH:mm", exportControl.zone())
                + " · " + item.systola + "/" + item.diastola + " · " + item.heartbeat;
        deletion.confirm(item.id, label,
                ()
                        -> com.example.myhealth.network.ApiClient.getApiService()
                                .deleteHeartParameter(item.id),
                () -> pages.refresh(), () -> adapter.notifyDataSetChanged());
    }

    private void loadDiary() {
        adapter.setZone(exportControl.zone());
        pages.reset(exportControl.filters());
    }

    @Override
    public void onDestroyView() {
        if (pages != null)
            pages.cancel();
        deletion.cancel();
        exportControl.destroyView();
        super.onDestroyView();
    }
}
