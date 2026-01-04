package com.example.myhealth.ui.heart;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.Environment;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myhealth.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class HeartDiaryFragment extends Fragment {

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
            Toast.makeText(requireContext(), "Нет данных для экспорта", Toast.LENGTH_SHORT).show();
            return;
        }

        PdfDocument document = new PdfDocument();
        Paint textPaint = new Paint();
        Paint borderPaint = new Paint();

        int pageWidth = 595; // A4 portrait
        int pageHeight = 842;
        int margin = 20;
        int yPosition = 50;
        int rowHeight = 40;
        int[] columnWidths = {130, 130, 130, 130}; // Время, Систола, Диастола, ЧСС

        textPaint.setColor(Color.BLACK);
        textPaint.setTextSize(14);

        borderPaint.setColor(Color.BLACK);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(1);

        PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create();
        PdfDocument.Page page = document.startPage(pageInfo);
        Canvas canvas = page.getCanvas();

        int x;

        // Заголовки таблицы
        String[] headers = {"Время", "Систола", "Диастола", "ЧСС"};
        x = margin;
        for (int i = 0; i < headers.length; i++) {
            canvas.drawRect(x, yPosition, x + columnWidths[i], yPosition + rowHeight, borderPaint);
            canvas.drawText(headers[i], x + 5, yPosition + 25, textPaint);
            x += columnWidths[i];
        }

        yPosition += rowHeight;

        // Данные
        for (HeartParameterDto item : dataList) {
            x = margin;
            String time = item.datetime.split(" ")[1].substring(0, 5);
            String[] values = {time,
                    String.valueOf(item.systola),
                    String.valueOf(item.diastola),
                    String.valueOf(item.heartbeat)};

            for (int i = 0; i < values.length; i++) {
                canvas.drawRect(x, yPosition, x + columnWidths[i], yPosition + rowHeight, borderPaint);
                canvas.drawText(values[i], x + 5, yPosition + 25, textPaint);
                x += columnWidths[i];
            }

            yPosition += rowHeight;

            // Новая страница, если не помещается
            if (yPosition + rowHeight > pageHeight - margin) {
                document.finishPage(page);
                pageInfo = new PdfDocument.PageInfo.Builder(pageWidth, pageHeight, document.getPages().size() + 1).create();
                page = document.startPage(pageInfo);
                canvas = page.getCanvas();
                yPosition = margin;
            }
        }

        document.finishPage(page);

        File pdfDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
        if (!pdfDir.exists()) pdfDir.mkdirs();
        File file = new File(pdfDir, "HeartDiaryTable.pdf");

        try {
            document.writeTo(new FileOutputStream(file));
            Toast.makeText(requireContext(), "PDF сохранен: " + file.getAbsolutePath(), Toast.LENGTH_LONG).show();
        } catch (IOException e) {
            e.printStackTrace();
            Toast.makeText(requireContext(), "Ошибка при сохранении PDF", Toast.LENGTH_SHORT).show();
        }

        document.close();
    }
}
