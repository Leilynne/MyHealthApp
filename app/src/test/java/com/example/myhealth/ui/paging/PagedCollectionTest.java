package com.example.myhealth.ui.paging;

import static org.junit.Assert.*;

import com.example.myhealth.network.ApiService;
import com.google.gson.*;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.*;
import okhttp3.Request;
import okio.Timeout;
import org.junit.*;
import retrofit2.*;

public class PagedCollectionTest {
    static class Row {
        int id;
    }
    static class Task implements Call<JsonObject> {
        Callback<JsonObject> callback;
        boolean cancelled;
        int page;
        Map<String, String> filters;
        void success(int count, int total) {
            JsonObject body = new JsonObject();
            body.addProperty("totalItems", total);
            JsonArray rows = new JsonArray();
            for (int i = 0; i < count; i++) {
                JsonObject row = new JsonObject();
                row.addProperty("id", page * 30 + i);
                rows.add(row);
            }
            body.add("member", rows);
            callback.onResponse(this, Response.success(body));
        }
        @Override
        public void enqueue(Callback<JsonObject> callback) {
            this.callback = callback;
        }
        @Override
        public Response<JsonObject> execute() {
            throw new UnsupportedOperationException();
        }
        @Override
        public void cancel() {
            cancelled = true;
        }
        @Override
        public boolean isCanceled() {
            return cancelled;
        }
        @Override
        public boolean isExecuted() {
            return callback != null;
        }
        @Override
        public Call<JsonObject> clone() {
            throw new UnsupportedOperationException();
        }
        @Override
        public Request request() {
            return new Request.Builder().url("https://fixture.invalid/").build();
        }
        @Override
        public Timeout timeout() {
            return new Timeout();
        }
    }
    private final List<Task> calls = new ArrayList<>();
    private PagedCollection.State<Row> state;
    private PagedCollection<Row> pages;
    @Before
    public void setup() {
        ApiService api = (ApiService) Proxy.newProxyInstance(ApiService.class.getClassLoader(),
                new Class<?>[] {ApiService.class}, (proxy, method, args) -> {
                    assertEquals("getCollectionPage", method.getName());
                    Task task = new Task();
                    task.page = (Integer) args[1];
                    assertEquals(30, args[2]);
                    task.filters = new HashMap<>((Map<String, String>) args[3]);
                    calls.add(task);
                    return task;
                });
        pages = new PagedCollection<>(api, "food", Row.class, value -> state = value);
    }
    @Test
    public void fetchesOnlyRequestedPageAndPreservesSearch() {
        pages.search(" rice ");
        assertEquals(1, calls.size());
        calls.get(0).success(30, 61);
        assertEquals(30, state.rows.size());
        assertTrue(state.hasNext());
        assertEquals(1, calls.size());
        pages.next();
        pages.next();
        assertEquals(2, calls.size());
        assertEquals(2, calls.get(1).page);
        assertEquals("rice", calls.get(1).filters.get("name"));
        calls.get(1).success(30, 61);
        assertEquals(30, state.rows.size());
        assertEquals(60, state.rows.get(0).id);
        pages.previous();
        assertEquals(1, calls.get(2).page);
    }
    @Test
    public void staleSearchCannotReplaceNewerRows() {
        pages.search("old");
        Task old = calls.get(0);
        pages.search("new");
        assertTrue(old.cancelled);
        calls.get(1).success(1, 1);
        old.success(30, 300);
        assertEquals(1, state.total);
        assertEquals(1, state.rows.size());
    }
    @Test
    public void retryKeepsPageAndFilters() {
        pages.reset(Map.of("date", "2024-02-29"));
        calls.get(0).callback.onFailure(calls.get(0), new IOException());
        assertTrue(state.failed);
        pages.refresh();
        assertEquals("2024-02-29", calls.get(1).filters.get("date"));
        calls.get(1).success(0, 0);
        assertFalse(state.failed);
        assertFalse(state.hasNext());
        assertEquals(0, state.total);
    }
    @Test
    public void deletionOfLastRowOnLastPageReturnsToPreviousPage() {
        pages.search("");
        calls.get(0).success(30, 31);
        pages.next();
        calls.get(1).success(1, 31);
        pages.refresh();
        calls.get(2).success(0, 30);
        assertEquals(1, calls.get(3).page);
        calls.get(3).success(30, 30);
        assertEquals(1, state.page);
        assertFalse(state.hasNext());
    }
    @Test public void restoresPageDirectlyAndRetryPreservesFilters() {
        pages.reset(Map.of("name", "reference"), 3);
        assertEquals(1, calls.size()); assertEquals(3, calls.get(0).page);
        calls.get(0).callback.onFailure(calls.get(0), new IOException());
        pages.refresh(); assertEquals(3, calls.get(1).page);
        assertEquals("reference", calls.get(1).filters.get("name"));
        calls.get(1).success(1, 61); assertEquals(3, state.page);
    }
    @Test public void invalidRestoredPageStartsAtOne() {
        pages.reset(Collections.emptyMap(), -2); assertEquals(1, calls.get(0).page);
    }
    @Test
    public void cancelPreventsCompletionAfterDestroy() {
        pages.search("");
        Task call = calls.get(0);
        pages.cancel();
        call.success(1, 1);
        assertTrue(state.loading);
        assertTrue(call.cancelled);
    }
}
