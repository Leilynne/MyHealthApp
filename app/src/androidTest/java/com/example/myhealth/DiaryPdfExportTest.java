package com.example.myhealth;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.view.*;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.network.*;
import com.example.myhealth.ui.activity.WeightDiaryFragment;
import com.example.myhealth.ui.charts.ChartDateRange;
import com.example.myhealth.ui.export.*;
import com.example.myhealth.ui.heart.HeartDiaryFragment;
import com.example.myhealth.testing.DiaryTestHostActivity;
import com.google.gson.*;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import okhttp3.*;
import org.junit.*;
import org.junit.runner.RunWith;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Real fragment, document-picker callback, background export and PDF content; HTTP stays in
 * memory.
 */
@RunWith(AndroidJUnit4.class)
public class DiaryPdfExportTest {
    @org.junit.Rule public final androidx.compose.ui.test.junit4.ComposeTestRule compose = FoodCatalogComposeActions.rule();
    private static final int COUNT = 205;
    private final List<Request> exports = new CopyOnWriteArrayList<>();
    private final CountDownLatch secondPage = new CountDownLatch(1),
                                 release = new CountDownLatch(1);
    private Field serviceField;
    private Object originalService;
    private SharedPreferences prefs;
    private String oldToken, oldSession;
    private Instrumentation.ActivityMonitor monitor;
    private File target;
    private volatile boolean pause, failLast;
    private final ChartDateRange range =
            new ChartDateRange(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1));

    @Before
    public void setup() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        prefs = context.getSharedPreferences("MyHealthPrefs", 0);
        oldToken = prefs.getString("auth_token", null); oldSession = prefs.getString("health_session_id", null);
        prefs.edit().putString("auth_token", "pdf-fixture").putString("health_session_id", "pdf-session").commit();
        target = File.createTempFile("complete-diary-", ".pdf", context.getExternalCacheDir());
        IntentFilter filter = new IntentFilter(Intent.ACTION_CREATE_DOCUMENT);
        filter.addCategory(Intent.CATEGORY_OPENABLE);
        filter.addDataType("application/pdf");
        monitor = InstrumentationRegistry.getInstrumentation().addMonitor(filter,
                new Instrumentation.ActivityResult(
                        Activity.RESULT_OK, new Intent().setData(Uri.fromFile(target))),
                true);
        ApiService api =
                new Retrofit.Builder()
                        .baseUrl("https://fixture.invalid/")
                        .client(new OkHttpClient.Builder()
                                        .addInterceptor(chain -> {
                                            Request request = chain.request();
                                            assertEquals(range.datetimeFrom(),
                                                    request.url().queryParameter("datetimeFrom"));
                                            assertEquals(range.datetimeTo(),
                                                    request.url().queryParameter("datetimeTo"));
                                            int page = Integer.parseInt(
                                                    request.url().queryParameter("page"));
                                            int size = Integer.parseInt(
                                                    request.url().queryParameter("itemsPerPage"));
                                            boolean export = size == 100;
                                            if (export) {
                                                exports.add(request);
                                                if (page == 2 && pause) {
                                                    secondPage.countDown();
                                                    try {
                                                        if (!release.await(15, TimeUnit.SECONDS))
                                                            throw new IOException(
                                                                    "Test release timed out");
                                                    } catch (InterruptedException error) {
                                                        Thread.currentThread().interrupt();
                                                        throw new IOException(error);
                                                    }
                                                }
                                            }
                                            JsonObject body = new JsonObject();
                                            body.addProperty("totalItems", COUNT);
                                            JsonArray rows = new JsonArray();
                                            for (int id = (page - 1) * size + 1;
                                                    id <= Math.min(page * size, COUNT); id++) {
                                                JsonObject row = new JsonObject();
                                                row.addProperty("id", id);
                                                row.addProperty("weight", 1000 + id);
                                                row.addProperty("systola", 1000 + id);
                                                row.addProperty("diastola", 80);
                                                row.addProperty("heartbeat", 72);
                                                row.addProperty("arm", "left");
                                                row.addProperty("datetime", "2024-02-29T12:00:00Z");
                                                rows.add(row);
                                            }
                                            body.add("member", rows);
                                            return new Response.Builder()
                                                    .request(request)
                                                    .protocol(Protocol.HTTP_1_1)
                                                    .code(export && page == 3 && failLast ? 503
                                                                                          : 200)
                                                    .message("Fixture")
                                                    .body(ResponseBody.create(
                                                            MediaType.get("application/json"),
                                                            body.toString()))
                                                    .build();
                                        })
                                        .build())
                        .addConverterFactory(GsonConverterFactory.create())
                        .build()
                        .create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, api);
    }
    @After
    public void cleanup() throws Exception {
        release.countDown();
        InstrumentationRegistry.getInstrumentation().removeMonitor(monitor);
        serviceField.set(null, originalService);
        SharedPreferences.Editor edit = prefs.edit();
        if (oldToken == null) edit.remove("auth_token"); else edit.putString("auth_token", oldToken);
        if (oldSession == null) edit.remove("health_session_id"); else edit.putString("health_session_id", oldSession);
        edit.commit();
    }
    @Test
    public void weightExportIncludesEveryPageAndSurvivesRotation() throws Exception {
        success(false);
    }
    @Test
    public void heartExportIncludesEveryPageAndSurvivesRotation() throws Exception {
        success(true);
    }
    @Test
    public void failedLaterPageNeverReplacesTheDestinationWithPartialPdf() throws Exception {
        failLast = true;
        try (FileOutputStream output = new FileOutputStream(target)) {
            output.write("unchanged".getBytes(StandardCharsets.UTF_8));
        }
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch(false)) {
            ActivityComposeActions.click(compose, R.id.exportWeightPdf);
            await(() -> exports.size() >= 3 && !busy(scenario));
            assertEquals("unchanged",
                    new String(java.nio.file.Files.readAllBytes(target.toPath()),
                            StandardCharsets.UTF_8));
        }
    }
    private ActivityScenario<DiaryTestHostActivity> launch(boolean heart) {
        ActivityScenario<DiaryTestHostActivity> scenario =
                ActivityScenario.launch(DiaryTestHostActivity.class);
        scenario.onActivity(activity -> {
            Fragment fragment = heart ? new HeartDiaryFragment() : new WeightDiaryFragment();
            Bundle args = new Bundle();
            Bundle dates = new Bundle();
            dates.putString("from", range.from.toString());
            dates.putString("to", range.to.toString());
            args.putBundle(DiaryNavigation.RANGE, dates);
            fragment.setArguments(args);
            ((ViewGroup) activity.findViewById(R.id.diaryTestContainer)).removeAllViews();
            activity.getSupportFragmentManager()
                    .beginTransaction()
                    .replace(R.id.diaryTestContainer, fragment, "export-fixture")
                    .commitNow();
        });
        await(() -> count(scenario, heart) == 30);
        return scenario;
    }
    private void success(boolean heart) throws Exception {
        pause = true;
        try (ActivityScenario<DiaryTestHostActivity> scenario = launch(heart)) {
            if (heart) HeartComposeActions.click(compose, R.id.pageNext);
            else ActivityComposeActions.click(compose, R.id.pageNext);
            await(() -> {
                if (!heart) return "1031".equals(ActivityComposeActions.weightText(compose));
                return "1031".equals(HeartComposeActions.value(compose));
            });
            if (heart) HeartComposeActions.click(compose, R.id.exportPdfButton);
            else ActivityComposeActions.click(compose, R.id.exportWeightPdf);
            assertTrue(secondPage.await(10, TimeUnit.SECONDS));
            scenario.onActivity(activity -> {
                Fragment fragment =
                        activity.getSupportFragmentManager().findFragmentByTag("export-fixture");
                Bundle saved = new Bundle();
                fragment.onSaveInstanceState(saved);
                Parcel parcel = Parcel.obtain();
                try {
                    parcel.writeBundle(saved);
                    assertTrue("Measurement rows must not enter saved instance state",
                            parcel.dataSize() < 8192);
                } finally {
                    parcel.recycle();
                }
            });
            scenario.recreate();
            assertTrue(busy(scenario));
            release.countDown();
            await(() -> exports.size() == 3 && !busy(scenario) && target.length() > 100);
            assertEquals(List.of("1", "2", "3"),
                    Arrays.asList(exports.get(0).url().queryParameter("page"),
                            exports.get(1).url().queryParameter("page"),
                            exports.get(2).url().queryParameter("page")));
            inspectPdf(heart);
        }
    }
    private void inspectPdf(boolean heart) throws Exception {
        StringBuilder text = new StringBuilder();
        try (ParcelFileDescriptor file =
                        ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY);
                PdfRenderer renderer = new PdfRenderer(file)) {
            assertEquals((COUNT + 15) / 16, renderer.getPageCount());
            for (int index = 0; index < renderer.getPageCount(); index++)
                try (PdfRenderer.Page page = renderer.openPage(index)) {
                    if (Build.VERSION.SDK_INT >= 35)
                        for (android.graphics.pdf.content.PdfPageTextContent part :
                                page.getTextContents())
                            text.append(part.getText()).append('\n');
                    if (index == 0 || index == renderer.getPageCount() - 1) {
                        Bitmap image = Bitmap.createBitmap(
                                page.getWidth(), page.getHeight(), Bitmap.Config.ARGB_8888);
                        image.eraseColor(android.graphics.Color.WHITE);
                    page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                        File png = new File(target.getParentFile(),
                                (heart ? "heart" : "weight") + "-complete-export-" + index
                                        + ".png");
                        try (OutputStream output = new FileOutputStream(png)) {
                            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, output));
                        }
                        image.recycle();
                    }
                }
        }
        if (Build.VERSION.SDK_INT >= 35) {
            assertTrue(text.toString(), text.toString().contains("29.02.2024"));
            assertTrue(text.toString().contains("01.03.2024"));
            // PdfRenderer may insert whitespace between numeric glyphs in wide table cells.
            String numericText = text.toString().replaceAll("\\s+", "");
            for (int id = 1; id <= COUNT; id++)
                assertTrue("Missing measurement " + id, numericText.contains(String.valueOf(1000 + id)));
        }
    }
    private int count(ActivityScenario<DiaryTestHostActivity> scenario, boolean heart) {
        if (!heart) {
            int[] count = {-1};
            scenario.onActivity(activity -> count[0] = new ViewModelProvider(activity.getSupportFragmentManager().findFragmentByTag("export-fixture"))
                    .get(com.example.myhealth.ui.activity.WeightDiaryViewModel.class).getState().getValue().getItems().size());
            return count[0];
        }
        int[] count = {-1};
        scenario.onActivity(activity -> count[0] = new ViewModelProvider(activity.getSupportFragmentManager().findFragmentByTag("export-fixture"))
                .get(com.example.myhealth.ui.heart.HeartDiaryViewModel.class).getState().getValue().getItems().size());
        return count[0];
    }

    private boolean busy(ActivityScenario<DiaryTestHostActivity> scenario) {
        boolean[] busy = {false};
        scenario.onActivity(activity -> {
            Fragment fragment =
                    activity.getSupportFragmentManager().findFragmentByTag("export-fixture");
            busy[0] = new ViewModelProvider(fragment).get(DiaryPdfExportModel.class).busy();
        });
        return busy[0];
    }
    private void await(BooleanSupplier condition) {
        long end = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < end) {
            if (condition.getAsBoolean())
                return;
            SystemClock.sleep(40);
        }
        assertTrue("Timed out waiting for PDF export", condition.getAsBoolean());
    }
}
