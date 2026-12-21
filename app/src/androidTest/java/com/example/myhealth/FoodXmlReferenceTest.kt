package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in visual reference against an archived pre-Compose debug APK; no repository or API access. */
class FoodXmlReferenceTest {
    @Test fun captureOriginalXml() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("legacyXmlReference") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val old = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if (args.getString("catalogDark") == "true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            for ((screen, layout) in listOf("portion" to "add_dish_diary", "product" to "new_custom_dish", "diary" to "fragment_diary")) {
                ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                    lateinit var root: View
                    scenario.onActivity { activity ->
                        activity.supportActionBar?.hide()
                        fun id(name: String, type: String = "id") = activity.resources.getIdentifier(name, type, activity.packageName)
                        val resource = id(layout, "layout")
                        assertTrue("Reference APK must still contain $layout", resource != 0)
                        root = activity.layoutInflater.inflate(resource, null)
                        fun text(name: String, value: String) { root.findViewById<TextView>(id(name)).text = value }
                        fun gone(name: String) { val value = id(name); if (value != 0) root.findViewById<View>(value)?.visibility = View.GONE }
                        when (screen) {
                            "portion" -> {
                                text("nameDish", "Продукт с длинным названием и подробным уточнением состава")
                                text("foodDiaryDate", "Запись за 18.12.2026")
                                for ((name, value) in listOf("caloriesValue" to "123 ккал", "proteinsValue" to "2.5 г", "fatsValue" to "1 г", "carbsValue" to "10.2 г", "editTextNumber" to "150", "portionTitle" to "Ваша порция — 150 г", "portionNutrition" to "185 ккал\nБелки: 3.8 г · Жиры: 1.5 г\nУглеводы: 15.4 г")) text(name, value)
                            }
                            "product" -> {
                                text("nameDish", "Название продукта")
                                text("brandSpinner", "Бренд с длинным названием для проверки переноса текста")
                                text("categorySpinner", "Категория с длинным названием для проверки переноса текста")
                                for (name in listOf("caloriesInput", "proteinsInput", "fatsInput", "carbsInput")) text(name, "12")
                                for (name in listOf("optionsProgress", "optionsStatus", "retryOptions")) gone(name)
                            }
                            "diary" -> {
                                text("diaryDate", "20.12.2026"); root.findViewById<View>(id("diaryToday")).isEnabled = false
                                gone("tvDescriptionMorning")
                                val rows = root.findViewById<LinearLayout>(id("mealEntriesMorning"))
                                for (i in 1..40) {
                                    val row = activity.layoutInflater.inflate(id("item_food_intake", "layout"), rows, false)
                                    row.findViewById<TextView>(id("foodIntakeLabel")).text = "Продукт $i с длинным названием и подробным уточнением состава · 150 г"
                                    rows.addView(row)
                                }
                            }
                        }
                        activity.setContentView(root)
                    }
                    instrumentation.waitForIdleSync()
                    val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                    val copied = CompletableFuture<Int>()
                    scenario.onActivity { activity ->
                        val offset = IntArray(2)
                        root.getLocationInWindow(offset)
                        PixelCopy.request(activity.window, Rect(offset[0], offset[1], offset[0] + root.width, offset[1] + root.height),
                            bitmap, { copied.complete(it) }, Handler(Looper.getMainLooper()))
                    }
                    assertEquals(PixelCopy.SUCCESS, copied.get(10, TimeUnit.SECONDS).toInt())
                    val dir = File(instrumentation.targetContext.cacheDir, "food-xml-reference").apply { mkdirs() }
                    File(dir, "$screen-${args.getString("catalogCase") ?: "default"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(old) } }
    }
}
