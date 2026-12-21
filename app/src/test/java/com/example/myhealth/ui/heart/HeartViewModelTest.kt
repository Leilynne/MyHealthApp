package com.example.myhealth.ui.heart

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

class HeartViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(value: String?) { id = value; changes.tryEmit(Unit) }
    }
    private data class Chart(val watch: Boolean, val range: ChartDateRange, val width: Int, val owner: String,
        val continuation: Continuation<HeartOverviewSource.Chart>) {
        fun success(id: Int = 1) = continuation.resume(HeartOverviewSource.Chart.Manual(listOf(HeartDiarySource.Item(id, "left", 72, 120, 80, "2024-02-29T12:00:00Z"))))
        fun fail(code: Int = 503) = continuation.resumeWithException(HeartOverviewRepository.Failure.Http(code))
    }
    private data class Save(val value: HeartOverviewSource.Measurement, val owner: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        var day = LocalDate.of(2024, 2, 29)
        var zone = ZoneId.of("UTC")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val charts = Channel<Chart>(Channel.UNLIMITED)
        val saves = Channel<Save>(Channel.UNLIMITED)
        val model = HeartViewModel(saved, session, object : HeartOverviewSource {
            override suspend fun chart(watch: Boolean, range: ChartDateRange, widthDp: Int, session: String): HeartOverviewSource.Chart = suspendCoroutine { charts.trySend(Chart(watch, range, widthDp, session, it)) }
            override suspend fun save(measurement: HeartOverviewSource.Measurement, session: String): Unit = suspendCoroutine { saves.trySend(Save(measurement, session, it)) }
        }, scope, { zone }, { day })
        suspend fun chart() = withTimeout(2000) { charts.receive() }
        suspend fun save() = withTimeout(2000) { saves.receive() }
        fun fill(pulse: String = "91", systolic: String = "131", diastolic: String = "49", arm: Int = 1) = model.edit(pulse, systolic, diastolic, arm)
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    @Test fun successNoticeIsDeliveredOnceAcrossRestorationAndResetsForNextSave(): Unit = runBlocking {
        Fixture().use { f ->
            f.chart().success(); assertFalse(f.model.takeSuccessNotice())
            f.fill(); f.model.save(); assertFalse(f.model.takeSuccessNotice())
            f.save().continuation.resume(Unit); f.chart().success()
            Fixture(f.snapshot()).use { restored ->
                assertTrue(restored.model.takeSuccessNotice())
                assertFalse(restored.model.takeSuccessNotice())
                Fixture(restored.snapshot()).use { consumed -> assertFalse(consumed.model.takeSuccessNotice()) }
            }
            assertTrue(f.model.takeSuccessNotice()); assertFalse(f.model.takeSuccessNotice())
            f.fill("72"); f.model.save(); f.save().continuation.resume(Unit); f.chart().success()
            assertTrue(f.model.takeSuccessNotice())
            f.session.change("B"); assertFalse(f.model.takeSuccessNotice())
        }
    }
    @Test fun sourceSwitchRejectsLateReadAndRestoresManualMetricWithoutRefetchingOnMetricChange(): Unit = runBlocking {
        Fixture().use { f ->
            val old = f.chart(); f.model.setMetric(1)
            assertTrue(f.charts.tryReceive().isFailure)
            f.model.setWatch(true); val watch = f.chart(); assertTrue(watch.watch)
            old.success(); assertNull(f.model.state.value.chart)
            f.model.setMetric(0); assertEquals(1, f.model.state.value.metric)
            f.model.setWatch(false); val manual = f.chart(); manual.success(2); watch.fail()
            assertFalse(f.model.state.value.watch); assertEquals(1, f.model.state.value.displayedMetric)
            assertNull(f.model.state.value.chartError)
            assertEquals(2, (f.model.state.value.chart as HeartOverviewSource.Chart.Manual).items.single().id)
        }
    }
    @Test fun periodPresetMidnightAndZoneKeepCalendarRulesAndIgnoreStaleErrors(): Unit = runBlocking {
        Fixture().use { f ->
            val first = f.chart()
            f.model.selectRange(f.day.minusDays(5), f.day.minusDays(3), "A"); val historical = f.chart()
            f.model.selectPreset(1); f.chart().also { assertEquals(f.day.minusDays(9), it.range.from); it.success() }
            historical.fail(); first.fail(); assertNull(f.model.state.value.chartError)
            f.day = f.day.plusDays(1); f.model.calendarChanged(); assertTrue(f.charts.tryReceive().isFailure)
            f.zone = ZoneId.of("Asia/Yekaterinburg"); f.model.calendarChanged(); f.chart().also { assertEquals(f.zone, it.range.zone); it.success() }
        }
        Fixture().use { f -> f.chart().success(); f.day = f.day.plusDays(1); f.model.calendarChanged(); f.chart().also { assertEquals(f.day, it.range.from); it.success() } }
    }
    @Test fun invalidInputNeverPostsButWarningsRemainAdvisoryForValidNumbers(): Unit = runBlocking {
        Fixture().use { f ->
            f.chart().success()
            f.model.save(); assertEquals(HeartViewModel.Validation.REQUIRED, f.model.state.value.validation)
            for (value in listOf("1.5", "0", "-1", "2147483648", "word")) {
                f.fill(pulse = value); f.model.save()
                assertEquals(HeartViewModel.Validation.NUMBER, f.model.state.value.validation)
            }
            assertTrue(f.saves.tryReceive().isFailure)
            f.fill(); assertFalse(f.model.state.value.showWarnings)
            f.model.save(); val save = f.save()
            assertEquals(HeartOverviewSource.Measurement("right", 91, 131, 49), save.value)
            assertTrue(f.model.state.value.showWarnings)
            save.continuation.resume(Unit); f.chart().success()
        }
    }
    @Test fun postIsSingleWhileSavingAndAfterSuccessUntilDraftChanges(): Unit = runBlocking {
        Fixture().use { f ->
            f.chart().success(); f.fill(); f.model.save(); val save = f.save()
            f.model.save(); f.fill("72"); assertTrue(f.saves.tryReceive().isFailure)
            assertFalse(f.model.state.value.editable); assertEquals("91", f.model.state.value.pulse)
            save.continuation.resume(Unit); f.chart().success()
            assertEquals(HeartViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
            f.model.save(); assertTrue(f.saves.tryReceive().isFailure)
            f.fill("72"); f.model.save(); f.save().continuation.resume(Unit); f.chart().success()
        }
    }
    @Test fun networkAndServerFailureAreUncertainButRejectedPostCanRetry(): Unit = runBlocking {
        for (code in listOf(400, 401, 408, 503)) Fixture().use { f ->
            f.chart().success(); f.fill(); f.model.save(); f.save().continuation.resumeWithException(HeartOverviewRepository.Failure.Http(code))
            assertEquals(if (code == 400 || code == 401) HeartViewModel.Submission.FAILED else HeartViewModel.Submission.UNCERTAIN, f.model.state.value.submission)
            assertTrue(f.model.state.value.editable)
            f.model.save(); f.save().continuation.resume(Unit); f.chart().success()
        }
    }
    @Test fun restoreKeepsDraftModeMetricPeriodAndNeverRepeatsInterruptedPost(): Unit = runBlocking {
        Fixture().use { f ->
            f.chart().success(); f.fill(); f.model.selectPreset(1); f.chart().success()
            f.model.setMetric(1); f.model.setWatch(true); f.chart().fail(404)
            f.model.save(); val old = f.save()
            Fixture(f.snapshot()).use { next ->
                assertEquals("91", next.model.state.value.pulse); assertEquals(1, next.model.state.value.arm)
                assertEquals(1, next.model.state.value.metric); assertEquals(1, next.model.state.value.period.preset)
                assertEquals(HeartViewModel.Submission.UNCERTAIN, next.model.state.value.submission)
                assertTrue(next.chart().watch); assertTrue(next.saves.tryReceive().isFailure)
            }
            old.continuation.resume(Unit); assertTrue(f.charts.tryReceive().isFailure)
        }
    }
    @Test fun switchAccountDiscardsDraftAndOldPostAndReadCannotTouchNewAccount(): Unit = runBlocking {
        Fixture().use { f ->
            val old = f.chart(); f.fill(); f.model.save(); val save = f.save()
            f.session.change("B"); val current = f.chart(); assertEquals("B", current.owner); current.success(2)
            old.success(); save.continuation.resume(Unit)
            assertEquals("", f.model.state.value.pulse); assertEquals(HeartViewModel.Submission.IDLE, f.model.state.value.submission)
            assertTrue(f.charts.tryReceive().isFailure)
            assertEquals(2, (f.model.state.value.chart as HeartOverviewSource.Chart.Manual).items.single().id)
            assertNull(f.model.navigation("A"))
            f.model.selectRange(f.day.minusYears(1), f.day.minusYears(1), "A"); assertTrue(f.charts.tryReceive().isFailure)
        }
    }
    @Test fun logoutAndUnnotifiedAccountChangeAreCheckedBeforeActions(): Unit = runBlocking {
        Fixture().use { f ->
            f.chart().success(); f.fill(); f.session.id = "B"; f.model.save()
            assertTrue(f.saves.tryReceive().isFailure); assertEquals("B", f.chart().owner)
            f.session.change(null); assertNull(f.model.state.value.chart); assertFalse(f.model.state.value.editable)
            f.model.save(); f.model.retryChart(); assertTrue(f.charts.tryReceive().isFailure)
        }
    }
    @Test fun tokenRefreshDoesNotReloadAndForeignSavedStateIsDiscarded(): Unit = runBlocking {
        Fixture().use { f -> f.chart().success(); f.session.change("A"); assertTrue(f.charts.tryReceive().isFailure) }
        Fixture(SavedStateHandle(mapOf("owner" to "old", "pulse" to "80", "watch" to true, "submission" to "SAVING", "from" to "2020-01-01", "to" to "2020-01-01"))).use { f ->
            assertEquals("", f.model.state.value.pulse); assertFalse(f.chart().watch)
            assertEquals(f.day, f.model.state.value.period.from); assertEquals(HeartViewModel.Submission.IDLE, f.model.state.value.submission)
        }
    }
    @Test fun widthAndRetryUseCurrentRangeAndClearedScopeRejectsLateResponse(): Unit = runBlocking {
        val f = Fixture()
        f.chart().fail(); assertNotNull(f.model.state.value.chartError)
        f.model.retryChart(); f.chart().success()
        f.model.setWidth(400); assertTrue(f.charts.tryReceive().isFailure)
        f.model.setWatch(true); f.chart().also { assertEquals(400, it.width); it.fail(404) }
        f.model.retryChart(); val late = f.chart(); f.close(); late.success()
        assertNull(f.model.state.value.chart)
    }
}
