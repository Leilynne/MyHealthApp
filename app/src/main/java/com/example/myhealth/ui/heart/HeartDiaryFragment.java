package com.example.myhealth.ui.heart;

import android.os.Bundle;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class HeartDiaryFragment extends Fragment {

    private static final String PENDING_EXPORT = "pending_heart_diary_export";
    private ArrayList<Bundle> pendingExport;
    private final ActivityResultLauncher<String> createPdf = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/pdf"), this::savePdf);

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            pendingExport = savedInstanceState.getParcelableArrayList(PENDING_EXPORT);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingExport != null) {
            outState.putParcelableArrayList(PENDING_EXPORT, pendingExport);
        }
    }

    private HeartViewModel heartViewModel;
    private HeartDiaryAdapter adapter;
    private List<HeartParameterDto> dataList = new ArrayList<>();

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container,
                             Bundle savedInstanceState) {

        View root = inflater.inflate(R.layout.fragment_heart_diary, container, false);

        heartViewModel = new ViewModelProvider(
                this,
                ViewModelProvider.AndroidViewModelFactory.getInstance(requireActivity().getApplication())
        ).get(HeartViewModel.class);

        RecyclerView recyclerView = root.findViewById(R.id.heartDiaryRecyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new HeartDiaryAdapter(dataList);
        recyclerView.setAdapter(adapter);

        Button exportButton = root.findViewById(R.id.exportPdfButton);
        exportButton.setOnClickListener(v -> exportToPdfWithTable());

        loadDiaryData();

        return root;
    }

    private void loadDiaryData() {
        heartViewModel.loadHeartParameters("day", data -> {
            requireActivity().runOnUiThread(() -> {
                dataList.clear();
                dataList.addAll(data);
                adapter.notifyDataSetChanged();
            });
        });
    }

    private void exportToPdfWithTable() {
        if (dataList.isEmpty()) {
            Toast.makeText(requireContext(), R.string.heart_export_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        // Keep the chosen rows even if the picker recreates the fragment.
        pendingExport = new ArrayList<>();
        for (HeartParameterDto item : dataList) {
            Bundle row = new Bundle();
            row.putString("datetime", item.datetime);
            row.putString("arm", item.arm);
            row.putInt("heartbeat", item.heartbeat);
            row.putInt("systola", item.systola);
            row.putInt("diastola", item.diastola);
            pendingExport.add(row);
        }
        createPdf.launch("HeartDiary-" + LocalDate.now() + ".pdf");
    }

    private void savePdf(Uri uri) {
        ArrayList<Bundle> snapshot = pendingExport;
        pendingExport = null;
        if (uri == null || snapshot == null) {
            return;
        }

        List<HeartParameterDto> rows = new ArrayList<>();
        for (Bundle saved : snapshot) {
            HeartParameterDto item = new HeartParameterDto();
            item.datetime = saved.getString("datetime");
            item.arm = saved.getString("arm");
            item.heartbeat = saved.getInt("heartbeat");
            item.systola = saved.getInt("systola");
            item.diastola = saved.getInt("diastola");
            rows.add(item);
        }

        try (OutputStream output = requireContext().getContentResolver().openOutputStream(uri, "w")) {
            if (output == null) {
                throw new IOException("Could not open the selected document");
            }
            HeartDiaryPdfExporter.write(requireContext(), rows, output);
        } catch (IOException | SecurityException e) {
            Toast.makeText(requireContext(), R.string.heart_export_failed, Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(requireContext(), R.string.heart_export_saved, Toast.LENGTH_LONG).show();
    }
}
