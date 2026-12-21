package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.runtime.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.activity.*
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.paging.PagingBar
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real window/font/theme checks and opt-in XML references, using identical fixture data and no API. */
class ExerciseLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val screen = args.getString("exerciseScreen") ?: "exercise-catalog"
        val xml = args.getString("exerciseXml") == "true"
        val originalMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if (args.getString("catalogDark") == "true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        val title = "Упражнение с длинным названием и подробным уточнением нагрузки"
        val description = "Описание упражнения: плавные движения и спокойный темп."
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                lateinit var root: View
                var clicked = false
                scenario.onActivity { activity ->
                    activity.supportActionBar?.hide()
                    if (xml) {
                        root = activity.layoutInflater.inflate(when (screen) {
                            "exercise-detail" -> R.layout.card_exercise
                            "exercise-new" -> R.layout.new_custom_exercise
                            else -> R.layout.add_excersise_diary
                        }, null)
                        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
                        when (screen) {
                            "exercise-detail" -> {
                                text(R.id.nameExercise, title); text(R.id.viewDiscription, description)
                                for ((id, max, value) in listOf(Triple(R.id.hoursPicker, 23, 1), Triple(R.id.minutesPicker, 59, 30))) {
                                    root.findViewById<NumberPicker>(id).apply { minValue = 0; maxValue = max; this.value = value; wrapSelectorWheel = false }
                                }
                                root.findViewById<TextView>(R.id.exerciseCalories).apply { visibility = View.VISIBLE; text = activity.getString(R.string.exercise_calories_preview, "181") }
                            }
                            "exercise-new" -> {
                                text(R.id.neeExercise, title); text(R.id.editTextTextMultiLine, description); text(R.id.editTextNumber2, "121")
                            }
                            else -> {
                                text(R.id.etSearchExercise, "Поиск")
                                val list = root.findViewById<RecyclerView>(R.id.rvExercises)
                                list.layoutManager = LinearLayoutManager(activity)
                                list.adapter = ExerciseAdapter(ArrayList((1..30).map { ExerciseItem().apply { id = it; name = "$title $it" } })) {}
                                PagingBar.below(list).render(1, 60, false, false)
                            }
                        }
                        // Keep the same inset-consuming parent used by the fragment lifecycle tests.
                        val host = activity.findViewById<android.widget.FrameLayout>(R.id.diaryTestContainer)
                        host.addView(root, android.view.ViewGroup.LayoutParams(-1, -1))
                        root = host
                    } else {
                        activity.setContent {
                            MyHealthComposeTheme {
                                when (screen) {
                                    "exercise-detail" -> ExerciseDetailScreen(ExerciseDetailViewModel.UiState(exerciseId = 42,
                                        exercise = ExerciseDetailSource.Exercise(42, title, description, 121), hours = 1, minutes = 30),
                                        remember { ExerciseDurationPickers() }, { _, _ -> }, {}, { clicked = true })
                                    "exercise-new" -> {
                                        var state by remember { mutableStateOf(NewExerciseViewModel.UiState(fields = mapOf(
                                            NewExerciseViewModel.Field.NAME to title, NewExerciseViewModel.Field.DESCRIPTION to description, NewExerciseViewModel.Field.KCAL to "121"))) }
                                        NewExerciseScreen(state, { field, value -> state = state.copy(fields = state.fields + (field to value)) }, { clicked = true })
                                    }
                                    else -> ExerciseCatalogScreen(ExerciseCatalogViewModel.UiState(query = "Поиск", total = 60, sessionId = "fixture",
                                        items = (1..30).map { ExerciseCatalogRepository.Item(it, "$title $it", description) }), {}, {}, { clicked = true }, {}, {}, {})
                                }
                            }
                        }
                        root = activity.findViewById(android.R.id.content)
                    }
                }
                instrumentation.waitForIdleSync()
                if (!xml) {
                    when (screen) {
                        "exercise-detail" -> {
                            compose.onNodeWithTag(ExerciseDetailTags.DESCRIPTION).performScrollTo().assertIsDisplayed()
                            compose.onNodeWithTag(ExerciseDetailTags.DURATION).assertExists()
                            compose.onNodeWithTag(ExerciseDetailTags.SAVE).performScrollTo().assertIsDisplayed().performClick()
                            assertTrue(compose.onNodeWithTag(ExerciseDetailTags.DURATION).fetchSemanticsNode().positionInRoot.y <
                                compose.onNodeWithTag(ExerciseDetailTags.SAVE).fetchSemanticsNode().positionInRoot.y)
                        }
                        "exercise-new" -> {
                            compose.onNodeWithTag(NewExerciseTags.field(NewExerciseViewModel.Field.KCAL)).performScrollTo().assertIsDisplayed()
                            compose.onNodeWithTag(NewExerciseTags.SAVE).performScrollTo().assertIsDisplayed().performClick()
                        }
                        else -> {
                            compose.onNodeWithTag(ExerciseCatalogTags.SEARCH).scrollIfNeeded().assertIsDisplayed()
                            compose.onNodeWithTag(ExerciseCatalogTags.CREATE).assertIsDisplayed()
                            val pinned = compose.onAllNodes(hasTestTag(ExerciseCatalogTags.NEXT) and !hasAnyAncestor(hasTestTag(ExerciseCatalogTags.LIST))).fetchSemanticsNodes().isNotEmpty()
                            if (!pinned) compose.onNodeWithTag(ExerciseCatalogTags.LIST).performScrollToNode(hasTestTag(ExerciseCatalogTags.NEXT))
                            compose.onNodeWithTag(ExerciseCatalogTags.NEXT).assertIsDisplayed().performClick()
                        }
                    }
                    compose.runOnIdle { assertTrue(clicked) }
                    val content = when (screen) { "exercise-detail" -> ExerciseDetailTags.CONTENT; "exercise-new" -> NewExerciseTags.CONTENT; else -> ExerciseCatalogTags.LIST }
                    if (screen == "exercise-catalog") compose.onNodeWithTag(content).performScrollToIndex(0)
                    else compose.onNodeWithTag(content).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -1_000_000f) }
                    compose.waitForIdle()
                }
                val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                val copied = CompletableFuture<Int>()
                scenario.onActivity { activity ->
                    val offset = IntArray(2); root.getLocationInWindow(offset)
                    PixelCopy.request(activity.window, Rect(offset[0], offset[1], offset[0] + root.width, offset[1] + root.height), bitmap,
                        { copied.complete(it) }, Handler(Looper.getMainLooper()))
                }
                assertEquals(PixelCopy.SUCCESS, copied.get(10, TimeUnit.SECONDS).toInt())
                val directory = File(instrumentation.targetContext.cacheDir, "compose-$screen-review").apply { mkdirs() }
                File(directory, "${if (xml) "xml-" else ""}${args.getString("catalogCase") ?: "default"}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
        } finally { instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(originalMode) } }
    }
}
