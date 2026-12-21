package com.example.myhealth

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.widget.TextView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.profile.*
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Pure fixture UI, plus the original XML under the same real window and theme. */
class ProfileLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val screen = args.getString("screen") ?: "profile"
        val xml = args.getString("profileXml") == "true"
        val label = args.getString("catalogCase") ?: "default"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync { AppCompatDelegate.setDefaultNightMode(if(args.getString("catalogDark")=="true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO) }
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                lateinit var root: View
                var edits = 0; var health = false; var theme = false; var logout = false; var date = false; var save = false
                scenario.onActivity { activity ->
                    if(!xml) androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                    activity.title = activity.getString(if(screen=="profile")R.string.ui_profile_title else R.string.editProfile)
                    activity.supportActionBar?.setDisplayHomeAsUpEnabled(true)
                    if(xml) {
                        root = activity.layoutInflater.inflate(if(screen=="profile")R.layout.my_profile else R.layout.edit_profile,null)
                        fun text(id:Int,value:String){root.findViewById<TextView>(id).text=value}
                        if(screen=="profile") {
                            root.findViewById<View>(R.id.profileProgress).visibility=View.GONE
                            text(R.id.profileName,"Тестовый профиль");text(R.id.ProfileEmailAddress,"profile-fixture@example.com")
                            text(R.id.dateOfBirthProfile,BirthDates.display(activity,LocalDate.of(2000,2,29)))
                            text(R.id.heightProfile,activity.getString(R.string.profile_height_value,"180"))
                            text(R.id.weightProfile,activity.getString(R.string.profile_weight_value,java.text.NumberFormat.getNumberInstance(activity.resources.configuration.locales[0]).format(72.5)))
                            text(R.id.profileTheme,activity.getString(R.string.profile_theme_current,activity.getString(R.string.profile_theme_system)))
                            root.findViewById<View>(R.id.ToEditProfile).isEnabled=true
                        } else {
                            root.findViewById<View>(R.id.editProfileProgress).visibility=View.GONE
                            text(R.id.profileNameEdit,"Тестовый профиль");text(R.id.heightProfileEdit,"180");text(R.id.weightProfileEdit,"72,5")
                            text(R.id.dateOfBirthProfileEdit,BirthDates.display(activity,LocalDate.of(2000,2,29)))
                        }
                        activity.setContentView(root)
                    } else {
                        activity.setContent { MyHealthComposeTheme {
                            if(screen=="profile") ProfileScreen(ProfileViewModel.UiState("fixture",ProfileSource.Profile("Тестовый профиль","profile-fixture@example.com",LocalDate.of(2000,2,29),180,72.5)),
                                activity.getString(R.string.profile_theme_system),{edits++},{health=true},{theme=true},{logout=true},{})
                            else {
                                var state by remember { mutableStateOf(EditProfileViewModel.UiState(true,loaded=true,name="Тестовый профиль",height="180",weight="72,5",date=LocalDate.of(2000,2,29))) }
                                EditProfileScreen(state,{field,value -> state=when(field){
                                    EditProfileViewModel.Field.NAME->state.copy(name=value)
                                    EditProfileViewModel.Field.HEIGHT->state.copy(height=value)
                                    EditProfileViewModel.Field.WEIGHT->state.copy(weight=value)
                                    EditProfileViewModel.Field.PASSWORD->state.copy(password=value)
                                    else->state
                                }},{date=true},{},{save=true})
                            }
                        } }
                        root=activity.findViewById(android.R.id.content)
                    }
                }
                if(!xml) {
                    if(screen=="profile") {
                        for(id in listOf(R.id.profileName,R.id.ProfileEmailAddress,R.id.dateOfBirthProfile,R.id.heightProfile,R.id.weightProfile))
                            compose.onNodeWithTag(ProfileComposeActions.tag(id)).performScrollTo().assertIsDisplayed().assert(hasSetTextAction().not())
                        for(id in listOf(R.id.ToEditProfile,R.id.profileHealthConnect,R.id.profileTheme,R.id.profileLogout)) ProfileComposeActions.click(compose,id)
                        compose.runOnIdle { assertEquals(1,edits);assertTrue(health&&theme&&logout) }
                    } else {
                        for(id in listOf(R.id.profileNameEdit,R.id.heightProfileEdit,R.id.weightProfileEdit,R.id.ProfilePassEdit))
                            compose.onNodeWithTag(ProfileComposeActions.tag(id)).performScrollTo().assertIsDisplayed().assertIsEnabled()
                        ProfileComposeActions.click(compose,R.id.dateOfBirthProfileEdit)
                        ProfileComposeActions.click(compose,R.id.saveProfile)
                        compose.runOnIdle { assertTrue(date&&save) }
                    }
                    val scroll=compose.onAllNodes(hasScrollAction()).onFirst()
                    scroll.performSemanticsAction(SemanticsActions.ScrollBy){it(0f,-1_000_000f)}
                    compose.mainClock.advanceTimeBy(500)
                    compose.waitForIdle()
                    val image = compose.onRoot().captureToImage().asAndroidBitmap()
                    val directory = File(instrumentation.targetContext.cacheDir,"compose-$screen-review").apply { mkdirs() }
                    File(directory,"$label-compose.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                    image.recycle()
                }
                instrumentation.waitForIdleSync()
                lateinit var bitmap:Bitmap
                val result=CompletableFuture<Int>()
                scenario.onActivity { activity ->
                    bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                    val location=IntArray(2);root.getLocationInWindow(location)
                    PixelCopy.request(activity.window,Rect(location[0],location[1],location[0]+root.width,location[1]+root.height),bitmap,{result.complete(it)},Handler(Looper.getMainLooper()))
                }
                assertEquals(PixelCopy.SUCCESS,result.get(10,TimeUnit.SECONDS).toInt())
                val dir=File(instrumentation.targetContext.cacheDir,"compose-$screen-review").apply{mkdirs()}
                File(dir,"$label.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
            }
        } finally { instrumentation.runOnMainSync {AppCompatDelegate.setDefaultNightMode(oldMode)} }
    }
}
