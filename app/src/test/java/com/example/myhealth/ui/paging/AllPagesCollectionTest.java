package com.example.myhealth.ui.paging;

import com.example.myhealth.network.ApiService;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import static org.junit.Assert.*;

public class AllPagesCollectionTest {
    private final List<Pending> requests = new ArrayList<>();
    private final List<PagedCollection.State<Integer>> states = new ArrayList<>();
    private final ApiService api = (ApiService) Proxy.newProxyInstance(
            ApiService.class.getClassLoader(), new Class<?>[]{ApiService.class},
            (proxy, method, args) -> {
                assertEquals("getCollectionPage", method.getName());
                Pending pending = new Pending((int) args[1], (Map<?, ?>) args[3]);
                requests.add(pending);
                return pending.call;
            });

    private static class Pending {
        final int page;
        final Map<?, ?> filters;
        boolean canceled;
        Callback<JsonObject> callback;
        @SuppressWarnings("unchecked")
        final Call<JsonObject> call = (Call<JsonObject>) Proxy.newProxyInstance(
                Call.class.getClassLoader(), new Class<?>[]{Call.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "enqueue": callback = (Callback<JsonObject>) args[0]; return null;
                        case "cancel": canceled = true; return null;
                        case "isCanceled": return canceled;
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
        Pending(int page, Map<?, ?> filters) { this.page = page; this.filters = filters; }
        void respond(int total, int count) {
            JsonObject body = new JsonObject();
            body.addProperty("totalItems", total);
            JsonArray rows = new JsonArray();
            for (int i = 0; i < count; i++) rows.add((page - 1) * 30 + i);
            body.add("member", rows);
            callback.onResponse(call, Response.success(body));
        }
    }

    private PagedCollection<Integer> collection(boolean allPages) {
        return new PagedCollection<>(api, "food-intake", Integer.class, states::add, allPages);
    }
    private PagedCollection.State<Integer> latest() { return states.get(states.size() - 1); }

    @Test public void completeCollectionAlwaysRestoresFromFirstPage() {
        PagedCollection<Integer> pages = collection(true);
        pages.reset(Map.of(), 3);
        assertEquals(1, requests.get(0).page);
        requests.get(0).respond(31,30); assertEquals(2, requests.get(1).page);
        requests.get(1).respond(31,1); assertEquals(31, latest().rows.size());
    }
    @Test public void collectsAllPagesBeforePublishingAndPreservesDateFilter() {
        PagedCollection<Integer> pages = collection(true);
        pages.reset(Map.of("date", "2026-12-14"));
        requests.get(0).respond(65, 30);
        assertTrue(latest().loading);
        requests.get(1).respond(65, 30);
        requests.get(2).respond(65, 5);
        assertEquals(65, latest().rows.size());
        assertEquals(Integer.valueOf(64), latest().rows.get(64));
        assertFalse(latest().loading);
        assertFalse(latest().failed);
        for (int i = 0; i < 3; i++) {
            assertEquals(i + 1, requests.get(i).page);
            assertEquals("2026-12-14", requests.get(i).filters.get("date"));
        }
        pages.next();
        assertEquals(3, requests.size());
        pages.refresh();
        assertEquals(1, requests.get(3).page);
    }

    @Test public void laterPageFailureDoesNotPublishPartialDayAndRetryStartsOver() {
        PagedCollection<Integer> pages = collection(true);
        pages.refresh();
        requests.get(0).respond(31, 30);
        Pending second = requests.get(1);
        second.callback.onFailure(second.call, new IOException("offline"));
        assertTrue(latest().failed);
        assertTrue(latest().rows.isEmpty());
        pages.refresh();
        assertEquals(1, requests.get(2).page);
    }

    @Test public void changingDateIgnoresCanceledPageEvenIfItResponds() {
        PagedCollection<Integer> pages = collection(true);
        pages.reset(Map.of("date", "old"));
        requests.get(0).respond(31, 30);
        Pending oldPage = requests.get(1);
        pages.reset(Map.of("date", "new"));
        assertTrue(oldPage.canceled);
        requests.get(2).respond(1, 1);
        oldPage.respond(31, 1);
        assertEquals(1, latest().rows.size());
        assertEquals(3, requests.size());
    }

    @Test public void emptyCollectionStopsAfterOneRequest() {
        collection(true).refresh();
        requests.get(0).respond(0, 0);
        assertFalse(latest().loading);
        assertFalse(latest().failed);
        assertTrue(latest().rows.isEmpty());
        assertEquals(1, requests.size());
    }

    @Test public void ordinaryCollectionsStillLoadOnlyRequestedPage() {
        PagedCollection<Integer> pages = collection(false);
        pages.refresh();
        requests.get(0).respond(31, 30);
        assertEquals(1, requests.size());
        assertTrue(latest().hasNext());
        pages.next();
        assertEquals(2, requests.get(1).page);
        requests.get(1).respond(31, 1);
        assertEquals(1, latest().rows.size());
        assertFalse(latest().hasNext());
    }
}
