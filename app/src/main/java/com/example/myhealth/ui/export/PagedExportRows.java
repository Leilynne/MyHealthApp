package com.example.myhealth.ui.export;

import com.example.myhealth.network.ApiService;
import com.google.gson.*;
import java.io.IOException;
import java.util.*;
import java.util.function.BiConsumer;
import retrofit2.Call;
import retrofit2.Response;

/** Runs on an export worker, retaining only one API page and the IDs already seen. */
public final class PagedExportRows<T> implements ExportRows<T> {
    private final ApiService api;
    private final String collection;
    private final Class<T> type;
    private final Map<String, String> filters;
    private final BiConsumer<Integer, Integer> progress;
    private final ArrayDeque<T> buffer = new ArrayDeque<>();
    private final Set<Integer> ids = new HashSet<>();
    private final Gson gson = new Gson();
    private volatile Call<JsonObject> request;
    private volatile boolean cancelled;
    private int total = -1, page, received, delivered;

    public PagedExportRows(ApiService api, String collection, Class<T> type,
            Map<String, String> filters, BiConsumer<Integer, Integer> progress) {
        this.api = api;
        this.collection = collection;
        this.type = type;
        this.filters = Collections.unmodifiableMap(new HashMap<>(filters));
        this.progress = progress;
    }
    public void prepare() throws IOException {
        fetch();
    }
    @Override
    public int size() {
        if (total < 0)
            throw new IllegalStateException("Export has not been prepared");
        return total;
    }
    @Override
    public T next() throws IOException {
        checkCancelled();
        if (delivered >= size())
            throw new IOException("Unexpected end of export");
        if (buffer.isEmpty())
            fetch();
        T row = buffer.removeFirst();
        delivered++;
        return row;
    }
    public void verifyComplete() throws IOException {
        checkCancelled();
        if (delivered != size() || received != size() || !buffer.isEmpty())
            throw new IOException("Incomplete export");
    }
    public void cancel() {
        cancelled = true;
        Call<?> call = request;
        if (call != null)
            call.cancel();
    }
    private void checkCancelled() throws IOException {
        if (cancelled || Thread.currentThread().isInterrupted())
            throw new IOException("Export cancelled");
    }
    private void fetch() throws IOException {
        checkCancelled();
        request = api.getCollectionPage(collection, ++page, 100, filters);
        checkCancelled();
        Response<JsonObject> response = request.execute();
        checkCancelled();
        if (!response.isSuccessful() || response.body() == null) {
            if (response.errorBody() != null)
                response.errorBody().close();
            throw new IOException("Export page failed: HTTP " + response.code());
        }
        try {
            JsonObject body = response.body();
            int count = body.get("totalItems").getAsInt();
            if (count < 0 || (total >= 0 && count != total))
                throw new IOException("Collection changed during export; retry");
            total = count;
            JsonArray members = body.getAsJsonArray("member");
            if (members == null || members.size() > 100 || received + members.size() > total)
                throw new IOException("Invalid export page");
            if (members.isEmpty() && received < total)
                throw new IOException("Incomplete export");
            for (JsonElement item : members) {
                int id = item.getAsJsonObject().get("id").getAsInt();
                if (id <= 0 || !ids.add(id))
                    throw new IOException("Duplicate or invalid measurement ID");
                buffer.addLast(gson.fromJson(item, type));
            }
            received += members.size();
            progress.accept(received, total);
        } catch (RuntimeException error) {
            throw new IOException("Invalid export data", error);
        }
    }
}
