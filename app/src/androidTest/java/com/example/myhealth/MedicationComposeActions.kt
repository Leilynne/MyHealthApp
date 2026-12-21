package com.example.myhealth

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import com.example.myhealth.ui.notification.*
import com.example.myhealth.ui.notification.MedicationScheduleViewModel.Key

/** Real UI semantics, called from the test thread unless a captured action is explicitly invoked. */
object MedicationComposeActions {
    @JvmStatic fun tag(id: Int): String = when(id) {
        R.id.etSearchLs -> MedicineCatalogTags.SEARCH
        R.id.pageNext -> MedicineCatalogTags.NEXT
        R.id.pagePrevious -> MedicineCatalogTags.PREVIOUS
        R.id.pageRetry -> MedicineCatalogTags.RETRY
        R.id.pageStatus -> MedicineCatalogTags.STATUS
        R.id.nameLs -> MedicationTags.ENTRY_NAME
        R.id.viewDiscriptionLs -> MedicationTags.DESCRIPTION
        R.id.saveLs -> MedicationTags.SAVE
        R.id.medicationSaveStatus -> MedicationTags.SAVE_STATUS
        R.id.medicationSaveProgress -> MedicationTags.SAVE_PROGRESS
        R.id.retryMedicines -> MedicationTags.RETRY
        R.id.medicineStatus -> MedicationTags.STATUS
        R.id.reminderStatus -> MedicationTags.REMINDER_STATUS
        R.id.reminderSettings -> MedicationTags.SETTINGS
        else -> error("Unknown medicine control $id")
    }
    @JvmStatic fun slot(card: Int) = when(card) {R.id.morningCard -> MedicationTimeSlot.MORNING;R.id.lunchCard -> MedicationTimeSlot.NOON;R.id.dinnerCard -> MedicationTimeSlot.EVENING;else -> error("Unknown slot $card")}
    @JvmStatic fun slotTag(card: Int, id: Int): String {val slot=slot(card);return when(id) {
        R.id.addMedicine -> MedicationTags.add(slot);R.id.reminderTime -> MedicationTags.time(slot);R.id.clearReminder -> MedicationTags.clear(slot);else -> error("Unknown slot control $id")}}
    @JvmStatic fun clickTag(rule: ComposeTestRule, tag: String) {rule.onNodeWithTag(tag).scrollIfNeeded().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick){it()}}
    @JvmStatic fun click(rule: ComposeTestRule, id: Int) = clickTag(rule,tag(id))
    @JvmStatic fun slotClick(rule: ComposeTestRule, card: Int, id: Int) = clickTag(rule,slotTag(card,id))
    @JvmStatic fun text(rule: ComposeTestRule, id: Int) = FoodComposeActions.text(rule,tag(id))
    @JvmStatic fun slotText(rule: ComposeTestRule, card: Int, id: Int) = FoodComposeActions.text(rule,slotTag(card,id))
    @JvmStatic fun enabled(rule: ComposeTestRule, id: Int) = FoodComposeActions.enabled(rule,tag(id))
    @JvmStatic fun slotEnabled(rule: ComposeTestRule, card: Int, id: Int) = FoodComposeActions.enabled(rule,slotTag(card,id))
    @JvmStatic fun exists(rule: ComposeTestRule, id: Int) = FoodComposeActions.exists(rule,tag(id))
    @JvmStatic fun input(rule: ComposeTestRule, value: String) {rule.onNodeWithTag(MedicineCatalogTags.SEARCH).scrollIfNeeded().performTextReplacement(value)}
    @JvmStatic fun select(rule: ComposeTestRule, id: Int) {
        rule.onNodeWithTag(MedicineCatalogTags.LIST).performScrollToNode(hasTestTag(MedicineCatalogTags.medicine(id)))
        clickTag(rule,MedicineCatalogTags.medicine(id))
    }
    fun action(rule: ComposeTestRule, tag: String): () -> Boolean = rule.onNodeWithTag(tag).scrollIfNeeded().fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
    fun rowAction(rule: ComposeTestRule, id: Int) = action(rule,MedicineCatalogTags.medicine(id))
    fun setQueryAction(rule: ComposeTestRule) = rule.onNodeWithTag(MedicineCatalogTags.SEARCH).fetchSemanticsNode().config[SemanticsActions.SetText].action!!
    private fun rows(rule: ComposeTestRule, card: Int) = rule.onAllNodes(SemanticsMatcher("medicine row") {
        it.config.getOrElse(SemanticsProperties.TestTag){""}.startsWith("medicineRow_")
    } and hasAnyAncestor(hasTestTag(MedicationTags.card(slot(card))))).fetchSemanticsNodes()
    @JvmStatic fun rowCount(rule: ComposeTestRule, card: Int) = rows(rule,card).size
    @JvmStatic fun rowTag(rule: ComposeTestRule, card: Int, index: Int) = rows(rule,card)[index].config[SemanticsProperties.TestTag].removePrefix("medicineRow_")
    @JvmStatic fun rowClick(rule: ComposeTestRule, card: Int, index: Int, details: Boolean) = clickTag(rule,(if(details)"medicineDetails_" else "medicineDelete_")+rowTag(rule,card,index))
    @JvmStatic fun deleteEnabled(rule: ComposeTestRule, card: Int, index: Int) = FoodComposeActions.enabled(rule,"medicineDelete_"+rowTag(rule,card,index))
    @JvmStatic fun legacy(rule: ComposeTestRule, card: Int, index: Int) = rule.onAllNodesWithTag("medicineLegacy_"+rowTag(rule,card,index),useUnmergedTree=true).fetchSemanticsNodes().isNotEmpty()
    @JvmStatic fun centeredReminder(rule: ComposeTestRule, card: Int) {
        val time=rule.onNodeWithTag(slotTag(card,R.id.reminderTime)).scrollIfNeeded().fetchSemanticsNode().boundsInRoot
        val clear=rule.onNodeWithTag(slotTag(card,R.id.clearReminder)).fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertEquals(time.center.y,clear.center.y,1f)
    }
    /** Native dialogs are unchanged; avoid injecting a tap while their window is animating. */
    @JvmStatic fun confirm(scenario: androidx.test.core.app.ActivityScenario<*>) {
        scenario.onActivity { activity ->
            fun find(fragments: List<androidx.fragment.app.Fragment>): NotificationFragment? = fragments.firstNotNullOfOrNull {
                if(it is NotificationFragment) it else find(it.childFragmentManager.fragments)
            }
            val fragment=find((activity as androidx.appcompat.app.AppCompatActivity).supportFragmentManager.fragments)!!
            val dialogs=fragment.javaClass.getDeclaredField("dialogs").apply {isAccessible=true}.get(fragment) as List<*>
            val dialog=dialogs.filterIsInstance<androidx.appcompat.app.AlertDialog>().last {it.isShowing}
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
    @JvmStatic fun top(rule: ComposeTestRule) {rule.onNodeWithTag(MedicationTags.SCHEDULE).performSemanticsAction(SemanticsActions.ScrollBy){it(0f,-1_000_000f)};rule.waitForIdle()}
    @JvmStatic fun readonly(rule: ComposeTestRule) {rule.onNodeWithTag(MedicationTags.DESCRIPTION).assert(hasSetTextAction().not())}
}
