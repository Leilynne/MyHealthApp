package com.example.myhealth

import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Before

/** Shared isolated HTTP/session fixture for the real main shell and its original reference. */
open class MainNavigationFixture {
    protected val instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val context get() = instrumentation.targetContext
    private lateinit var prefs: SharedPreferences
    private lateinit var original: Map<String, *>
    private var originalApi: Any? = null
    private val apiField = ApiClient::class.java.getDeclaredField("apiService").apply { isAccessible = true }
    private lateinit var client: OkHttpClient
    protected val requests = CopyOnWriteArrayList<Request>()
    @Before fun fixture() {
        prefs = context.getSharedPreferences("MyHealthPrefs", 0); original = prefs.all
        prefs.edit().putString("auth_token", "fixture-main").putString("health_session_id", "main-A").commit()
        originalApi = apiField.get(null)
        client = OkHttpClient.Builder().addInterceptor {
            val r = it.request(); requests += r
            val json = when {
                r.url.encodedPath == "/api/user/current" -> """{"name":"Main fixture","email":"fixture@example.com","height":180,"targetWeight":72.5,"dateOfBirth":"2000-02-29"}"""
                r.url.encodedPath == "/api/exercise" && r.method == "POST" -> """{"id":44,"name":"Created","description":"Details","kcalPerHour":100}"""
                r.url.encodedPath.matches(Regex("/api/exercise/\\d+")) -> """{"id":${r.url.pathSegments.last()},"name":"Exercise ${r.url.pathSegments.last()}","description":"Details","kcalPerHour":100}"""
                r.url.encodedPath == "/api/exercise" -> """{"totalItems":1,"member":[{"id":42,"name":"Fixture exercise","description":"Details","kcalPerHour":100}]}"""
                else -> """{"totalItems":0,"member":[]}"""
            }
            Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(200).message("fixture").body(json.toResponseBody()).build()
        }.build()
        apiField.set(null, Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
    }
    @After fun restoreFixture() {
        apiField.set(null, originalApi)
        prefs.edit().clear().apply { original.forEach { (k, v) -> when(v) {
            is String -> putString(k,v); is Int -> putInt(k,v); is Boolean -> putBoolean(k,v)
            is Long -> putLong(k,v); is Float -> putFloat(k,v)
            is Set<*> -> @Suppress("UNCHECKED_CAST") putStringSet(k,v as Set<String>)
        } } }.commit()
        client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll()
    }
}
