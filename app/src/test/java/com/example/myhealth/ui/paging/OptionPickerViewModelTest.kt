package com.example.myhealth.ui.paging

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.example.myhealth.network.ApiService
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.IOException
import java.lang.reflect.Proxy
import okhttp3.Request
import okio.Timeout
import org.junit.Assert.*
import org.junit.Test
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class OptionPickerViewModelTest {
    private class Pending(val collection:String,val page:Int):Call<JsonObject> {
        lateinit var callback:Callback<JsonObject>
        var canceled=false
        fun success(total:Int=31,id:Int=1,name:String?="Option $id") {
            val body=JsonObject().apply {addProperty("totalItems",total);add("member",JsonArray().apply {
                add(JsonObject().apply {addProperty("id",id);addProperty("name",name)})})}
            callback.onResponse(this,Response.success(body))
        }
        fun empty(total:Int) {callback.onResponse(this,Response.success(JsonObject().apply {addProperty("totalItems",total);add("member",JsonArray())}))}
        fun fail() {callback.onFailure(this,IOException("fixture"))}
        override fun enqueue(callback:Callback<JsonObject>){this.callback=callback}
        override fun cancel(){canceled=true}
        override fun isCanceled()=canceled
        override fun isExecuted()=::callback.isInitialized
        override fun clone():Call<JsonObject> = error("unused")
        override fun execute():Response<JsonObject> = error("unused")
        override fun request()=Request.Builder().url("https://fixture.invalid/").build()
        override fun timeout()=Timeout()
    }
    private class Fixture(kind:String?="brand",val saved:SavedStateHandle=SavedStateHandle()) {
        val calls=mutableListOf<Pending>()
        val api=Proxy.newProxyInstance(ApiService::class.java.classLoader,arrayOf(ApiService::class.java)){_,method,args->
            assertEquals("getCollectionPage",method.name);assertEquals(30,args!![2]);assertTrue((args[3] as Map<*,*>).isEmpty())
            Pending(args[0] as String,args[1] as Int).also{calls+=it}
        } as ApiService
        val model=OptionPickerViewModel(saved,kind,api)
    }
    @Test fun brandAndCategoryKeepResultIncludingNullableNameAndOnlyOneSelection() {
        for(kind in listOf("brand","category")) {
            val f=Fixture(kind);assertEquals(kind,f.calls.single().collection)
            f.calls.single().success(name=if(kind=="brand")"Brand" else null)
            val state=f.model.state.value
            assertEquals(1,f.model.select(0,state.revision)!!.id)
            assertNull(f.model.select(0,state.revision));f.model.next();assertEquals(1,f.calls.size)
        }
    }
    @Test fun invalidCollectionsNeverIssueRequestsOrAllowSelection() {
        for(kind in listOf(null,"","medicine","../brand")) {val f=Fixture(kind);assertNull(f.model.collection);assertTrue(f.calls.isEmpty());assertNull(f.model.select(0,0))}
    }
    @Test fun pagingAndLoadingPreventDuplicateRequestsAndStaleSelection() {
        val f=Fixture();assertNull(f.model.select(0,f.model.state.value.revision));f.calls[0].success()
        val old=f.model.state.value.revision
        f.model.next();f.model.next();assertEquals(2,f.calls.size);assertEquals(2,f.calls.last().page)
        assertNull(f.model.select(0,old));f.calls.last().success(id=31)
        assertNull(f.model.select(0,old));assertEquals(31,f.model.select(0,f.model.state.value.revision)!!.id)
    }
    @Test fun errorNeedsExplicitRetryOnSamePageAndPreviousReturnsToFirst() {
        val f=Fixture();f.calls[0].success();f.model.next();f.calls.last().fail()
        assertTrue(f.model.state.value.failed);f.model.next();assertEquals(2,f.calls.size)
        f.model.retry();f.model.retry();assertEquals(3,f.calls.size);assertEquals(2,f.calls.last().page)
        f.calls.last().success(id=31);f.model.previous();assertEquals(1,f.calls.last().page)
    }
    @Test fun restoredPageAndCollectionAreLoadedDirectlyWithoutEarlierPages() {
        val f=Fixture("brand",SavedStateHandle(mapOf("collection" to "category","page" to 3)))
        assertEquals("category",f.model.collection);assertEquals(3,f.calls.single().page)
        f.calls.single().success(total=61,id=61);assertEquals(3,f.saved.get<Int>("page"))
    }
    @Test fun emptyRemovedLastPageFallsBackAndPersistsExistingPage() {
        val f=Fixture(saved=SavedStateHandle(mapOf("collection" to "brand","page" to 3)))
        f.calls.single().empty(30);assertEquals(listOf(3,1),f.calls.map{it.page})
        f.calls.last().success(30);assertEquals(1,f.model.state.value.page);assertEquals(1,f.saved.get<Int>("page"))
    }
    @Test fun clearingViewModelCancelsAndDiscardsLateRepliesAndActions() {
        val f=Fixture();val request=f.calls.single();val snapshot=f.model.state.value
        ViewModelStore().apply {put("picker",f.model);clear()}
        assertTrue(request.canceled);request.success();assertEquals(snapshot,f.model.state.value)
        f.model.retry();f.model.next();assertEquals(1,f.calls.size);assertNull(f.model.select(0,snapshot.revision))
    }
}
