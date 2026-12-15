package com.example.myhealth;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.ui.activity.ActivityDiaryPdfExporter;
import com.example.myhealth.ui.activity.ActivityDiaryPage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class ActivityDiaryPdfExporterTest {
    @Test
    public void pageBoundariesDoNotAddEmptyTrailingPages() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (int count : new int[]{1, 16, 17, 32, 33}) {
            File pdf = new File(context.getExternalCacheDir(), "activity-diary-" + count + ".pdf");
            List<ActivityDiaryPage.Item> rows = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                ActivityDiaryPage.Item row = new ActivityDiaryPage.Item();
                row.startMs = 1796400000000L + i * 3600000L;
                row.endMs = row.startMs + 3600000;
                row.durationSeconds = 3600;
                row.name = "Очень длинное название тренировки для проверки границ таблицы";
                row.source = i % 2 == 0 ? "watch" : "manual";
                row.calories = i % 2 == 0 ? null : 72.5;
                rows.add(row);
            }
            try (FileOutputStream output = new FileOutputStream(pdf)) {
                ActivityDiaryPdfExporter.write(context, rows, output);
            }
            try (ParcelFileDescriptor file = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer renderer = new PdfRenderer(file)) {
                assertEquals("Measurement count: " + count, (count + 15) / 16, renderer.getPageCount());
            }
        }
    }
}
