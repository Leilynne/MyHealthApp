package com.example.myhealth.ui.activity;

import com.example.myhealth.validation.DecimalInput;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import com.example.myhealth.R;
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

public final class ActivityDiaryPdfExporter {
    private static final int PAGE_WIDTH = 595;
    private static final int PAGE_HEIGHT = 842;
    private static final int MARGIN = 28;
    private static final int TABLE_TOP = 114;
    private static final int HEADER_HEIGHT = 36;
    private static final int ROW_HEIGHT = 40;
    private static final int ROWS_PER_PAGE = 16;
    private static final int[] COLUMN_WIDTHS = {130, 190, 110, 109};

    private ActivityDiaryPdfExporter() {}

    public static void write(Context context, List<ActivityDiaryPage.Item> rows, OutputStream output)
            throws IOException {
        write(context, PdfRows.from(rows), null, ZoneId.systemDefault(), output);
    }

    public static void write(Context context, PdfRows<ActivityDiaryPage.Item> rows, ChartDateRange range,
                             ZoneId zone, OutputStream output) throws IOException {
        if (rows.size() == 0) {
            throw new IllegalArgumentException("No measurements to export");
        }
        String generatedAt = ZonedDateTime.now(zone)
                .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT));
        String[] headers = {context.getString(R.string.weight_diary_datetime),
                context.getString(R.string.activity_export_name),
                context.getString(R.string.activity_export_duration),
                context.getString(R.string.activity_export_energy)};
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
                    canvas.drawText(context.getString(R.string.activity_diary_title), MARGIN, 44, text);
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
                    text.setTextSize(10);
                    int firstRow = pageIndex * ROWS_PER_PAGE;
                    int lastRow = (int) Math.min((long) firstRow + ROWS_PER_PAGE, rows.size());
                    for (int rowIndex = firstRow; rowIndex < lastRow; rowIndex++) {
                        ActivityDiaryPage.Item item = rows.next();
                        String[] values = {
                                DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(java.time.Instant.ofEpochMilli(item.startMs)) + "\n"
                                        + DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(zone).format(java.time.Instant.ofEpochMilli(item.startMs)),
                                activityLabel(context, item),
                                DecimalInput.formatRounded(item.durationSeconds / 60.0),
                                item.calories == null ? "—" : DecimalInput.formatCalories(item.calories)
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

    private static String activityLabel(Context context, ActivityDiaryPage.Item item) {
        String name = item.name == null || item.name.trim().isEmpty()
                ? com.example.myhealth.health.WorkoutNames.forType(context, item.exerciseType) : item.name;
        return name.replace('\n', ' ') + "\n" + context.getString("watch".equals(item.source)
                ? R.string.activity_diary_watch : R.string.activity_diary_manual);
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
                canvas.drawText(android.text.TextUtils.ellipsize(line, new android.text.TextPaint(text),
                        width - 12, android.text.TextUtils.TruncateAt.END).toString(), x + width / 2f, baseline, text);
                baseline += 15;
            }
            x += width;
        }
    }
}
