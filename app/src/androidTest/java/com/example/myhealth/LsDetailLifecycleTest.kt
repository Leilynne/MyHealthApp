package com.example.myhealth

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.ui.notification.LsDetailActivity
import com.example.myhealth.ui.notification.LsDetailTags as D
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LsDetailLifecycleTest {
    @get:Rule val compose=createEmptyComposeRule()
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun readonlyLongDescriptionAndScrollSurviveRecreationWithoutSaveControls() {
        val text=(1..40).joinToString("\n"){"Строка $it. Подробное описание лекарства."}
        val intent=Intent(context,LsDetailActivity::class.java).putExtra("medicine_name","Лекарство").putExtra("medicine_description",text)
        ActivityScenario.launch<LsDetailActivity>(intent).use{s->
            assertEquals("Лекарство",FoodComposeActions.text(compose,D.NAME));assertEquals(text,FoodComposeActions.text(compose,D.DESCRIPTION))
            compose.onNodeWithTag(D.DESCRIPTION).assert(hasSetTextAction().not())
            compose.onNodeWithText(context.getString(R.string.save)).assertDoesNotExist()
            compose.onNodeWithTag(D.CONTENT).performSemanticsAction(SemanticsActions.ScrollBy){it(0f,300f)};compose.waitForIdle()
            val y=compose.onNodeWithTag(D.NAME).fetchSemanticsNode().positionInRoot.y
            s.recreate();compose.waitForIdle()
            assertEquals(text,FoodComposeActions.text(compose,D.DESCRIPTION))
            assertEquals(y,compose.onNodeWithTag(D.NAME).fetchSemanticsNode().positionInRoot.y,2f)
        }
    }
    @Test fun nullableExtrasKeepOriginalHintAndEmptyReadonlyDescription() {
        ActivityScenario.launch<LsDetailActivity>(Intent(context,LsDetailActivity::class.java)).use{
            compose.onNodeWithTag(D.NAME).assertTextContains(context.getString(R.string.naming))
            assertEquals("",FoodComposeActions.text(compose,D.DESCRIPTION))
            compose.onNodeWithTag(D.DESCRIPTION).assert(hasSetTextAction().not())
            compose.onNodeWithText(context.getString(R.string.save)).assertDoesNotExist()
        }
    }
}
