package com.example.myhealth.ui.diary

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.models.FoodRequest
import java.io.Closeable
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class NewProductViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Save(val body: FoodRequest, val session: String, val continuation: Continuation<Int>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val saves = Channel<Save>(Channel.UNLIMITED)
        var brandLoads = 0
        var categoryLoads = 0
        var categoryFails = false
        val source = object : ProductSource {
            override suspend fun initialOption(kind: ProductSource.Kind, session: String): ProductSource.Option {
                if (kind == ProductSource.Kind.BRAND) brandLoads++ else categoryLoads++
                if (kind == ProductSource.Kind.CATEGORY && categoryFails) throw ProductRepository.Failure.Http(503)
                return ProductSource.Option(if (kind == ProductSource.Kind.BRAND) 1 else 2, kind.name)
            }
            override suspend fun create(request: FoodRequest, session: String): Int = suspendCoroutine {
                saves.trySend(Save(request, session, it))
            }
        }
        val model = NewProductViewModel(saved, session, source, scope)
        fun fill() {
            mapOf(NewProductViewModel.Field.NAME to " Rice ", NewProductViewModel.Field.CALORIES to "123",
                NewProductViewModel.Field.PROTEINS to "2,5", NewProductViewModel.Field.FATS to "0",
                NewProductViewModel.Field.CARBS to "10.25").forEach { (field, value) -> model.edit(field, value) }
        }
        suspend fun request() = withTimeout(2000) { saves.receive() }
        override fun close() { scope.cancel() }
    }

    @Test fun validatesFieldsAndKeepsFractionalNutrition() = runBlocking {
        Fixture().use { f ->
            f.model.save()
            assertEquals(5, f.model.state.value.errors.size)
            assertTrue(f.saves.tryReceive().isFailure)
            f.fill()
            f.model.save()
            val request = f.request()
            assertEquals("Rice", request.body.name)
            assertEquals(2.5, request.body.proteins, 0.0)
            assertEquals(10.25, request.body.carbohydrates, 0.0)
            assertEquals(123, request.body.calories)
            assertEquals("A", request.session)
            f.model.save()
            f.model.edit(NewProductViewModel.Field.NAME, "changed")
            assertTrue(f.saves.tryReceive().isFailure)
            assertEquals(" Rice ", f.model.state.value.fields[NewProductViewModel.Field.NAME])
            request.continuation.resume(42)
            assertEquals(42, f.model.state.value.resultId)
            assertEquals(NewProductViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
        }
    }

    @Test fun failureKeepsDraftAndAllowsExplicitRetry() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save()
            f.request().continuation.resumeWithException(ProductRepository.Failure.Http(503))
            assertEquals(NewProductViewModel.Submission.FAILED, f.model.state.value.submission)
            assertTrue(f.model.state.value.canSave)
            assertEquals("2,5", f.model.state.value.fields[NewProductViewModel.Field.PROTEINS])
            f.model.save(); f.request().continuation.resume(43)
            assertEquals(43, f.model.state.value.resultId)
        }
    }

    @Test fun restoresDraftAndSelectionsWithoutResendingInterruptedPost() = runBlocking {
        val saved = SavedStateHandle()
        Fixture(saved).use { f ->
            f.fill()
            f.model.select(ProductSource.Kind.BRAND, 31, "brand 31")
            f.model.save()
            val interrupted = f.request()
            val restored = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
            Fixture(restored).use { next ->
                assertEquals(" Rice ", next.model.state.value.fields[NewProductViewModel.Field.NAME])
                assertEquals(31, next.model.state.value.brand!!.id)
                assertEquals(NewProductViewModel.Submission.UNCERTAIN, next.model.state.value.submission)
                assertTrue(next.saves.tryReceive().isFailure)
            }
            interrupted.continuation.resume(42)
        }
    }

    @Test fun accountChangeErasesDraftAndRejectsLateSuccess() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save()
            val old = f.request()
            f.session.change("B")
            old.continuation.resume(42)
            assertFalse(f.model.state.value.sessionValid)
            assertTrue(f.model.state.value.fields.isEmpty())
            assertNull(f.model.state.value.resultId)
            assertNull(f.saved.get<String>(NewProductViewModel.Field.NAME.name))
            f.model.save()
            assertTrue(f.saves.tryReceive().isFailure)
        }
    }

    @Test fun logoutCheckedBeforeActionAndSameSessionRefreshKeepsSubmission() = runBlocking {
        Fixture().use { f ->
            f.fill(); f.model.save()
            val request = f.request()
            f.session.change("A")
            assertEquals(NewProductViewModel.Submission.SAVING, f.model.state.value.submission)
            f.session.id = null
            request.continuation.resume(42)
            assertFalse(f.model.state.value.sessionValid)
            assertNull(f.model.state.value.resultId)
        }
    }

    @Test fun foreignSavedDraftIsDiscarded() {
        Fixture(SavedStateHandle(mapOf("owner" to "old", "NAME" to "private", "submission" to "SAVING"))).use { f ->
            assertFalse(f.model.state.value.sessionValid)
            assertTrue(f.model.state.value.fields.isEmpty())
            assertEquals(0, f.brandLoads)
        }
    }
}
