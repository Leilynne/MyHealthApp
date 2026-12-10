package com.example.myhealth.ui.export;

import static org.junit.Assert.*;

import com.example.myhealth.network.ApiService;
import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import okhttp3.*;
import org.junit.*;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class PagedExportRowsTest {
    static class Row {
        int id;
    }
    private final List<Request> requests = new ArrayList<>();
    private int total = 205, failPage, changedPage, duplicatePage, emptyPage;
    private PagedExportRows<Row> reader(Map<String, String> filters) {
        ApiService api =
                new Retrofit.Builder()
                        .baseUrl("https://fixture.invalid/")
                        .client(new OkHttpClient.Builder()
                                        .addInterceptor(chain -> {
                                            Request request = chain.request();
                                            requests.add(request);
                                            int page = Integer.parseInt(
                                                    request.url().queryParameter("page"));
                                            assertEquals("100",
                                                    request.url().queryParameter("itemsPerPage"));
                                            JsonObject body = new JsonObject();
                                            body.addProperty("totalItems",
                                                    page == changedPage ? total + 1 : total);
                                            JsonArray members = new JsonArray();
                                            for (int i = (page - 1) * 100 + 1; page != emptyPage
                                                    && i <= Math.min(page * 100, total);
                                                    i++) {
                                                JsonObject row = new JsonObject();
                                                row.addProperty(
                                                        "id", page == duplicatePage ? 1 : i);
                                                members.add(row);
                                            }
                                            body.add("member", members);
                                            return new Response.Builder()
                                                    .request(request)
                                                    .protocol(Protocol.HTTP_1_1)
                                                    .code(page == failPage ? 503 : 200)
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
        return new PagedExportRows<>(
                api, "weight-parameters", Row.class, filters, (loaded, count) -> {});
    }
    @Test
    public void loadsEveryRowIncludingMoreThanOneHundredPages() throws Exception {
        total = 10005;
        Map<String, String> filters = new HashMap<>(Map.of(
                "datetimeFrom", "2024-02-28T19:00:00Z", "datetimeTo", "2024-03-01T19:00:00Z"));
        PagedExportRows<Row> rows = reader(filters);
        filters.put("datetimeFrom", "changed-after-start");
        rows.prepare();
        assertEquals(total, rows.size());
        assertEquals(1, requests.size());
        for (int i = 1; i <= total; i++) assertEquals(i, rows.next().id);
        rows.verifyComplete();
        assertEquals(101, requests.size());
        for (Request request : requests) {
            assertEquals("2024-02-28T19:00:00Z", request.url().queryParameter("datetimeFrom"));
            assertEquals("2024-03-01T19:00:00Z", request.url().queryParameter("datetimeTo"));
        }
    }
    @Test
    public void laterPageFailureCannotLookLikeCompleteExport() throws Exception {
        failPage = 2;
        PagedExportRows<Row> rows = reader(Map.of());
        rows.prepare();
        for (int i = 0; i < 100; i++) rows.next();
        assertThrows(IOException.class, rows::next);
        assertThrows(IOException.class, rows::verifyComplete);
    }
    @Test
    public void changedCountsAndDuplicateRowsAreRejected() throws Exception {
        for (int failure = 0; failure < 3; failure++) {
            changedPage = failure == 0 ? 2 : 0;
            duplicatePage = failure == 1 ? 2 : 0;
            emptyPage = failure == 2 ? 2 : 0;
            PagedExportRows<Row> rows = reader(Map.of());
            rows.prepare();
            for (int i = 0; i < 100; i++) rows.next();
            assertThrows(IOException.class, rows::next);
        }
    }
    @Test
    public void cancellationStopsBeforeAnotherPageIsRequested() throws Exception {
        PagedExportRows<Row> rows = reader(Map.of());
        rows.prepare();
        for (int i = 0; i < 100; i++) rows.next();
        rows.cancel();
        assertThrows(IOException.class, rows::next);
        assertEquals(1, requests.size());
    }
    @Test
    public void emptyRangeIsReportedWithoutFetchingExtraPages() throws Exception {
        total = 0;
        PagedExportRows<Row> rows = reader(Map.of());
        rows.prepare();
        assertEquals(0, rows.size());
        rows.verifyComplete();
        assertEquals(1, requests.size());
    }
}
