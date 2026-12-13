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

    public static void clearSession() {
        if (sessionStore != null) synchronized (sessionStore) { sessionStore.clear(); }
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
