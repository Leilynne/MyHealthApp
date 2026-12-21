package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.navigation.Navigation
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.LegacyMainShellActivity
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MainShellLayoutTest : MainNavigationFixture() {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val args = InstrumentationRegistry.getArguments()
        val native = args.getString("mainXml") == "true"
        val label = args.getString("catalogCase") ?: "default"
        val previous = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(
            if(args.getString("catalogDark")=="true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            val activityClass = if (native) LegacyMainShellActivity::class.java else MainActivity::class.java
            ActivityScenario.launch(activityClass).use { scenario ->
                if (!native) {
                    compose.onNodeWithTag(MainShellTags.TOOLBAR).assertIsDisplayed()
                    for (section in MainSection.entries) MainShellActions.select(compose,section.id)
                    MainShellActions.select(compose,R.id.navigation_heart)
                    if (compose.onAllNodesWithTag(MainShellTags.BOTTOM).fetchSemanticsNodes().isNotEmpty()) MainShellActions.contentAboveBar(compose)
                    if (compose.onAllNodesWithTag(MainShellTags.SECTIONS).fetchSemanticsNodes().isNotEmpty()) {
                        compose.onNodeWithTag(MainShellTags.SECTIONS).performClick()
                        // Back dismisses the popup without changing the active graph.
                        androidx.test.espresso.Espresso.pressBack()
                        compose.onNodeWithTag(MainShellTags.menu(R.id.navigation_heart)).assertDoesNotExist()
                    }
                    val toolbar = compose.onNodeWithTag(MainShellTags.TOOLBAR).fetchSemanticsNode().boundsInWindow
                    scenario.onActivity { a ->
                        val view = a.findViewById<android.view.View>(R.id.nav_host_fragment_activity_main)
                        val position = IntArray(2);view.getLocationInWindow(position)
                        assertTrue("Content must begin below the toolbar", position[1] >= toolbar.bottom - 1)
                        assertEquals(R.id.heart_overview,Navigation.findNavController(a,R.id.nav_host_fragment_activity_main).currentDestination?.id)
                    }
                    // Match the original reference's resting state, without the last tap/focus layer.
                    scenario.recreate()
                    compose.onNodeWithTag(MainShellTags.TOOLBAR).assertIsDisplayed()
                    compose.mainClock.advanceTimeBy(1_000)
                    compose.waitForIdle()
                    // Let hardware ripple release animations settle before the PixelCopy reference.
                    android.os.SystemClock.sleep(300)
                }
                instrumentation.waitForIdleSync()
                lateinit var bitmap: Bitmap
                val ready = CompletableFuture<Int>()
                scenario.onActivity { a ->
                    val root = a.window.decorView
                    bitmap = Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                    PixelCopy.request(a.window, Rect(0,0,root.width,root.height),bitmap,
                        { ready.complete(it) },Handler(Looper.getMainLooper()))
                }
                assertEquals(PixelCopy.SUCCESS,ready.get(10,TimeUnit.SECONDS).toInt())
                val directory = File(context.cacheDir,"compose-main-shell-review").apply { mkdirs() }
                File(directory,"$label.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
                bitmap.recycle()
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(previous) } }
    }
}
