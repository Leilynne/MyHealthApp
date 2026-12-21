package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.health.*
import com.example.myhealth.health.HealthConnectTags as H
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Pure presentation fixtures; original Views remain available as PixelCopy references. */
class HealthConnectLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val screen = args.getString("screen") ?: "health-connect"
        val privacy = screen == "health-privacy"
        val native = args.getString("healthXml") == "true"
        val label = args.getString("catalogCase") ?: "default"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(
            if (args.getString("catalogDark") == "true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                lateinit var root: View
                val clicked = mutableListOf<String>()
                scenario.onActivity { activity ->
                    activity.title = activity.getString(if (privacy) R.string.hc_privacy else R.string.hc_title)
                    activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
                    val state = HealthConnectUiState(
                        status = activity.getString(R.string.hc_ready, "21.12.2026, 12:34", 5),
                        backgroundStatus = activity.getString(R.string.hc_background_off),
                        heartUploadStatus = activity.getString(R.string.hc_upload_status, activity.getString(R.string.hc_upload_ready), 123),
                        activityUploadStatus = activity.getString(R.string.activity_upload_status, activity.getString(R.string.hc_upload_queued), 42),
                        refreshEnabled = true, disconnectEnabled = true, showBackground = true,
                        heartUploadEnabled = true, activityUploadEnabled = true)
                    if (native) {
                        root = if (privacy) ScrollView(activity).apply {
                            isFillViewport = true; fitsSystemWindows = true
                            addView(TextView(activity).apply {
                                text = activity.getString(R.string.hc_privacy_body)
                                setTextAppearance(R.style.Text_MyHealth_Body)
                                val p = (24 * resources.displayMetrics.density).toInt(); setPadding(p, p, p, p)
                            })
                        } else activity.layoutInflater.inflate(R.layout.activity_health_connect, null).apply {
                            findViewById<TextView>(R.id.healthStatus).text = state.status
                            findViewById<TextView>(R.id.healthBackgroundStatus).text = state.backgroundStatus
                            findViewById<TextView>(R.id.healthUploadStatus).text = state.heartUploadStatus
                            findViewById<TextView>(R.id.healthActivityUploadStatus).text = state.activityUploadStatus
                        }
                        activity.setContentView(root)
                    } else {
                        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                        activity.setContent { MyHealthComposeTheme {
                            if (privacy) HealthPrivacyScreen()
                            else HealthConnectScreen(state, { clicked += H.CONNECT }, { clicked += H.REFRESH },
                                { clicked += H.BACKGROUND }, { clicked += H.SETTINGS }, { clicked += H.PRIVACY },
                                { clicked += H.HEART }, { clicked += H.ACTIVITY }, { clicked += H.DISCONNECT })
                        } }
                        root = activity.findViewById(android.R.id.content)
                    }
                }
                if (!native) {
                    if (privacy) {
                        compose.onNodeWithTag(H.PRIVACY_BODY).assertTextEquals(instrumentation.targetContext.getString(R.string.hc_privacy_body))
                        compose.onNodeWithTag(H.PRIVACY_CONTENT).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
                        compose.onNodeWithTag(H.PRIVACY_CONTENT).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
                    } else {
                        val tags = listOf(H.CONNECT, H.REFRESH, H.BACKGROUND, H.HEART, H.ACTIVITY, H.SETTINGS, H.PRIVACY, H.DISCONNECT)
                        for (tag in tags) compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
                        compose.runOnIdle { assertEquals(tags, clicked) }
                        compose.onNodeWithTag(H.CONTENT).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -100_000f) }
                    }
                    compose.mainClock.advanceTimeBy(500); compose.waitForIdle()
                }
                instrumentation.waitForIdleSync()
                lateinit var bitmap: Bitmap
                val done = CompletableFuture<Int>()
                scenario.onActivity { activity ->
                    bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    val pos = IntArray(2); root.getLocationInWindow(pos)
                    PixelCopy.request(activity.window, Rect(pos[0], pos[1], pos[0] + root.width, pos[1] + root.height),
                        bitmap, { done.complete(it) }, Handler(Looper.getMainLooper()))
                }
                assertEquals(PixelCopy.SUCCESS, done.get(10, TimeUnit.SECONDS).toInt())
                val dir = File(instrumentation.targetContext.cacheDir, "compose-$screen-review").apply { mkdirs() }
                File(dir, "$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) } }
    }
}
