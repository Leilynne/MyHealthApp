package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.notification.LsDetailActivity
import com.example.myhealth.ui.notification.LsDetailScreen
import com.example.myhealth.ui.notification.LsDetailTags as D
import com.example.myhealth.ui.paging.*
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Original card_ls and programmatic ListView are retained as PixelCopy references. */
class AuxiliaryLayoutTest {
    @get:Rule val compose=createEmptyComposeRule()
    private val name="Лекарство с длинным названием и дополнительным уточнением"
    private val description="Описание лекарства.\nПодробные сведения, которые должны полностью читаться в небольшом окне и при увеличенном шрифте.\nДополнительная строка описания."
    private val rows=(1..30).map{OptionPickerActivity.Option(it,"$it. Вариант с длинным названием и дополнительным уточнением")}
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val args=InstrumentationRegistry.getArguments()
        val screen=args.getString("screen") ?: "option-picker"
        val xml=args.getString("auxiliaryXml")=="true"
        val label=args.getString("catalogCase") ?: "default"
        val oldMode=AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync{AppCompatDelegate.setDefaultNightMode(if(args.getString("catalogDark")=="true")AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)}
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use {scenario->
                lateinit var root:View
                var selected=false;var next=false
                scenario.onActivity{activity->
                    activity.title=if(screen=="option-picker")activity.getString(R.string.food_brand_label) else activity.packageManager
                        .getActivityInfo(android.content.ComponentName(activity,LsDetailActivity::class.java),0).loadLabel(activity.packageManager)
                    if(xml) {
                        if(screen=="medicine-detail") {
                            root=activity.layoutInflater.inflate(R.layout.card_ls,null)
                            root.findViewById<View>(R.id.saveLs).visibility=View.GONE
                            root.findViewById<TextView>(R.id.nameLs).text=name
                            val descriptionField=root.findViewById<TextView>(R.id.viewDiscriptionLs)
                            // Capture the original field at rest, without its initial floating-label animation.
                            (descriptionField.parent.parent as com.google.android.material.textfield.TextInputLayout).isHintAnimationEnabled=false
                            descriptionField.text=description
                        } else {
                            val column=LinearLayout(activity).apply {orientation=LinearLayout.VERTICAL;fitsSystemWindows=true
                                val p=resources.getDimensionPixelSize(R.dimen.screen_padding);setPadding(p,p,p,0)}
                            val list=ListView(activity)
                            column.addView(list,LinearLayout.LayoutParams(-1,0,1f))
                            list.adapter=ArrayAdapter(activity,android.R.layout.simple_list_item_1,rows.map{it.name.orEmpty()})
                            column.addView(PagingBar(activity,null).apply{render(1,61,false,false)},LinearLayout.LayoutParams(-1,-2))
                            root=column
                        }
                        activity.setContentView(root)
                    } else {
                        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window,false)
                        activity.setContent{MyHealthComposeTheme {
                            if(screen=="medicine-detail")LsDetailScreen(name,description)
                            else OptionPickerScreen(OptionPickerViewModel.UiState(rows=rows,total=61),{},{next=true},{},{selected=true})
                        }}
                        root=activity.findViewById(android.R.id.content)
                    }
                }
                if(!xml) {
                    if(screen=="medicine-detail") {
                        compose.onNodeWithTag(D.NAME).performScrollTo().assertIsDisplayed()
                        compose.onNodeWithTag(D.DESCRIPTION).performScrollTo().assertIsDisplayed().assert(hasSetTextAction().not())
                        compose.onNodeWithText(instrumentation.targetContext.getString(R.string.save)).assertDoesNotExist()
                        compose.onNodeWithTag(D.NAME).performScrollTo()
                    } else {
                        compose.onNodeWithTag(OptionPickerTags.LIST).performScrollToIndex(29)
                        compose.onNodeWithTag(OptionPickerTags.row(29)).assertIsDisplayed()
                        OptionPickerComposeActions.select(compose,29);OptionPickerComposeActions.next(compose)
                        compose.runOnIdle{assertTrue(selected && next)}
                        compose.onNodeWithTag(OptionPickerTags.LIST).performScrollToIndex(0)
                    }
                    compose.mainClock.advanceTimeBy(500);compose.waitForIdle()
                }
                instrumentation.waitForIdleSync()
                lateinit var bitmap:Bitmap
                val done=CompletableFuture<Int>()
                scenario.onActivity{activity->
                    bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                    val pos=IntArray(2);root.getLocationInWindow(pos)
                    PixelCopy.request(activity.window,Rect(pos[0],pos[1],pos[0]+root.width,pos[1]+root.height),bitmap,{done.complete(it)},Handler(Looper.getMainLooper()))
                }
                assertEquals(PixelCopy.SUCCESS,done.get(10,TimeUnit.SECONDS).toInt())
                val dir=File(instrumentation.targetContext.cacheDir,"compose-$screen-review").apply{mkdirs()}
                File(dir,"$label.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
            }
        } finally {instrumentation.runOnMainSync{AppCompatDelegate.setDefaultNightMode(oldMode)}}
    }
}
