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

class ActivityOverviewViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(id: String?) { this.id = id; changes.tryEmit(Unit) }
    }
    private data class Profile(val owner: String, val continuation: Continuation<ActivityOverviewSource.Profile>)
    private data class Energy(val day: LocalDate, val zone: ZoneId, val owner: String, val continuation: Continuation<ActivityOverviewSource.Energy>)
    private data class Chart(val weight: Boolean, val range: ChartDateRange, val owner: String, val continuation: Continuation<ActivityOverviewSource.Chart>) {
        fun success() = continuation.resume(ActivityOverviewSource.Chart(weight, emptyList()))
        fun fail() = continuation.resumeWithException(ActivityOverviewRepository.Failure.Http(503))
    }
    private data class Save(val weight: Double, val owner: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        var day = LocalDate.of(2024, 2, 29)
        var zone = ZoneId.of("UTC")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val profiles = Channel<Profile>(Channel.UNLIMITED)
        val energies = Channel<Energy>(Channel.UNLIMITED)
        val charts = Channel<Chart>(Channel.UNLIMITED)
        val saves = Channel<Save>(Channel.UNLIMITED)
        val model = ActivityOverviewViewModel(saved, session, object : ActivityOverviewSource {
            override suspend fun profile(session: String): ActivityOverviewSource.Profile = suspendCoroutine { profiles.trySend(Profile(session, it)) }
            override suspend fun energy(day: LocalDate, zone: ZoneId, session: String): ActivityOverviewSource.Energy = suspendCoroutine { energies.trySend(Energy(day, zone, session, it)) }
            override suspend fun chart(weight: Boolean, range: ChartDateRange, session: String): ActivityOverviewSource.Chart = suspendCoroutine { charts.trySend(Chart(weight, range, session, it)) }
            override suspend fun saveWeight(weight: Double, session: String): Unit = suspendCoroutine { saves.trySend(Save(weight, session, it)) }
        }, scope, { zone }, { day })
        suspend fun profile() = withTimeout(2000) { profiles.receive() }
        suspend fun energy() = withTimeout(2000) { energies.receive() }
        suspend fun chart() = withTimeout(2000) { charts.receive() }
        suspend fun save() = withTimeout(2000) { saves.receive() }
        suspend fun ready() {
            profile().continuation.resume(ActivityOverviewSource.Profile(200, 75.5))
            energy().continuation.resume(ActivityOverviewSource.Energy(300.0, false))
            chart().success()
        }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    @Test fun successNoticeIsDeliveredOnceAcrossRestorationAndResetsForNextSave(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); assertFalse(f.model.takeSuccessNotice())
            f.model.edit("70"); f.model.saveWeight(); assertFalse(f.model.takeSuccessNotice())
            f.save().continuation.resume(Unit)
            Fixture(f.snapshot()).use { restored ->
                assertTrue(restored.model.takeSuccessNotice()); assertFalse(restored.model.takeSuccessNotice())
                Fixture(restored.snapshot()).use { consumed -> assertFalse(consumed.model.takeSuccessNotice()) }
            }
            assertTrue(f.model.takeSuccessNotice()); assertFalse(f.model.takeSuccessNotice())
            f.model.edit("71"); f.model.saveWeight(); f.save().continuation.resume(Unit)
            assertTrue(f.model.takeSuccessNotice())
            f.session.change("B"); assertFalse(f.model.takeSuccessNotice())
        }
    }
    @Test fun profileArrivingAfterInputUpdatesBmiAndLoadsAreIndependent(): Unit = runBlocking {
        Fixture().use { f ->
            f.model.edit("100"); assertNull(f.model.state.value.bmi)
            f.profile().continuation.resume(ActivityOverviewSource.Profile(200, 75.5))
            assertEquals(25.0, f.model.state.value.bmi!!, 0.0)
            f.chart().fail()
            f.energy().continuation.resume(ActivityOverviewSource.Energy(null, true))
            assertTrue(f.model.state.value.chartError)
            assertNull(f.model.state.value.energy!!.calories)
            assertFalse(f.model.state.value.energyError)
            f.model.retryChart(); f.chart().success()
            assertFalse(f.model.state.value.chartError)
            assertEquals(75.5, f.model.state.value.profile!!.targetWeight!!, 0.0)
        }
    }
    @Test fun oldChartCannotReplaceModeOrRangeAndPresetUsesSelectedHistoricalDate(): Unit = runBlocking {
        Fixture().use { f ->
            val old = f.chart(); f.model.setMode(1); val weights = f.chart()
            f.model.selectRange(f.day.minusDays(5), f.day.minusDays(3), "A"); val range = f.chart()
            range.success(); weights.fail(); old.success()
            assertTrue(f.model.state.value.chart!!.weightMode)
            assertFalse(f.model.state.value.chartError)
            f.model.selectPreset(1)
            f.chart().also { assertEquals(f.day.minusDays(9), it.range.from); assertEquals(f.day.minusDays(3), it.range.to); it.success() }
        }
    }
    @Test fun midnightUpdatesTodayEnergyWhileHistoricalChartStaysAndZoneReloadsBoth(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.selectRange(f.day.minusDays(2), f.day.minusDays(1), "A"); f.chart().success()
            f.day = f.day.plusDays(1); f.model.calendarChanged()
            f.energy().also { assertEquals(f.day, it.day); it.continuation.resume(ActivityOverviewSource.Energy(1.0, true)) }
            assertTrue(f.charts.tryReceive().isFailure)
            f.zone = ZoneId.of("Asia/Yekaterinburg"); f.model.calendarChanged()
            f.energy().also { assertEquals(f.zone, it.zone); it.continuation.resume(ActivityOverviewSource.Energy(2.0, true)) }
            f.chart().also { assertEquals(f.zone, it.range.zone); assertEquals(f.day.minusDays(2), it.range.to); it.success() }
        }
    }
    @Test fun defaultTodayFollowsMidnightAndStateRestoresModeInputAndPeriod(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.day = f.day.plusDays(1); f.model.calendarChanged()
            f.energy().continuation.resume(ActivityOverviewSource.Energy(1.0, true))
            f.chart().also { assertEquals(f.day, it.range.to); it.success() }
            f.model.setMode(1); f.chart().success(); f.model.edit("72,5")
            f.model.selectRange(f.day.minusDays(4), f.day.minusDays(3), "A"); f.chart().success()
            Fixture(f.snapshot()).use { restored ->
                assertEquals("72,5", restored.model.state.value.input)
                restored.chart().also { assertTrue(it.weight); assertEquals(f.day.minusDays(3), it.range.to); it.success() }
            }
        }
    }
    @Test fun weightValidationSnapshotAndDuplicateProtectionRefreshWeightChartOnce(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.edit("0"); f.model.saveWeight()
            assertNotNull(f.model.state.value.inputError); assertTrue(f.saves.tryReceive().isFailure)
            f.model.setMode(1); f.chart().success(); f.model.edit("72,5"); f.model.saveWeight()
            val save = f.save(); assertEquals(72.5, save.weight, 0.0); assertEquals("A", save.owner)
            f.model.saveWeight(); f.model.edit("99")
            assertEquals("72,5", f.model.state.value.input); assertTrue(f.saves.tryReceive().isFailure)
            save.continuation.resume(Unit)
            f.chart().success()
            assertEquals(ActivityOverviewViewModel.Submission.SUCCEEDED, f.model.state.value.submission)
            f.model.saveWeight(); assertTrue(f.saves.tryReceive().isFailure)
            f.model.edit("73"); f.model.saveWeight(); f.save().continuation.resume(Unit); f.chart().success()
        }
    }
    @Test fun rejectionAndUnknownResponseRequireExplicitRetryAndInterruptedPostIsNotReplayed(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.edit("72"); f.model.saveWeight()
            f.save().continuation.resumeWithException(ActivityOverviewRepository.Failure.Http(422))
            assertEquals(ActivityOverviewViewModel.Submission.FAILED, f.model.state.value.submission)
            f.model.saveWeight(); f.save().continuation.resumeWithException(ActivityOverviewRepository.Failure.Http(503))
            assertEquals(ActivityOverviewViewModel.Submission.UNCERTAIN, f.model.state.value.submission)
            assertTrue(f.saves.tryReceive().isFailure)
            f.model.saveWeight(); val interrupted = f.save()
            Fixture(f.snapshot()).use { next ->
                assertEquals(ActivityOverviewViewModel.Submission.UNCERTAIN, next.model.state.value.submission)
                assertTrue(next.saves.tryReceive().isFailure)
            }
            interrupted.continuation.resume(Unit)
        }
    }
    @Test fun sessionSwitchClearsEveryPanelAndRejectsLateReadsAndPost(): Unit = runBlocking {
        Fixture().use { f ->
            val profile = f.profile(); val energy = f.energy(); val chart = f.chart()
            f.model.edit("72"); f.model.saveWeight(); val save = f.save()
            f.session.change("B")
            assertEquals("", f.model.state.value.input)
            assertNull(f.model.state.value.profile); assertNull(f.model.state.value.energy); assertNull(f.model.state.value.chart)
            assertEquals("B", f.profile().owner); assertEquals("B", f.energy().owner); assertEquals("B", f.chart().owner)
            profile.continuation.resume(ActivityOverviewSource.Profile(200, 99.0))
            energy.continuation.resume(ActivityOverviewSource.Energy(999.0, false)); chart.success(); save.continuation.resume(Unit)
            assertNull(f.model.state.value.profile); assertNull(f.model.state.value.energy); assertNull(f.model.state.value.chart)
            assertEquals(ActivityOverviewViewModel.Submission.IDLE, f.model.state.value.submission)
        }
    }
    @Test fun logoutChecksActionsAndStaleNavigationOrPickerCannotActOnNewAccount(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.edit("72"); f.session.id = "B"
            f.model.saveWeight()
            assertNull(f.model.navigation("A"))
            f.model.selectRange(f.day.minusYears(1), f.day.minusYears(1), "A")
            assertEquals(f.day, f.model.state.value.period.to)
            assertTrue(f.saves.tryReceive().isFailure)
            f.session.change(null)
            assertFalse(f.model.state.value.editable)
            assertNull(f.model.state.value.profile); assertNull(f.model.state.value.energy); assertNull(f.model.state.value.chart)
        }
    }
    @Test fun sameSessionRefreshKeepsPostAndForeignSavedStateIsDiscarded(): Unit = runBlocking {
        Fixture().use { f ->
            f.ready(); f.model.edit("72"); f.model.saveWeight(); val save = f.save()
            f.session.change("A")
            assertTrue(f.charts.tryReceive().isFailure); assertTrue(f.profiles.tryReceive().isFailure)
            assertEquals(ActivityOverviewViewModel.Submission.SAVING, f.model.state.value.submission)
            save.continuation.resume(Unit)
        }
        Fixture(SavedStateHandle(mapOf("owner" to "old", "input" to "private", "mode" to 1, "submission" to "SAVING"))).use { f ->
            assertEquals("", f.model.state.value.input); assertEquals(0, f.model.state.value.mode)
            assertEquals(ActivityOverviewViewModel.Submission.IDLE, f.model.state.value.submission)
        }
    }
    @Test fun clearedScopeRejectsLateEnergyAndWeightSuccess(): Unit = runBlocking {
        val f = Fixture(); f.profile(); val energy = f.energy(); f.chart()
        f.model.edit("72"); f.model.saveWeight(); val save = f.save(); f.close()
        energy.continuation.resume(ActivityOverviewSource.Energy(999.0, false)); save.continuation.resume(Unit)
        assertNull(f.model.state.value.energy)
        assertEquals(ActivityOverviewViewModel.Submission.SAVING, f.model.state.value.submission)
    }
}
