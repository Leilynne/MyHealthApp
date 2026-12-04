package com.example.myhealth;

import android.content.Context;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myhealth.ui.heart.HeartDiaryPdfExporter;
import com.example.myhealth.ui.heart.HeartParameterDto;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

@RunWith(AndroidJUnit4.class)
public class HeartDiaryPdfExporterTest {
    @Test
    public void pageBoundariesDoNotAddEmptyTrailingPages() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (int count : new int[]{1, 16, 17, 32, 33}) {
            File pdf = new File(context.getExternalCacheDir(), "heart-diary-" + count + ".pdf");
            List<HeartParameterDto> rows = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                HeartParameterDto row = new HeartParameterDto();
                row.datetime = i % 2 == 0 ? "2026-12-04 22:58:33" : "2026-12-05T03:58:33+05:00";
                row.arm = i % 2 == 0 ? "left" : "right";
                row.systola = 120;
                row.diastola = 80;
                row.heartbeat = 72;
                rows.add(row);
            }
            try (FileOutputStream output = new FileOutputStream(pdf)) {
                HeartDiaryPdfExporter.write(context, rows, output);
            }
            try (ParcelFileDescriptor file = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
                 PdfRenderer renderer = new PdfRenderer(file)) {
                assertEquals("Measurement count: " + count, (count + 15) / 16, renderer.getPageCount());
            }
        }
    }
}
