package com.example.myhealth.ui.diary

import androidx.lifecycle.SavedStateHandle
import java.io.Closeable
import java.time.LocalDate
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

class DiaryViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Rows(val date: LocalDate, val account: String, val continuation: Continuation<List<FoodDiarySource.Entry>>) {
        fun success(id: Int = 1) = continuation.resume(listOf(FoodDiarySource.Entry(id, "breakfast", 42, account, 150, date)))
        fun empty() = continuation.resume(emptyList())
        fun fail() = continuation.resumeWithException(FoodDiaryRepository.Failure.Http(503))
    }
    private data class Totals(val from: LocalDate, val to: LocalDate, val account: String,
        val continuation: Continuation<FoodDiarySource.Nutrients>) {
        fun success(calories: Int? = 123) = continuation.resume(FoodDiarySource.Nutrients(calories, 2.5, 0.0, 1.0))
        fun fail() = continuation.resumeWithException(FoodDiaryRepository.Failure.Http(503))
    }
    private data class Delete(val id: Int, val account: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        var now = LocalDate.of(2024, 2, 29)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val rows = Channel<Rows>(Channel.UNLIMITED)
        val totals = Channel<Totals>(Channel.UNLIMITED)
        val deletes = Channel<Delete>(Channel.UNLIMITED)
        val source = object : FoodDiarySource {
            override suspend fun entries(date: LocalDate, session: String): List<FoodDiarySource.Entry> = suspendCoroutine {
                rows.trySend(Rows(date, session, it))
            }
            override suspend fun meals(entries: List<FoodDiarySource.Entry>, session: String) = entries.groupBy { it.type }.mapValues {
                FoodDiarySource.MealTotal(FoodDiarySource.Nutrition(123.0, 2.5, 0.0, 1.0))
            }
            override suspend fun nutrients(from: LocalDate, to: LocalDate, session: String): FoodDiarySource.Nutrients = suspendCoroutine {
                totals.trySend(Totals(from, to, session, it))
            }
            override suspend fun delete(id: Int, session: String): Unit = suspendCoroutine { deletes.trySend(Delete(id, session, it)) }
        }
        val model = DiaryViewModel(saved, session, source, scope, { now }, { "UTC" })
        suspend fun row() = withTimeout(2000) { rows.receive() }
        suspend fun total() = withTimeout(2000) { totals.receive() }
        suspend fun delete() = withTimeout(2000) { deletes.receive() }
        suspend fun ready() { row().success(); total().success() }
        override fun close() { scope.cancel() }
    }
    @Test fun selectedDayRejectsOldResponsesAndSeparatesErrors(): Unit = runBlocking {
        Fixture().use { f ->
            val old = f.row(); val oldTotals = f.total()
            f.model.selectDate(f.now.minusDays(1))
            f.row().success(2); f.total().success(456)
            old.success(1); oldTotals.fail()
            assertEquals(2, f.model.state.value.entries.single().id)
            assertEquals(456, f.model.state.value.nutrients!!.calories)
            assertNull(f.model.state.value.nutrientsError)
            f.model.retryEntries(); f.row().fail()
            assertNotNull(f.model.state.value.error)
            assertEquals(456, f.model.state.value.nutrients!!.calories)
            f.model.retryEntries(); f.row().success()
            f.model.retryNutrients(); f.total().fail()
            assertEquals(1, f.model.state.value.entries.size)
            assertNotNull(f.model.state.value.nutrientsError)
            f.model.retryNutrients(); f.total().success(null)
            assertNull(f.model.state.value.nutrients!!.calories)
        }
    }
    @Test fun presetsUseCalendarDatesAndCustomRangeDoesNotFollowSelectedDay(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready()
            f.model.selectPreset(1)
            f.total().also { assertEquals(LocalDate.of(2024, 2, 23), it.from); it.success() }
            f.model.selectPreset(2)
            f.total().also { assertEquals(LocalDate.of(2024, 2, 1), it.from); it.success() }
            val from = LocalDate.of(2024, 1, 1); val to = from.plusDays(3)
            f.model.selectRange(from, to)
            f.total().also { assertEquals(from, it.from); assertEquals(to, it.to); it.success() }
            f.model.selectDate(f.now.minusDays(3)); f.row().success()
            assertTrue(f.totals.tryReceive().isFailure)
            assertEquals(from, f.model.state.value.from)
            f.model.calendarChanged(f.now, "Asia/Yekaterinburg")
            f.row().success()
            f.total().also { assertEquals(from, it.from); it.success() }
        }
    }
    @Test fun todayFollowsMidnightHistoricalDateSurvivesAndZoneRequeries(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready()
            f.now = f.now.plusDays(1); f.model.calendarChanged()
            f.row().also { assertEquals(f.now, it.date); it.success() }; f.total().success()
            val historical = f.now.minusDays(5)
            f.model.selectDate(historical); f.row().success(); f.total().success()
            f.now = f.now.plusDays(1); f.model.calendarChanged()
            assertEquals(historical, f.model.state.value.date)
            assertTrue(f.rows.tryReceive().isFailure)
            f.model.calendarChanged(f.now, "America/New_York")
            f.row().also { assertEquals(historical, it.date); it.success() }; f.total().success()
        }
    }
    @Test fun restorationPreservesSelectionAndRangeWithinSameSession(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.selectDate(f.now.minusDays(2)); f.row().success(); f.total().success()
            f.model.selectRange(f.now.minusDays(10), f.now.minusDays(5)); f.total().success()
            val restored = SavedStateHandle(f.saved.keys().associateWith { f.saved.get<Any?>(it) })
            Fixture(restored).use { next ->
                assertEquals(f.model.state.value.date, next.model.state.value.date)
                assertFalse(next.model.state.value.followsToday)
                assertEquals(f.model.state.value.from, next.model.state.value.from)
                next.ready()
            }
        }
    }
    @Test fun deletionIsSingleAndRefreshesEmptyDayAndTotals(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.delete(1, "A"); f.model.delete(1, "A")
            val deletion = f.delete()
            assertEquals(1, deletion.id); assertEquals("A", deletion.account)
            assertTrue(f.deletes.tryReceive().isFailure)
            deletion.continuation.resume(Unit)
            f.row().empty(); f.total().success(0)
            assertTrue(f.model.state.value.entries.isEmpty())
            assertTrue(f.model.state.value.deleting.isEmpty())
            assertEquals(DiaryViewModel.Notice.DELETED, f.model.state.value.notice)
            f.model.consumeNotice(); assertNull(f.model.state.value.notice)
        }
    }
    @Test fun failedDeletionKeepsRowsAndAllowsExplicitRetry(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.delete(1, "A")
            f.delete().continuation.resumeWithException(FoodDiaryRepository.Failure.Http(503))
            assertEquals(1, f.model.state.value.entries.size)
            assertTrue(f.model.state.value.deleting.isEmpty())
            assertEquals(DiaryViewModel.Notice.DELETE_FAILED, f.model.state.value.notice)
            f.model.delete(1, "A"); f.delete().continuation.resume(Unit)
            f.row().empty(); f.total().success()
        }
    }
    @Test fun accountChangeRejectsRowsTotalsDeletesAndOldConfirmation(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.delete(1, "A"); val deletion = f.delete()
            f.model.refresh(); val old = f.row(); val oldTotals = f.total()
            f.session.change("B")
            assertTrue(f.model.state.value.entries.isEmpty()); assertNull(f.model.state.value.nutrients)
            f.row().also { assertEquals("B", it.account); it.success() }; f.total().success(456)
            old.success(9); oldTotals.success(999); deletion.continuation.resume(Unit)
            assertEquals("B", f.model.state.value.entries.single().name)
            assertEquals(456, f.model.state.value.nutrients!!.calories)
            assertNull(f.model.state.value.notice)
            f.model.delete(1, "A"); assertTrue(f.deletes.tryReceive().isFailure)
            assertTrue(f.rows.tryReceive().isFailure)
        }
    }
    @Test fun logoutBeforeNotificationClearsDataAndPreventsMoreRequests(): Unit = runBlocking {
        Fixture().use { f ->
            val old = f.row(); val totals = f.total()
            f.session.id = null
            old.success(); totals.success()
            assertNull(f.model.state.value.sessionId)
            assertTrue(f.model.state.value.entries.isEmpty()); assertNull(f.model.state.value.nutrients)
            f.model.refresh(); f.model.delete(1, "A")
            assertTrue(f.rows.tryReceive().isFailure)
        }
    }
    @Test fun refreshWithSameSessionKeepsDataAndForeignRestorationResetsSelection(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.session.change("A")
            assertTrue(f.rows.tryReceive().isFailure)
            assertEquals(1, f.model.state.value.entries.size)
        }
        Fixture(SavedStateHandle(mapOf("owner" to "old", "date" to "2020-01-01", "followsToday" to false))).use { f ->
            assertEquals(f.now, f.model.state.value.date); assertTrue(f.model.state.value.followsToday)
            f.ready()
        }
    }
    @Test fun additionResultRefreshesOnlyOriginalSessionAndClearedScopeRejectsLateRows(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); assertEquals(f.now, f.model.beginAdd())
            f.model.added(true); f.ready()
            f.model.beginAdd(); f.session.change("B"); f.ready()
            f.model.added(true); assertTrue(f.rows.tryReceive().isFailure)
            f.model.refresh(); val old = f.row(); val totals = f.total()
            f.close(); old.success(); totals.success()
            assertTrue(f.model.state.value.entries.isEmpty())
        }
    }
}
