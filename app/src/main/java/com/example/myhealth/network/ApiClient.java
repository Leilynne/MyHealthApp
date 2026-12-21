package com.example.myhealth.network;

import com.example.myhealth.BuildConfig;

import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {

    private static Retrofit retrofit;
    private static PreferencesSessionStore sessionStore;

    public static synchronized void initialize(android.content.SharedPreferences preferences) {
        sessionStore = new PreferencesSessionStore(preferences);
        retrofit = null;
        apiService = null;
    }
    private static ApiService apiService;

    public static void saveSession(String access, String refresh) {
        if (sessionStore == null) throw new IllegalStateException("Application session is not initialized");
        synchronized (sessionStore) { sessionStore.startSession(access, refresh == null ? "" : refresh); }
    }

    /** Do not let a late login response replace a session established elsewhere. */
    public static synchronized String saveSessionIfUnchanged(String expected, String access, String refresh) {
        if (sessionStore == null) throw new IllegalStateException("Application session is not initialized");
        synchronized (sessionStore) {
            if (!java.util.Objects.equals(expected, loginSessionId())) return null;
            sessionStore.startSession(access, refresh == null ? "" : refresh);
            return sessionStore.sessionId();
        }
    }

    /** Recovery actions must never sign out a session established by another screen. */
    public static synchronized boolean clearSessionIfUnchanged(String expected) {
        if (sessionStore == null) return false;
        synchronized (sessionStore) {
            if (!java.util.Objects.equals(expected, loginSessionId())) return false;
            sessionStore.clear();
            return true;
        }
    }

    public static void clearSession() {
        if (sessionStore != null) synchronized (sessionStore) { sessionStore.clear(); }
    }

    /** Preserve the existing-token login shortcut, including legacy credentials without an identity. */
    public static synchronized String loginSessionId() {
        if (sessionStore == null) return null;
        synchronized (sessionStore) {
            String access = sessionStore.accessToken();
            if (access == null || access.trim().isEmpty()) return null;
            if (sessionStore.sessionId() == null) sessionStore.save(access, sessionStore.refreshToken() == null ? "" : sessionStore.refreshToken());
            return sessionStore.sessionId();
        }
    }

    /** Login identity is stable across access-token rotation, and absent after logout. */
    public static synchronized String currentSessionId() {
        if (sessionStore == null) return null;
        synchronized (sessionStore) {
            String token = sessionStore.accessToken();
            return token == null || token.trim().isEmpty() ? null : sessionStore.sessionId();
        }
    }

    public static synchronized Retrofit getClient() {
        if (retrofit == null) {
            okhttp3.OkHttpClient.Builder http = new okhttp3.OkHttpClient.Builder()
                    .addInterceptor(new ExplicitPaginationInterceptor());
            if (sessionStore != null) {
                TokenRefreshClient refresh = new TokenRefreshClient(BuildConfig.API_BASE_URL);
                http.addInterceptor(new SessionHeaderInterceptor(sessionStore, BuildConfig.API_BASE_URL));
                http.authenticator(new SessionAuthenticator(sessionStore, refresh::refresh));
            }
            retrofit = new Retrofit.Builder()
                    .baseUrl(BuildConfig.API_BASE_URL)
                    .client(http.build())
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return retrofit;
    }


    public static synchronized ApiService getApiService() {
        if (apiService == null) {
            apiService = getClient().create(ApiService.class);
        }
        return apiService;
    }
}
