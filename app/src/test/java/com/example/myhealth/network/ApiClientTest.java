package com.example.myhealth.network;

import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.Map;

import okhttp3.Request;
import okio.Buffer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class ApiClientTest {
    @Test
    public void scopedPostUsesCanonicalHostAndPreservesJsonBody() throws Exception {
        // Exercise the production scoped endpoint; authorization is added by the session interceptor.
        Request request = ApiClient.getApiService()
                .saveExerciseSession(Map.of("duration", 30), new SessionScope("test-session"))
                .request();

        assertEquals("https://myhealth.hellsingoff.org/api/exercise-session", request.url().toString());
        assertEquals("POST", request.method());
        assertEquals("test-session", request.tag(SessionScope.class).getId());
        assertNotNull(request.body());
        Buffer body = new Buffer();
        request.body().writeTo(body);
        assertEquals(30, JsonParser.parseString(body.readUtf8()).getAsJsonObject().get("duration").getAsInt());
    }

    @Test
    public void getQueryUsesCanonicalHostAndKeepsSessionScope() {
        Request request = ApiClient.getApiService()
                .getHeartDiaryPage("2026-12-01T00:00:00Z", "2026-12-08T00:00:00Z", 1, 30, new SessionScope("test-session"))
                .request();

        assertEquals("2026-12-01T00:00:00Z",request.url().queryParameter("datetimeFrom"));
        assertEquals("1",request.url().queryParameter("page"));
        assertEquals("GET", request.method());
        assertEquals("test-session", request.tag(SessionScope.class).getId());
    }

    @Test
    public void profilePatchKeepsMergePatchContentType() {
        Request request = ApiClient.getApiService()
                .updateProfile(Map.of("name", "Test"), new SessionScope("test-session"))
                .request();

        assertEquals("https://myhealth.hellsingoff.org/api/user/edit", request.url().toString());
        assertEquals("PATCH", request.method());
        assertNotNull(request.body());
        assertEquals("application/merge-patch+json", request.body().contentType().toString());
    }
}
