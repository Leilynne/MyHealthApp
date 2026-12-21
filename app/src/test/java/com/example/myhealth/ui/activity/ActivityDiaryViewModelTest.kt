package com.example.myhealth.ui.activity

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.ui.charts.ChartDateRange
import com.example.myhealth.ui.diary.CatalogSession
import java.io.Closeable
import java.time.LocalDate
import java.time.ZoneId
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

class ActivityDiaryViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Load(val range: ChartDateRange, val page: Int, val owner: String,
        val continuation: Continuation<ActivityDiarySource.Page>) {
        fun success(total: Int = 1, items: List<ActivityDiarySource.Item> = listOf(item())) =
            continuation.resume(ActivityDiarySource.Page(items, page, total))
        fun fail(code: Int = 503) = continuation.resumeWithException(ActivityDiaryRepository.Failure.Http(code))
    }
    private data class Delete(val key: ActivityDiarySource.Key, val owner: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session(),
        initial: ActivityDiaryViewModel.Period? = null) : Closeable {
        var now = LocalDate.of(2024, 2, 29)
        var zone = ZoneId.of("UTC")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val loads = Channel<Load>(Channel.UNLIMITED)
        val deletes = Channel<Delete>(Channel.UNLIMITED)
        val model = ActivityDiaryViewModel(saved, session, object : ActivityDiarySource {
            override suspend fun load(range: ChartDateRange, page: Int, session: String): ActivityDiarySource.Page = suspendCoroutine {
                loads.trySend(Load(range, page, session, it))
            }
            override suspend fun delete(key: ActivityDiarySource.Key, session: String): Unit = suspendCoroutine {
                deletes.trySend(Delete(key, session, it))
            }
        }, initial, scope, { zone }, { now })
        suspend fun load() = withTimeout(2000) { loads.receive() }
        suspend fun delete() = withTimeout(2000) { deletes.receive() }
        fun target(key: ActivityDiarySource.Key = item().key) = model.state.value.let { model.deleteTarget(key, it.sessionId, it.revision)!! }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    @Test fun paginationRetryAndEmptyLastPageKeepRange() = runBlocking {
        Fixture().use { f ->
            f.load().success(31)
            f.model.next(); val second = f.load()
            assertEquals(2, second.page); assertEquals(f.now, second.range.from)
            f.model.next(); assertTrue(f.loads.tryReceive().isFailure)
            second.fail(404); assertFalse(f.model.state.value.loading)
            assertEquals(404, (f.model.state.value.error as ActivityDiaryRepository.Failure.Http).code)
            f.model.retry(); f.load().success(1, emptyList())
            val fallback = f.load(); assertEquals(1, fallback.page); fallback.success()
            assertEquals(1, f.model.state.value.page)
            assertEquals(1, f.model.state.value.items.size)
        }
    }
    @Test fun emptyPageWithUnchangedTotalStepsBackWithoutLoop() = runBlocking {
        Fixture().use { f ->
            f.load().success(31); f.model.next(); f.load().success(31, emptyList())
            val fallback = f.load(); assertEquals(1, fallback.page); fallback.success(31)
            assertFalse(f.model.state.value.loading)
            assertTrue(f.loads.tryReceive().isFailure)
        }
    }
    @Test fun changingRangeRejectsOldRowsAndOldFailure() = runBlocking {
        Fixture().use { f ->
            val old = f.load()
            f.model.selectRange(f.now.minusDays(6), f.now, "A")
            val current = f.load(); assertEquals(f.now.minusDays(6), current.range.from)
            current.success(items = listOf(item(2)))
            old.fail(400)
            assertEquals(2, f.model.state.value.items.single().key.id)
            assertNull(f.model.state.value.error)
            assertEquals(1, f.model.state.value.page)
        }
    }
    @Test fun calendarPresetsHistoricalDatesAndZonesAreRestored() = runBlocking {
        val end = LocalDate.of(2024, 2, 29)
        Fixture(initial = ActivityDiaryViewModel.Period(end.minusDays(6), end, ZoneId.of("UTC"), 1, true)).use { f ->
            f.load().success()
            f.now = f.now.plusDays(1); f.model.calendarChanged()
            f.load().also { assertEquals(f.now.minusDays(6), it.range.from); it.success() }
            f.model.selectRange(end.minusDays(1), end, "A"); f.load().success()
            f.now = f.now.plusDays(1); f.model.calendarChanged()
            assertTrue(f.loads.tryReceive().isFailure)
            f.zone = ZoneId.of("Asia/Yekaterinburg"); f.model.calendarChanged()
            f.load().also { assertEquals(end, it.range.to); assertEquals(f.zone, it.range.zone); it.success(31) }
            f.model.next(); f.load().success(31, listOf(item(2)))
            Fixture(f.snapshot()).use { restored ->
                val load = restored.load()
                assertEquals(2, load.page); assertEquals(end, load.range.to)
                assertEquals(ZoneId.of("UTC"), load.range.zone)
                load.success(31, listOf(item(2)))
            }
        }
    }
    @Test fun sourceAndIdIdentifyDeleteAndRepeatedConfirmationDoesNotDuplicate() = runBlocking {
        Fixture().use { f ->
            f.load().success(2, listOf(item(), item(source = "watch")))
            val target = f.target(ActivityDiarySource.Key("watch", 1))
            f.model.delete(target); val request = f.delete()
            assertEquals(ActivityDiarySource.Key("watch", 1), request.key); assertEquals("A", request.owner)
            f.model.delete(target); f.model.next()
            assertTrue(f.deletes.tryReceive().isFailure)
            assertFalse(f.model.state.value.controlsEnabled)
            request.continuation.resume(Unit)
            f.load().success(items = listOf(item()))
            assertEquals("manual", f.model.state.value.items.single().key.source)
            assertNull(f.model.state.value.deleting)
            f.model.delete(target); assertTrue(f.deletes.tryReceive().isFailure)
        }
    }
    @Test fun deletionOfLastRowFallsBackAndFailureReenablesControls() = runBlocking {
        Fixture().use { f ->
            f.load().success(31); f.model.next(); f.load().success(31, listOf(item(31)))
            f.model.delete(f.target(item(31).key)); f.delete().continuation.resume(Unit)
            f.load().success(30, emptyList()); f.load().success(30)
            assertEquals(1, f.model.state.value.page)
            f.model.delete(f.target()); f.delete().continuation.resumeWithException(ActivityDiaryRepository.Failure.Http(503))
            assertNull(f.model.state.value.deleting)
            assertTrue(f.model.state.value.controlsEnabled)
            assertEquals(ActivityDiaryViewModel.Notice.DELETE_FAILED, f.model.state.value.notice)
            assertEquals(1, f.model.state.value.items.size)
        }
    }
    @Test fun calendarChangeDuringDeleteCannotStrandBusyStateOrApplyOldRead() = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.delete(f.target()); val deletion = f.delete()
            f.now = f.now.plusDays(1); f.model.calendarChanged(); val calendarLoad = f.load()
            deletion.continuation.resume(Unit)
            val refreshed = f.load(); assertEquals(f.now, refreshed.range.to); refreshed.success(items = listOf(item(2)))
            calendarLoad.success()
            assertNull(f.model.state.value.deleting)
            assertEquals(2, f.model.state.value.items.single().key.id)
        }
    }
    @Test fun accountSwitchClearsRangeAndLateLoadAndDeleteAreIgnored() = runBlocking {
        Fixture().use { f ->
            val old = f.load()
            f.session.change("B")
            assertTrue(f.model.state.value.items.isEmpty())
            val next = f.load(); assertEquals("B", next.owner); next.success(items = listOf(item(2)))
            old.success(); assertEquals(2, f.model.state.value.items.single().key.id)
            val target = f.target(item(2).key)
            f.model.delete(target); val deletion = f.delete()
            f.session.change("C"); f.load().success(items = listOf(item(3)))
            deletion.continuation.resume(Unit)
            assertEquals(3, f.model.state.value.items.single().key.id)
            assertTrue(f.loads.tryReceive().isFailure)
            assertNull(f.model.state.value.deleting)
        }
    }
    @Test fun staleDialogPickerAndExportCannotActOnNewSessionOrPage() = runBlocking {
        Fixture().use { f ->
            f.load().success(31); val target = f.target()
            f.model.next(); f.load().success(31)
            f.model.delete(target); assertTrue(f.deletes.tryReceive().isFailure)
            f.session.id = "B" // No observer notification: every action must still check.
            f.model.delete(target); f.model.selectRange(f.now.minusDays(2), f.now, "A")
            assertNull(f.model.exportSnapshot("A", target.revision))
            val fresh = f.load(); assertEquals("B", fresh.owner); fresh.success()
            assertEquals(f.now, f.model.state.value.period.from)
            assertTrue(f.deletes.tryReceive().isFailure)
        }
    }
    @Test fun logoutClearsRowsAndTokenRefreshDoesNotReload() = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.session.change("A")
            assertTrue(f.loads.tryReceive().isFailure)
            f.session.change(null)
            assertNull(f.model.state.value.sessionId)
            assertTrue(f.model.state.value.items.isEmpty())
            f.model.retry(); f.model.next(); assertTrue(f.loads.tryReceive().isFailure)
        }
    }
    @Test fun interruptedDeleteRestoresByReadingWithoutResendingAndForeignStateIsDiscarded() = runBlocking {
        Fixture().use { f ->
            f.load().success(); f.model.delete(f.target()); val deletion = f.delete()
            Fixture(f.snapshot()).use { next ->
                assertNull(next.model.state.value.deleting)
                assertEquals(ActivityDiaryViewModel.Notice.DELETE_UNCERTAIN, next.model.state.value.notice)
                next.load().success()
                assertTrue(next.deletes.tryReceive().isFailure)
            }
            deletion.continuation.resume(Unit); f.load().success(0, emptyList())
        }
        Fixture(SavedStateHandle(mapOf("owner" to "old", "from" to "2020-01-01", "to" to "2020-01-01", "page" to 8, "deletingId" to 1))).use { f ->
            f.load().also { assertEquals(1, it.page); assertEquals(f.now, it.range.from); it.success() }
            assertNull(f.model.state.value.notice)
        }
    }
    @Test fun exportSnapshotStaysFixedAndClearedScopeIgnoresLateResponse() = runBlocking {
        val f = Fixture()
        f.load().success()
        val snapshot = f.model.state.value.let { f.model.exportSnapshot(it.sessionId, it.revision)!! }
        f.now = f.now.plusDays(1); f.model.calendarChanged()
        val late = f.load(); f.close(); late.success(items = listOf(item(2)))
        assertTrue(f.model.state.value.items.isEmpty())
        assertEquals(f.now.minusDays(1), snapshot.period.to)
        assertEquals("A", snapshot.session)
    }
    companion object {
        private fun item(id: Int = 1, source: String = "manual") = ActivityDiarySource.Item(
            ActivityDiarySource.Key(source, id), "Run", null, null, 0, 3600000, 3600, if (source == "manual") 120.0 else null)
    }
}
