package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.TextView
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.notification.*
import com.example.myhealth.ui.paging.PagingBar
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Pure fixtures: comparison with original XML and no persisted medicines or reminder writes. */
class MedicationLayoutTest {
    @get:Rule val compose=createEmptyComposeRule()
    private val name="Лекарство с длинным названием и уточнением назначения"
    private val description="Подробное описание лекарства.\nИнструкция по применению и дополнительные сведения, которые должны оставаться доступными при увеличенном шрифте и в небольшом окне."
    private fun catalog()=MedicineCatalogViewModel.UiState(sessionId="fixture",query="Лекарство",total=60,items=(1..30).map{MedicineCatalogRepository.Item(it,"$it. $name",description)})
    private fun schedule()=MedicationScheduleViewModel.UiState("fixture",loaded=true,rows=listOf(
        MedicationScheduleViewModel.Row(MedicationScheduleViewModel.Key(id=1),MedicationTimeSlot.MORNING,name,description),
        MedicationScheduleViewModel.Row(MedicationScheduleViewModel.Key(legacySlot=MedicationTimeSlot.MORNING),MedicationTimeSlot.MORNING,"Старое лекарство",description),
        MedicationScheduleViewModel.Row(MedicationScheduleViewModel.Key(id=2),MedicationTimeSlot.EVENING,"Вечернее лекарство",null)))
    private val reminder=MedicationReminderUi(mapOf(MedicationTimeSlot.MORNING to "08:15",MedicationTimeSlot.NOON to "12:30"))
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        val screen=args.getString("screen") ?: "medicine-schedule"
        val xml=args.getString("medicineXml")=="true"
        val label=args.getString("catalogCase") ?: "default"
        val old=AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync {AppCompatDelegate.setDefaultNightMode(if(args.getString("catalogDark")=="true")AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)}
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use {scenario->
                lateinit var root:View
                var selected=false;var next=false;var saved=false;var time=false;var clear=false;var added=false;var details=false;var deleted=false
                lateinit var reset:()->Unit
                scenario.onActivity {activity->
                    if(screen=="medicine-schedule") activity.supportActionBar?.hide()
                    else activity.title=activity.packageManager.getActivityInfo(android.content.ComponentName(activity,if(screen=="medicine-catalog")AddLsListActivity::class.java else AddLsDiaryActivity::class.java),0).loadLabel(activity.packageManager)
                    if(xml) {
                        root=activity.layoutInflater.inflate(when(screen){"medicine-catalog"->R.layout.add_ls_diary;"medicine-entry"->R.layout.card_ls;else->R.layout.fragment_notification},null)
                        fun text(parent:View,id:Int,value:String){parent.findViewById<TextView>(id).text=value}
                        when(screen) {
                            "medicine-entry"->{text(root,R.id.nameLs,name);text(root,R.id.viewDiscriptionLs,description)}
                            "medicine-catalog"->{
                                text(root,R.id.etSearchLs,catalog().query)
                                val list=root.findViewById<RecyclerView>(R.id.rvLs);list.layoutManager=LinearLayoutManager(activity)
                                list.adapter=object:RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                                    override fun getItemCount()=30
                                    override fun onCreateViewHolder(parent:android.view.ViewGroup,type:Int)=object:RecyclerView.ViewHolder(activity.layoutInflater.inflate(R.layout.item_ls,parent,false)){}
                                    override fun onBindViewHolder(holder:RecyclerView.ViewHolder,position:Int){text(holder.itemView,R.id.tvItemNameLs,"${position+1}. $name")}
                                };PagingBar.below(list).render(1,60,false,false)
                            }
                            else->{
                                root.findViewById<View>(R.id.medicineProgress).visibility=View.GONE
                                for((index,slot) in MedicationTimeSlot.values().withIndex()) {
                                    val card=root.findViewById<View>(listOf(R.id.morningCard,R.id.lunchCard,R.id.dinnerCard)[index])
                                    text(card,R.id.slotTitle,activity.getString(slot.title));card.findViewById<ImageView>(R.id.slotIcon).setImageResource(slot.icon)
                                    val rows=schedule().rows.filter{it.slot==slot}
                                    card.findViewById<View>(R.id.emptyMedicines).visibility=if(rows.isEmpty())View.VISIBLE else View.GONE
                                    val container=card.findViewById<android.widget.LinearLayout>(R.id.medicineEntries)
                                    rows.forEach{row->val view=activity.layoutInflater.inflate(R.layout.item_medication_schedule,container,false)
                                        text(view,R.id.medicineName,row.name);view.findViewById<View>(R.id.legacyMedicineNote).visibility=if(row.key.legacySlot!=null)View.VISIBLE else View.GONE;container.addView(view)}
                                    val t=reminder.times[slot]
                                    text(card,R.id.reminderTime,if(t==null)activity.getString(R.string.medication_set_time) else activity.getString(R.string.medication_time,t))
                                    card.findViewById<View>(R.id.clearReminder).visibility=if(t==null)View.GONE else View.VISIBLE
                                }
                            }
                        }
                        activity.setContentView(root)
                    } else {
                        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window,false)
                        activity.setContent {MyHealthComposeTheme {
                            when(screen) {
                                "medicine-catalog"->{var state by remember{mutableStateOf(catalog())};reset={state=catalog()}
                                    MedicineCatalogScreen(state,{state=state.copy(query=it)},{},{next=true},{},{selected=true})}
                                "medicine-entry"->{reset={};MedicationEntryScreen(MedicationEntryViewModel.UiState(entry=MedicationEntryViewModel.Entry(12,name,description,"morning"))){saved=true}}
                                else->{reset={};MedicationScheduleScreen(schedule(),reminder,{}, {},{added=true},{time=true},{clear=true},{details=true},{deleted=true})}
                            }
                        }}
                        root=activity.findViewById(android.R.id.content)
                    }
                }
                if(!xml) {
                    when(screen) {
                        "medicine-catalog"->{
                            compose.onNodeWithTag(MedicineCatalogTags.SEARCH).scrollIfNeeded().assertIsDisplayed()
                            compose.onNodeWithTag(MedicineCatalogTags.LIST).performScrollToNode(hasTestTag(MedicineCatalogTags.medicine(30)))
                            MedicationComposeActions.clickTag(compose,MedicineCatalogTags.medicine(30));MedicationComposeActions.click(compose,R.id.pageNext)
                            compose.runOnIdle {assertTrue(selected&&next);reset()}
                            compose.onNodeWithTag(MedicineCatalogTags.LIST).performScrollToIndex(0)
                        }
                        "medicine-entry"->{
                            MedicationComposeActions.readonly(compose)
                            compose.onNodeWithTag(MedicationTags.DESCRIPTION).performScrollTo().assertIsDisplayed()
                            MedicationComposeActions.click(compose,R.id.saveLs);compose.runOnIdle{assertTrue(saved)}
                            compose.onNodeWithTag("medicationEntry").performSemanticsAction(SemanticsActions.ScrollBy){it(0f,-1_000_000f)}
                        }
                        else->{
                            for(slot in MedicationTimeSlot.values()) {
                                MedicationComposeActions.clickTag(compose,MedicationTags.add(slot));MedicationComposeActions.clickTag(compose,MedicationTags.time(slot))
                                if(slot!=MedicationTimeSlot.EVENING)MedicationComposeActions.clickTag(compose,MedicationTags.clear(slot))
                            }
                            MedicationComposeActions.clickTag(compose,MedicationTags.details(MedicationScheduleViewModel.Key(legacySlot=MedicationTimeSlot.MORNING)))
                            MedicationComposeActions.clickTag(compose,MedicationTags.delete(MedicationScheduleViewModel.Key(id=1)))
                            compose.runOnIdle{assertTrue(added&&time&&clear&&details&&deleted)}
                            MedicationComposeActions.top(compose)
                        }
                    }
                    compose.mainClock.advanceTimeBy(500);compose.waitForIdle()
                }
                instrumentation.waitForIdleSync()
                lateinit var bitmap:Bitmap
                val result=CompletableFuture<Int>()
                scenario.onActivity{activity->bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                    val xy=IntArray(2);root.getLocationInWindow(xy)
                    PixelCopy.request(activity.window,Rect(xy[0],xy[1],xy[0]+root.width,xy[1]+root.height),bitmap,{result.complete(it)},Handler(Looper.getMainLooper()))}
                assertEquals(PixelCopy.SUCCESS,result.get(10,TimeUnit.SECONDS).toInt())
                val dir=File(instrumentation.targetContext.cacheDir,"compose-$screen-review").apply{mkdirs()}
                File(dir,"$label.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
            }
        } finally {instrumentation.runOnMainSync{AppCompatDelegate.setDefaultNightMode(old)}}
    }
}
