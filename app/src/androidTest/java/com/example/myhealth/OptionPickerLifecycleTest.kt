package com.example.myhealth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import com.example.myhealth.ui.paging.OptionPickerActivity
import com.example.myhealth.ui.paging.OptionPickerTags as P
import com.example.myhealth.ui.paging.OptionPickerViewModel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Fixture HTTP only; the real brand/category chooser and its Activity Result. */
class OptionPickerLifecycleTest {
    @get:Rule val compose=createEmptyComposeRule()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private val field=ApiClient::class.java.getDeclaredField("apiService").apply{isAccessible=true}
    private var originalApi:Any?=null
    private lateinit var client:OkHttpClient
    private val requests=CopyOnWriteArrayList<okhttp3.Request>()
    private val gate=CountDownLatch(1)
    private val started=CompletableDeferred<Unit>()
    @Volatile private var hold=false
    @Volatile private var status=200
    @Volatile private var emptyLast=false
    @Volatile private var invalid=false
    @Before fun setup() {
        originalApi=field.get(null)
        client=OkHttpClient.Builder().addInterceptor {chain ->
            val request=chain.request();requests+=request
            assertEquals("GET",request.method);assertTrue(request.url.encodedPath in listOf("/api/brand","/api/category"))
            assertEquals("30",request.url.queryParameter("itemsPerPage"))
            if(hold){started.complete(Unit);check(gate.await(20,TimeUnit.SECONDS))}
            val page=request.url.queryParameter("page")!!.toInt()
            val kind=if(request.url.encodedPath.endsWith("brand"))"Brand" else "Category"
            val rows=if(page>1 && emptyLast)"" else ((page-1)*30+1..minOf(page*30,31)).joinToString(",") {"""{"id":$it,"name":"$kind $it"}"""}
            val body=if(invalid)"""{"totalItems":31,"member":"invalid"}""" else """{"totalItems":${if(emptyLast)30 else 31},"member":[$rows]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture").body(body.toResponseBody()).build()
        }.build()
        field.set(null,Retrofit.Builder().baseUrl("https://fixture.invalid/").client(client).addConverterFactory(GsonConverterFactory.create()).build().create(ApiService::class.java))
    }
    @After fun cleanup(){gate.countDown();field.set(null,originalApi);client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
    private fun launch(kind:String?="brand")=ActivityScenario.launchActivityForResult<OptionPickerActivity>(Intent(context,OptionPickerActivity::class.java).putExtra("collection",kind))
    private fun model(s:ActivityScenario<OptionPickerActivity>):OptionPickerViewModel {lateinit var vm:OptionPickerViewModel;s.onActivity{vm=ViewModelProvider(it)[OptionPickerViewModel::class.java]};return vm}
    private fun ready(vm:OptionPickerViewModel,predicate:(OptionPickerViewModel.UiState)->Boolean={it.rows.isNotEmpty()}) {
        runBlocking{withTimeout(10000){vm.state.first{!it.loading && predicate(it)}}};instrumentation.waitForIdleSync()
    }
    private fun click(tag:String){compose.onNodeWithTag(tag).assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick){it()}}
    @Test fun secondPageAndResultSurviveRotationWithoutExtraGet() {
        launch().use{s->val vm=model(s);ready(vm);OptionPickerComposeActions.next(compose);ready(vm){it.page==2 && it.rows.isNotEmpty()}
            s.recreate();assertSame(vm,model(s));ready(vm);assertEquals(2,requests.size)
            OptionPickerComposeActions.select(compose,0)
            val result=s.result;assertEquals(Activity.RESULT_OK,result.resultCode);assertEquals(31,result.resultData!!.getIntExtra("id",0));assertEquals("Brand 31",result.resultData!!.getStringExtra("name"))}
    }
    @Test fun categoryReturnsSameIdAndNameContract() {
        launch("category").use{s->ready(model(s));s.onActivity{assertEquals(it.getString(R.string.food_category_label),it.title.toString())}
            OptionPickerComposeActions.select(compose,1);val result=s.result
            assertEquals(Activity.RESULT_OK,result.resultCode);assertEquals(2,result.resultData!!.getIntExtra("id",0));assertEquals("Category 2",result.resultData!!.getStringExtra("name"))}
    }
    @Test fun pendingReadSurvivesRotationAndScrollIsRestored() {
        hold=true
        launch().use{s->val vm=model(s);runBlocking{withTimeout(5000){started.await()}};s.recreate();assertSame(vm,model(s));assertEquals(1,requests.size)
            gate.countDown();ready(vm);compose.onNodeWithTag(P.LIST).performScrollToIndex(20)
            compose.onNodeWithTag(P.row(20)).assertIsDisplayed();s.recreate()
            compose.onNodeWithTag(P.row(20)).assertIsDisplayed();assertEquals(1,requests.size)}
    }
    @Test fun retryAndRemovedLastPageReturnToExistingPage() {
        status=503
        launch().use{s->val vm=model(s);ready(vm){it.failed};compose.onNodeWithTag(P.RETRY).assertIsDisplayed()
            status=200;click(P.RETRY);ready(vm);emptyLast=true;OptionPickerComposeActions.next(compose);ready(vm){it.page==1 && it.total==30 && it.rows.isNotEmpty()}
            assertEquals(listOf("1","1","2","1"),requests.map{it.url.queryParameter("page")})}
    }
    @Test fun malformedResponseOffersExplicitRetryWithoutReturningResult() {
        invalid=true
        launch().use{s->val vm=model(s);ready(vm){it.failed};compose.onNodeWithTag(P.STATUS).assertTextContains(context.getString(R.string.request_failed))
            s.recreate();assertSame(vm,model(s));assertEquals(1,requests.size)
            invalid=false;click(P.RETRY);ready(vm);assertEquals(2,requests.size)}
    }
    @Test fun staleRowCannotSelectWhilePageChanges() {
        launch().use{s->val vm=model(s);ready(vm)
            val old=compose.onNodeWithTag(P.row(0)).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
            s.onActivity{vm.next();old();assertFalse(it.isFinishing)}
            ready(vm){it.page==2 && it.rows.isNotEmpty()};OptionPickerComposeActions.select(compose,0)
            assertEquals(31,s.result.resultData!!.getIntExtra("id",0))}
    }
    @Test fun backAndInvalidCollectionReturnCanceledWithoutSelection() {
        launch().use{s->ready(model(s));s.onActivity{it.onBackPressedDispatcher.onBackPressed()};assertEquals(Activity.RESULT_CANCELED,s.result.resultCode)}
        val before=requests.size
        for(kind in listOf(null,"medicine"))launch(kind).use{assertEquals(Activity.RESULT_CANCELED,it.result.resultCode)}
        assertEquals(before,requests.size)
    }
}
