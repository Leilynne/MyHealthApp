package com.example.myhealth

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoginSessionTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("MyHealthPrefs", Context.MODE_PRIVATE)
    private lateinit var original: Map<String, *>
    @Before fun setup() { original = prefs.all; prefs.edit().remove("auth_token").remove("refresh_token").remove("health_session_id").commit() }
    @After fun cleanup() {
        prefs.edit().clear().apply { original.forEach { (key, value) -> when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Boolean -> putBoolean(key, value)
            is Float -> putFloat(key, value)
        } } }.commit()
    }
    @Test fun newLoginCreatesIdentityAndStaleCommitCannotReplaceIt() {
        val first = ApiClient.saveSessionIfUnchanged(null, "access-A", "refresh-A")!!
        assertNull(ApiClient.saveSessionIfUnchanged(null, "access-late", "refresh-late"))
        assertEquals("access-A", prefs.getString("auth_token", null))
        val second = ApiClient.saveSessionIfUnchanged(first, "access-B", "refresh-B")!!
        assertNotEquals(first, second); assertEquals(second, ApiClient.currentSessionId())
    }
    @Test fun concurrentLoginCommitsCannotMixCredentialsOrReplaceWinner() {
        val pool = Executors.newFixedThreadPool(2); val gate = CountDownLatch(1)
        try {
            val futures = (1..2).map { number -> pool.submit(Callable { check(gate.await(5, TimeUnit.SECONDS)); number to ApiClient.saveSessionIfUnchanged(null, "access-$number", "refresh-$number") }) }
            gate.countDown(); val results = futures.map { it.get(10, TimeUnit.SECONDS) }
            val winner = results.single { it.second != null }
            assertEquals("access-${winner.first}", prefs.getString("auth_token", null)); assertEquals("refresh-${winner.first}", prefs.getString("refresh_token", null))
            assertEquals(winner.second, ApiClient.currentSessionId())
        } finally { gate.countDown(); pool.shutdownNow() }
    }
    @Test fun conditionalClearCannotSignOutAnotherOwner() {
        val first = ApiClient.saveSessionIfUnchanged(null, "access-A", "refresh-A")!!
        val second = ApiClient.saveSessionIfUnchanged(first, "access-B", "refresh-B")!!
        assertFalse(ApiClient.clearSessionIfUnchanged(first))
        assertEquals("access-B", prefs.getString("auth_token", null))
        assertTrue(ApiClient.clearSessionIfUnchanged(second))
        assertNull(prefs.getString("auth_token", null)); assertNull(prefs.getString("refresh_token", null))
        assertNull(ApiClient.currentSessionId())
    }
    @Test fun legacyAccessOnlySessionGetsStableIdentityWithoutChangingTokens() {
        prefs.edit().putString("auth_token", "legacy-access").commit()
        val identity = ApiClient.loginSessionId()!!
        assertEquals(identity, ApiClient.loginSessionId()); assertEquals("legacy-access", prefs.getString("auth_token", null))
        assertNull(ApiClient.saveSessionIfUnchanged(null, "late-access", "late-refresh"))
        assertEquals(identity, ApiClient.currentSessionId())
    }
}
