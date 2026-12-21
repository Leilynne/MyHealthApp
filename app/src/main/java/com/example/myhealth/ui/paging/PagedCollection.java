package com.example.myhealth.ui.paging;

import com.example.myhealth.network.ApiClient;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.Consumer;
import retrofit2.*;

/** Explicit paged requests, optionally collected into one complete result. */
public final class PagedCollection<T> {
    public static final int PAGE_SIZE = 30;
    public static final class State<T> {
        public final List<T> rows;
        public final int page, total;
        public final boolean loading, failed;
        State(List<T> rows, int page, int total, boolean loading, boolean failed) {
            this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
            this.page = page;
            this.total = total;
            this.loading = loading;
            this.failed = failed;
        }
        public boolean hasNext() {
            return (long) page * PAGE_SIZE < total;
        }
    }
    private final com.example.myhealth.network.ApiService api;
    private final boolean allPages;
    private final String collection;
    private final Class<T> type;
    private final Consumer<State<T>> listener;
    private final Map<String, String> filters = new HashMap<>();
    private Call<JsonObject> request;
    private int generation, page = 1, total;
    private boolean loading;
    public PagedCollection(String collection, Class<T> type, Consumer<State<T>> listener) {
        this(ApiClient.getApiService(), collection, type, listener);
    }
    public PagedCollection(com.example.myhealth.network.ApiService api, String collection,
            Class<T> type, Consumer<State<T>> listener) {
        this(api, collection, type, listener, false);
    }
    public static <T> PagedCollection<T> allPages(String collection, Class<T> type,
            Consumer<State<T>> listener) {
        return new PagedCollection<>(ApiClient.getApiService(), collection, type, listener, true);
    }
    public PagedCollection(com.example.myhealth.network.ApiService api, String collection,
            Class<T> type, Consumer<State<T>> listener, boolean allPages) {
        this.allPages = allPages;
        this.api = api;
        this.collection = collection;
        this.type = type;
        this.listener = listener;
    }
    public void search(String text) {
        Map<String, String> query = new HashMap<>();
        if (!text.trim().isEmpty())
            query.put("name", text.trim());
        reset(query);
    }
    public void reset(Map<String, String> query) {
        reset(query, 1);
    }
    /** Restore a single page without fetching earlier pages; complete collections always start at 1. */
    public void reset(Map<String, String> query, int initialPage) {
        filters.clear();
        filters.putAll(query);
        load(allPages ? 1 : Math.max(1, initialPage));
    }
    public void refresh() {
        load(allPages ? 1 : page);
    }
    public void previous() {
        if (!allPages && !loading && page > 1)
            load(page - 1);
    }
    public void next() {
        if (!allPages && !loading && (long) page * PAGE_SIZE < total)
            load(page + 1);
    }
    public void cancel() {
        generation++;
        if (request != null)
            request.cancel();
        request = null;
        loading = false;
    }
    private void load(int number) {
        cancel();
        int id = generation;
        page = number;
        loading = true;
        listener.accept(new State<>(Collections.emptyList(), page, total, true, false));
        loadPage(number, id, new ArrayList<>());
    }
    private void loadPage(int number, int id, List<T> collected) {
        request = api.getCollectionPage(collection, number, PAGE_SIZE, new HashMap<>(filters));
        request.enqueue(new Callback<JsonObject>() {
            @Override
            public void onResponse(Call<JsonObject> call, Response<JsonObject> response) {
                if (id != generation)
                    return;
                try {
                    if (!response.isSuccessful() || response.body() == null)
                        throw new IllegalArgumentException();
                    JsonObject body = response.body();
                    total = body.get("totalItems").getAsInt();
                    if (total < 0 || !body.get("member").isJsonArray())
                        throw new IllegalArgumentException();
                    List<T> rows = new ArrayList<>();
                    Gson gson = new Gson();
                    for (JsonElement item : body.getAsJsonArray("member"))
                        rows.add(gson.fromJson(item, type));
                    if (rows.size() > PAGE_SIZE)
                        throw new IllegalArgumentException();
                    if (allPages) {
                        collected.addAll(rows);
                        if ((long) number * PAGE_SIZE < total) {
                            // An empty intermediate page is an incomplete response, not success.
                            if (rows.isEmpty()) throw new IllegalArgumentException();
                            loadPage(number + 1, id, collected);
                            return;
                        }
                        rows = collected;
                    }
                    // Deleting the last item on a page can move the end of the collection
                    // backwards.
                    if (!allPages && rows.isEmpty() && page > 1) {
                        load(Math.min(page - 1,
                                Math.max(1, (int) (((long) total + PAGE_SIZE - 1) / PAGE_SIZE))));
                        return;
                    }
                    loading = false;
                    listener.accept(new State<>(rows, page, total, false, false));
                } catch (RuntimeException error) {
                    failed(id);
                }
            }
            @Override
            public void onFailure(Call<JsonObject> call, Throwable error) {
                if (!call.isCanceled())
                    failed(id);
            }
        });
    }
    private void failed(int id) {
        if (id != generation)
            return;
        loading = false;
        listener.accept(new State<>(Collections.emptyList(), page, total, false, true));
    }
}
