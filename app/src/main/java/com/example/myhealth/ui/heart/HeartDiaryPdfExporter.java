package com.example.myhealth.ui.heart;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import com.example.myhealth.R;
import com.example.myhealth.time.ApiDateTime;
import com.example.myhealth.ui.export.PdfRows;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.ui.diary.DiaryDates;

import java.io.IOException;
import java.io.OutputStream;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public final class HeartDiaryPdfExporter {
    private static final int PAGE_WIDTH = 595;
    private static final int PAGE_HEIGHT = 842;
    private static final int MARGIN = 28;
    private static final int TABLE_TOP = 114;
    private static final int HEADER_HEIGHT = 36;
    private static final int ROW_HEIGHT = 40;
    private static final int ROWS_PER_PAGE = 16;
    private static final int[] COLUMN_WIDTHS = {130, 85, 108, 108, 108};

    private HeartDiaryPdfExporter() {}

    public static void write(Context context, List<HeartParameterDto> rows, OutputStream output)
            throws IOException {
        write(context, PdfRows.from(rows), null, ZoneId.systemDefault(), output);
    }

    public static void write(Context context, PdfRows<HeartParameterDto> rows, ChartDateRange range,
                             ZoneId zone, OutputStream output) throws IOException {
        if (rows.size() == 0) {
            throw new IllegalArgumentException("No measurements to export");
        }
        String generatedAt = ZonedDateTime.now(zone)
                .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT));
        String[] headers = {
                context.getString(R.string.heart_pdf_datetime),
                context.getString(R.string.heart_pdf_arm),
                context.getString(R.string.heart_pdf_systolic),
                context.getString(R.string.heart_pdf_diastolic),
                context.getString(R.string.heart_pdf_pulse)
        };
        Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        text.setColor(Color.BLACK);
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setColor(Color.rgb(166, 185, 175));
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(0.75f);
        Paint headerBackground = new Paint();
        headerBackground.setColor(Color.rgb(232, 240, 235));
        int pageCount = (int) (((long) rows.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);

        PdfDocument document = new PdfDocument();
        try {
            for (int pageIndex = 0; pageIndex < pageCount; pageIndex++) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Export cancelled");
                PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(
                        PAGE_WIDTH, PAGE_HEIGHT, pageIndex + 1).create());
                try {
                    Canvas canvas = page.getCanvas();
                    text.setTextAlign(Paint.Align.LEFT);
                    text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                    text.setTextSize(18);
                    canvas.drawText(context.getString(R.string.heart_pdf_title), MARGIN, 44, text);
                    text.setTypeface(Typeface.DEFAULT);
                    text.setTextSize(10);
                    canvas.drawText(context.getString(R.string.heart_pdf_generated, generatedAt), MARGIN, 64, text);
                    canvas.drawText(context.getString(R.string.heart_pdf_timezone, zone.getId()), MARGIN, 80, text);

                    if (range != null) {
                        canvas.drawText(context.getString(R.string.export_pdf_period,
                                DiaryDates.display(range.from), DiaryDates.display(range.to)), MARGIN, 96, text);
                    }
                    canvas.drawRect(MARGIN, TABLE_TOP, PAGE_WIDTH - MARGIN,
                            TABLE_TOP + HEADER_HEIGHT, headerBackground);
                    text.setTextSize(11);
                    text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                    drawRow(canvas, headers, TABLE_TOP, HEADER_HEIGHT, text, border);
                    text.setTypeface(Typeface.DEFAULT);
                    text.setTextSize(12);
                    int firstRow = pageIndex * ROWS_PER_PAGE;
                    int lastRow = (int) Math.min((long) firstRow + ROWS_PER_PAGE, rows.size());
                    for (int rowIndex = firstRow; rowIndex < lastRow; rowIndex++) {
                        HeartParameterDto item = rows.next();
                        String[] values = {
                                ApiDateTime.format(item.datetime, "HH:mm", zone) + "\n"
                                        + ApiDateTime.format(item.datetime, "dd.MM.yyyy", zone),
                                armLabel(context, item.arm),
                                String.valueOf(item.systola),
                                String.valueOf(item.diastola),
                                String.valueOf(item.heartbeat)
                        };
                        drawRow(canvas, values, TABLE_TOP + HEADER_HEIGHT
                                + (rowIndex - firstRow) * ROW_HEIGHT, ROW_HEIGHT, text, border);
                    }
                    text.setTextAlign(Paint.Align.RIGHT);
                    text.setTextSize(10);
                    canvas.drawText(context.getString(R.string.heart_pdf_page, pageIndex + 1, pageCount),
                            PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 22, text);
                } finally {
                    document.finishPage(page);
                }
            }
            document.writeTo(output);
        } finally {
            document.close();
        }
    }

    private static String armLabel(Context context, String arm) {
        if ("left".equals(arm)) return context.getString(R.string.heart_pdf_left_arm);
        if ("right".equals(arm)) return context.getString(R.string.heart_pdf_right_arm);
        return "—";
    }

    private static void drawRow(Canvas canvas, String[] values, int top, int height,
                                Paint text, Paint border) {
        int x = MARGIN;
        text.setTextAlign(Paint.Align.CENTER);
        for (int column = 0; column < values.length; column++) {
            int width = COLUMN_WIDTHS[column];
            canvas.drawRect(x, top, x + width, top + height, border);
            String[] lines = values[column].split("\n");
            float baseline = top + height / 2f - (lines.length - 1) * 7.5f
                    - (text.ascent() + text.descent()) / 2f;
            for (String line : lines) {
                canvas.drawText(line, x + width / 2f, baseline, text);
                baseline += 15;
            }
            x += width;
        }
    }
}
