package com.example.myhealth

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.navigation.Navigation
import androidx.navigation.NavController
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import com.example.myhealth.ui.activity.*
import com.example.myhealth.ui.heart.HeartTags
import com.example.myhealth.ui.notification.ProfileActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MainNavigationTest : MainNavigationFixture() {
    @get:Rule val compose = createEmptyComposeRule()
    private fun nav(activity: MainActivity) = Navigation.findNavController(activity, R.id.nav_host_fragment_activity_main)
    private fun current(s: ActivityScenario<MainActivity>, id: Int) {
        compose.waitForIdle()
        s.onActivity { assertEquals(id, nav(it).currentDestination?.id) }
    }
    private fun select(id: Int) = MainShellActions.select(compose, id)
    private fun click(tag: String) {
        val node = compose.onNodeWithTag(tag)
        try { node.performScrollTo() } catch (_: AssertionError) { /* Fixed headers have no scroll parent. */ }
        node.assertIsDisplayed().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.waitForIdle()
    }
    private fun back(s: ActivityScenario<MainActivity>) { s.onActivity { it.onBackPressedDispatcher.onBackPressed() }; compose.waitForIdle() }
    private fun up() { compose.onNodeWithTag(MainShellTags.UP).performClick(); compose.waitForIdle() }
    private fun ready(tag: String) { compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty() } }

    @Test fun allFourTabsAndNestedDiariesKeepTitlesAndUp() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            current(s, R.id.heart_overview)
            compose.onNodeWithTag(MainShellTags.UP).assertDoesNotExist()
            for (section in MainSection.entries) { select(section.id); MainShellActions.selected(compose, section.id) }
            select(R.id.navigation_heart); ready(HeartTags.DIARY); click(HeartTags.DIARY)
            current(s, R.id.fragment_heart_diary)
            MainShellActions.title(compose, context.getString(R.string.heart_diary_title))
            up(); current(s, R.id.heart_overview)
            select(R.id.navigation_activity)
            for ((tag,id,title) in listOf(Triple(ActivityOverviewTags.WEIGHT_DIARY,R.id.fragment_weight_diary,R.string.weight_diary_title),
                Triple(ActivityOverviewTags.ACTIVITY_DIARY,R.id.fragment_activity_diary,R.string.activity_diary_title))) {
                ready(tag); click(tag); current(s,id)
                s.onActivity { assertNotNull(nav(it).currentBackStackEntry?.arguments?.getBundle("diary_range")) }
                MainShellActions.title(compose,context.getString(title)); up(); current(s,R.id.activity_overview)
            }
        }
    }
    @Test fun exerciseArgumentsDraftAndTabStacksSurviveRecreationAndBack() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            select(R.id.navigation_activity); ready(ActivityOverviewTags.ADD_EXERCISE); click(ActivityOverviewTags.ADD_EXERCISE)
            current(s,R.id.addExerciseDiaryFragment)
            compose.onNodeWithTag(ExerciseCatalogTags.SEARCH).performTextReplacement("Fixture")
            ready(ExerciseCatalogTags.item(42)); click(ExerciseCatalogTags.item(42))
            current(s,R.id.exerciseDetailFragment)
            s.onActivity { assertEquals(42,nav(it).currentBackStackEntry?.arguments?.getInt("exerciseId")) }
            select(R.id.navigation_diary); current(s,R.id.navigation_diary)
            select(R.id.navigation_activity); current(s,R.id.exerciseDetailFragment)
            s.recreate(); current(s,R.id.exerciseDetailFragment)
            s.onActivity { assertEquals(42,nav(it).currentBackStackEntry?.arguments?.getInt("exerciseId")) }
            back(s); current(s,R.id.addExerciseDiaryFragment)
            compose.onNodeWithTag(ExerciseCatalogTags.SEARCH).assertTextContains("Fixture")
            up(); current(s,R.id.activity_overview)
        }
    }
    @Test fun customExerciseActionOpensCreatedIdOnlyOnceAndBackKeepsStack() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            select(R.id.navigation_activity); ready(ActivityOverviewTags.ADD_EXERCISE); click(ActivityOverviewTags.ADD_EXERCISE)
            click(ExerciseCatalogTags.CREATE); current(s,R.id.newCustomExerciseFragment)
            for ((field,value) in listOf(NewExerciseViewModel.Field.NAME to "Created", NewExerciseViewModel.Field.DESCRIPTION to "Details", NewExerciseViewModel.Field.KCAL to "100")) {
                compose.onNodeWithTag(NewExerciseTags.field(field)).performScrollTo().performTextReplacement(value)
            }
            compose.onNodeWithTag(NewExerciseTags.field(NewExerciseViewModel.Field.KCAL)).performImeAction()
            click(NewExerciseTags.SAVE)
            compose.waitUntil(10_000) { compose.onAllNodesWithTag(ExerciseDetailTags.NAME).fetchSemanticsNodes().isNotEmpty() }
            current(s,R.id.exerciseDetailFragment)
            s.onActivity { assertEquals(44,nav(it).currentBackStackEntry?.arguments?.getInt("exerciseId")) }
            s.recreate(); current(s,R.id.exerciseDetailFragment)
            assertEquals(1,requests.count { it.method=="POST" && it.url.encodedPath=="/api/exercise" })
            back(s); current(s,R.id.newCustomExerciseFragment)
            back(s); current(s,R.id.addExerciseDiaryFragment)
        }
    }
    @Test fun reminderIntentDoesNotOverrideRestoredTabAndBackReturnsToHeart() {
        ActivityScenario.launch<MainActivity>(Intent(context,MainActivity::class.java).putExtra("open_screen","notification")).use { s ->
            current(s,R.id.navigation_notification)
            select(R.id.navigation_activity)
            s.recreate(); current(s,R.id.activity_overview)
            back(s); current(s,R.id.heart_overview)
            compose.onNodeWithTag(MainShellTags.UP).assertDoesNotExist()
        }
    }
    @Test fun rootBackReachesActivityAndProfileStaysSeparate() {
        var opened = 0
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? =
                if(intent.component?.className==ProfileActivity::class.java.name) { opened++; Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null) } else null
        }
        instrumentation.addMonitor(monitor)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { s ->
                MainShellActions.profile(compose)
                assertEquals(1,opened)
                current(s,R.id.heart_overview)
                s.onActivity { assertNull(nav(it).previousBackStackEntry) }
                Espresso.pressBackUnconditionally()
                instrumentation.waitForIdleSync()
                assertNotEquals(androidx.lifecycle.Lifecycle.State.RESUMED,s.state)
            }
        } finally { instrumentation.removeMonitor(monitor) }
    }
    @Test fun graphActionsAndInvalidSectionKeepOriginalContracts() {
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            s.onActivity {
                assertFalse(it.selectSection(-1))
                nav(it).navigate(R.id.action_navigation_heart_to_navigation_diary)
            }; current(s,R.id.navigation_diary)
            s.onActivity { nav(it).navigate(R.id.action_navigation_diary_to_navigation_activity) };current(s,R.id.activity_overview)
            s.onActivity { nav(it).navigate(R.id.action_navigation_activity_to_navigation_notification) };current(s,R.id.navigation_notification)
            back(s);current(s,R.id.activity_overview)
        }
    }
}
