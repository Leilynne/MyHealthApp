package com.example.myhealth.network;

import com.example.myhealth.ui.notification.RetrofitClient;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.Map;

import okhttp3.Request;
import okio.Buffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class ApiClientTest {
    @Test
    public void authenticatedPostUsesCanonicalHostAndPreservesJsonBody() throws Exception {
        // Exercise the notification facade too: both entry points must avoid redirects.
        Request request = RetrofitClient.getApiService()
                .addExerciseSession("Bearer test-token", Map.of("duration", 30))
                .request();

        assertEquals("https://myhealth.hellsingoff.org/api/exercise-session", request.url().toString());
        assertEquals("POST", request.method());
        assertEquals("Bearer test-token", request.header("Authorization"));
        assertNotNull(request.body());
        Buffer body = new Buffer();
        request.body().writeTo(body);
        assertEquals(30, JsonParser.parseString(body.readUtf8()).getAsJsonObject().get("duration").getAsInt());
    }

    @Test
    public void getQueryUsesCanonicalHostAndKeepsAuthorization() {
        Request request = ApiClient.getApiService()
                .getHeartParametersPage("Bearer test-token", "2026-12-01T00:00:00Z", "2026-12-08T00:00:00Z", 1, 30)
                .request();

        assertEquals("2026-12-01T00:00:00Z",request.url().queryParameter("datetimeFrom"));
        assertEquals("1",request.url().queryParameter("page"));
        assertEquals("GET", request.method());
        assertEquals("Bearer test-token", request.header("Authorization"));
    }

    @Test
    public void profilePatchKeepsMergePatchContentType() {
        Request request = ApiClient.getApiService()
                .editUser("Bearer test-token", Map.of("name", "Test"))
                .request();

        assertEquals("https://myhealth.hellsingoff.org/api/user/edit", request.url().toString());
        assertEquals("PATCH", request.method());
        assertNotNull(request.body());
        assertEquals("application/merge-patch+json", request.body().contentType().toString());
    }
}
