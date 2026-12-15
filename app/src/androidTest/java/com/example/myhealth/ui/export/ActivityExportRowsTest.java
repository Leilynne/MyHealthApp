package com.example.myhealth.ui.export;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.myhealth.network.ApiClient;
import com.example.myhealth.network.ApiService;
import java.io.IOException;
import java.lang.reflect.Field;
import okhttp3.*;
import org.junit.*;
import org.junit.runner.RunWith;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ActivityExportRowsTest {
    private SharedPreferences preferences;
    private String originalSession;
    private Field serviceField;
    private Object originalService;
    private int requests;
    private boolean duplicate;
    private Context context;

    @Before public void setUp() throws Exception {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        preferences = context.getSharedPreferences("MyHealthPrefs", 0);
        originalSession = preferences.getString("health_session_id", null);
        preferences.edit().putString("health_session_id", "export-fixture").commit();
        ApiService mock = new Retrofit.Builder().baseUrl("https://fixture.invalid/")
            .client(new OkHttpClient.Builder().addInterceptor(chain -> {
                requests++;
                Request request = chain.request();
                assertEquals("2026-12-01", request.url().queryParameter("dateFrom"));
                assertEquals("2026-12-15", request.url().queryParameter("dateTo"));
                assertEquals("Asia/Yekaterinburg", request.url().queryParameter("timeZone"));
                int page = Integer.parseInt(request.url().queryParameter("page"));
                StringBuilder json = new StringBuilder("{\"totalItems\":101,\"itemsPerPage\":100,\"page\":")
                    .append(page).append(",\"member\":[");
                int count = page == 1 ? 100 : 1;
                for (int i = 0; i < count; i++) {
                    if (i > 0) json.append(',');
                    // Manual and watch IDs can overlap legitimately.
                    int id = page == 1 ? i / 2 + 1 : duplicate ? 1 : 51;
                    String source = page == 1 && i % 2 == 1 ? "watch" : "manual";
                    json.append("{\"id\":").append(id).append(",\"source\":\"").append(source)
                        .append("\",\"startMs\":1000,\"endMs\":61000,\"durationSeconds\":60}");
                }
                return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(200).message("Fixture").body(ResponseBody.create(
                        MediaType.get("application/json"), json.append("]}").toString())).build();
            }).build()).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService.class);
        serviceField = ApiClient.class.getDeclaredField("apiService");
        serviceField.setAccessible(true);
        originalService = serviceField.get(null);
        serviceField.set(null, mock);
    }
    @After public void tearDown() throws Exception {
        serviceField.set(null, originalService);
        SharedPreferences.Editor editor = preferences.edit();
        if (originalSession == null) editor.remove("health_session_id");
        else editor.putString("health_session_id", originalSession);
        editor.commit();
    }
    private ActivityExportRows reader() {
        Bundle range = new Bundle();
        range.putString("from", "2026-12-01");
        range.putString("to", "2026-12-15");
        range.putString("zone", "Asia/Yekaterinburg");
        return new ActivityExportRows(context, range, (loaded, total) -> {});
    }
    @Test public void exportsAllPagesWithOverlappingSourceIds() throws Exception {
        ActivityExportRows rows = reader();
        rows.prepare();
        assertEquals(101, rows.size());
        for (int i = 0; i < rows.size(); i++) assertNotNull(rows.next());
        rows.verifyComplete();
        assertEquals(2, requests);
    }
    @Test public void rejectsDuplicateRowsAcrossPages() throws Exception {
        duplicate = true;
        ActivityExportRows rows = reader();
        rows.prepare();
        for (int i = 0; i < 100; i++) rows.next();
        assertThrows(IOException.class, rows::next);
    }
    @Test public void stopsWhenAccountChanges() throws Exception {
        ActivityExportRows rows = reader();
        rows.prepare();
        preferences.edit().putString("health_session_id", "another-account").commit();
        assertThrows(IOException.class, rows::next);
        assertEquals(1, requests);
    }
}
