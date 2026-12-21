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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.testing.DiaryTestHostActivity
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.login.*
import com.example.myhealth.ui.profile.BirthDates
import com.example.myhealth.ui.registration.RegistrationViewModel
import com.example.myhealth.ui.registration.RegistrationViewModel.Field
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** No server or credentials: real window overrides and original XML references. */
class AuthLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun controlsFitCurrentWindowAndTheme() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val screen = args.getString("screen") ?: "login"
        val xml = args.getString("authXml") == "true"
        val label = args.getString("catalogCase") ?: "default"
        val oldMode = AppCompatDelegate.getDefaultNightMode()
        instrumentation.runOnMainSync {AppCompatDelegate.setDefaultNightMode(if(args.getString("catalogDark")=="true") AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)}
        try {
            ActivityScenario.launch(DiaryTestHostActivity::class.java).use { scenario ->
                lateinit var root: View
                var submitted = false; var navigated = false; var date = false
                lateinit var reset: () -> Unit
                scenario.onActivity { activity ->
                    activity.title = if(screen=="login") activity.getString(R.string.app_name) else activity.packageManager
                        .getActivityInfo(android.content.ComponentName(activity,com.example.myhealth.ui.registration.RegisterActivity::class.java),0)
                        .loadLabel(activity.packageManager)
                    if(xml) {
                        root=activity.layoutInflater.inflate(if(screen=="login")R.layout.activity_login else R.layout.activity_registration,null)
                        fun text(id:Int,value:String){root.findViewById<TextView>(id).text=value}
                        if(screen=="login") text(R.id.registrationEmail,"fixture@example.com")
                        else {
                            text(R.id.registrationName,"Тестовый пользователь")
                            text(R.id.dateOfBirth,BirthDates.display(activity,LocalDate.of(2000,2,29)))
                            text(R.id.weight,"72,5");text(R.id.myHeight,"180");text(R.id.registrationEmailAddress,"fixture@example.com")
                        }
                        activity.setContentView(root)
                    } else {
                        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(activity.window,false)
                        activity.setContent {MyHealthComposeTheme {
                            if(screen=="login") {
                                var state by remember {mutableStateOf(LoginViewModel.UiState(email="fixture@example.com"))}
                                reset={state=LoginViewModel.UiState(email="fixture@example.com")}
                                LoginScreen(state,{state=state.copy(email=it)},{state=state.copy(password=it)}, {submitted=true},{navigated=true})
                            } else {
                                val initial=RegistrationViewModel.UiState(fields=mapOf(Field.NAME to "Тестовый пользователь",Field.EMAIL to "fixture@example.com",Field.HEIGHT to "180",Field.WEIGHT to "72,5"),date=LocalDate.of(2000,2,29))
                                var state by remember {mutableStateOf(initial)}
                                reset={state=initial}
                                RegistrationScreen(state,{field,value->state=if(field==Field.PASSWORD) state.copy(password=value) else state.copy(fields=state.fields+(field to value))},
                                    {date=true},{submitted=true;state=state.copy(issue=RegistrationViewModel.Issue.CONFLICT)},{navigated=true})
                            }
                        }}
                        root=activity.findViewById(android.R.id.content)
                    }
                }
                if(!xml) {
                    if(screen=="login") {
                        compose.onNodeWithTag(AuthTags.LOGO).performScrollTo().assertIsDisplayed().assertWidthIsEqualTo(160.dp).assertHeightIsEqualTo(160.dp)
                        for(id in listOf(R.id.registrationEmail,R.id.registrationPassword)) compose.onNodeWithTag(AuthComposeActions.tag(id)).performScrollTo().assertIsDisplayed().assertIsEnabled()
                        AuthComposeActions.click(compose,R.id.buttonNewRegistration);AuthComposeActions.click(compose,R.id.buttonRegistration)
                    } else {
                        for(field in listOf(Field.NAME,Field.DATE,Field.WEIGHT,Field.HEIGHT,Field.EMAIL,Field.PASSWORD))
                            compose.onNodeWithTag(AuthTags.field(field)).performScrollTo().assertIsDisplayed().assertIsEnabled()
                        AuthComposeActions.click(compose,R.id.dateOfBirth);AuthComposeActions.click(compose,R.id.Registration)
                        AuthComposeActions.click(compose,R.id.registrationLogin)
                        compose.runOnIdle {assertTrue(date)}
                    }
                    compose.runOnIdle {assertTrue(submitted && navigated); reset()}
                    compose.onNodeWithTag(if(screen=="login")AuthTags.LOGIN_CONTENT else AuthTags.REGISTRATION_CONTENT)
                        .performSemanticsAction(SemanticsActions.ScrollBy){it(0f,-1_000_000f)}
                    compose.mainClock.advanceTimeBy(500);compose.waitForIdle()
                }
                instrumentation.waitForIdleSync()
                lateinit var bitmap:Bitmap
                val done=CompletableFuture<Int>()
                scenario.onActivity {activity->
                    bitmap=Bitmap.createBitmap(root.width,root.height,Bitmap.Config.ARGB_8888)
                    val point=IntArray(2);root.getLocationInWindow(point)
                    PixelCopy.request(activity.window,Rect(point[0],point[1],point[0]+root.width,point[1]+root.height),bitmap,{done.complete(it)},Handler(Looper.getMainLooper()))
                }
                assertEquals(PixelCopy.SUCCESS,done.get(10,TimeUnit.SECONDS).toInt())
                val dir=File(instrumentation.targetContext.cacheDir,"compose-$screen-review").apply{mkdirs()}
                File(dir,"$label.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
            }
        } finally {instrumentation.runOnMainSync {AppCompatDelegate.setDefaultNightMode(oldMode)}}
    }
}
