package com.example.myhealth.ui.notification

import androidx.lifecycle.SavedStateHandle
import com.example.myhealth.ui.diary.CatalogSession
import java.io.Closeable
import java.io.IOException
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class MedicationScheduleViewModelTest {
    private class Session : CatalogSession {
        var id: String? = "A"
        override fun currentId() = id
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        fun change(owner: String?) { id = owner; changes.tryEmit(Unit) }
    }
    private class Legacy : LegacyMedicineStore {
        var rows = listOf(LegacyMedicineStore.Item(MedicationTimeSlot.MORNING, "Legacy", "Private"))
        val removed = mutableListOf<LegacyMedicineStore.Item>()
        override val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 10)
        override fun read(owner: String) = if (owner == "A") rows else emptyList()
        override fun remove(item: LegacyMedicineStore.Item, owner: String): Boolean {
            if (owner != "A" || item !in rows) return false
            removed += item; rows = rows - item; changes.tryEmit(Unit); return true
        }
    }
    private data class Read(val owner: String, val continuation: Continuation<List<MedicationScheduleSource.Item>>)
    private data class Delete(val id: Int, val owner: String, val continuation: Continuation<Unit>)
    private class Fixture(val saved: SavedStateHandle = SavedStateHandle(), val session: Session = Session()) : Closeable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val reads = Channel<Read>(Channel.UNLIMITED); val deletes = Channel<Delete>(Channel.UNLIMITED)
        val legacy = Legacy()
        val model = MedicationScheduleViewModel(saved, session, object : MedicationScheduleSource {
            override suspend fun load(owner: String): List<MedicationScheduleSource.Item> = suspendCoroutine { reads.trySend(Read(owner, it)) }
            override suspend fun delete(id: Int, owner: String): Unit = suspendCoroutine { deletes.trySend(Delete(id, owner, it)) }
        }, legacy, scope)
        suspend fun read() = withTimeout(2000) { reads.receive() }
        suspend fun delete() = withTimeout(2000) { deletes.receive() }
        suspend fun loaded(rows: List<MedicationScheduleSource.Item> = listOf(item())) {
            read().continuation.resume(rows); withTimeout(2000) { model.state.first { it.loaded } }
        }
        fun target(local: Boolean = false): MedicationScheduleViewModel.Target {
            val state = model.state.value
            return model.target(state.rows.first { (it.key.legacySlot != null) == local }.key, state.owner, state.revision)!!
        }
        fun snapshot() = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        override fun close() { scope.cancel() }
    }
    companion object {
        private fun item(id: Int = 501, name: String = "Server") = MedicationScheduleSource.Item(id, MedicationTimeSlot.MORNING, 12, name, null)
    }
    @Test fun loadsOnceAndKeepsServerAndLocalRowsSeparateAcrossTokenRefresh() = runBlocking {
        Fixture().use { f ->
            f.loaded(listOf(item(), item(502)))
            assertEquals(3, f.model.state.value.rows.size)
            f.session.change("A"); assertTrue(f.reads.tryReceive().isFailure)
            assertEquals(2, f.model.state.value.rows.count { it.key.id != null })
            assertEquals("Private", f.target(true).row.description)
            assertEquals(setOf("owner"), f.saved.keys())
        }
    }
    @Test fun deleteKeepsRowWhilePendingBlocksDuplicatesAndReloadsAfterSuccess() = runBlocking {
        Fixture().use { f ->
            f.loaded(); val target = f.target(); f.model.delete(target)
            val request = f.delete(); assertEquals(501, request.id); assertEquals("A", request.owner)
            assertEquals(2, f.model.state.value.rows.size); assertNotNull(f.model.state.value.deleting)
            f.model.delete(target); f.model.refresh(); assertTrue(f.deletes.tryReceive().isFailure); assertTrue(f.reads.tryReceive().isFailure)
            request.continuation.resume(Unit); f.loaded(emptyList())
            assertEquals(listOf("Legacy"), f.model.state.value.rows.map { it.name }); assertNull(f.model.state.value.deleting)
        }
    }
    @Test fun localRemovalNeverSendsDeleteAndCannotRemoveChangedSnapshot() = runBlocking {
        Fixture().use { f ->
            f.loaded(); val old = f.target(true)
            f.legacy.rows = listOf(LegacyMedicineStore.Item(MedicationTimeSlot.MORNING, "Replacement", "New")); f.legacy.changes.emit(Unit)
            f.model.delete(old); assertTrue(f.legacy.removed.isEmpty())
            val current = f.target(true); f.model.delete(current)
            assertEquals("Replacement", f.legacy.removed.single().name)
            assertEquals(listOf("Server"), f.model.state.value.rows.map { it.name }); assertTrue(f.deletes.tryReceive().isFailure)
        }
    }
    @Test fun staleDialogsAndDetailsRejectOldRevisionEvenWithSameId() = runBlocking {
        Fixture().use { f ->
            f.loaded(); val old = f.target(); f.model.refresh(); f.loaded(listOf(item(name = "Changed")))
            assertNull(f.model.target(old.row.key, old.owner, old.revision)); f.model.delete(old)
            assertTrue(f.deletes.tryReceive().isFailure); assertEquals("Changed", f.target().row.name)
        }
    }
    @Test fun rejectedDeleteKeepsRowsAndAllowsOnlyExplicitRetry() = runBlocking {
        Fixture().use { f ->
            f.loaded(); f.model.delete(f.target()); f.delete().continuation.resumeWithException(MedicationScheduleRepository.Failure.Http(403))
            withTimeout(2000) { f.model.state.first { it.notice == MedicationScheduleViewModel.Notice.DELETE_FAILED } }
            assertEquals(2, f.model.state.value.rows.size); assertTrue(f.reads.tryReceive().isFailure)
            f.model.delete(f.target()); f.delete().continuation.resume(Unit); f.loaded(emptyList())
        }
    }
    @Test fun uncertainDeleteReconcilesWithGetWithoutRepeatingDelete() = runBlocking {
        for (failure in listOf(MedicationScheduleRepository.Failure.Network(IOException("lost")), MedicationScheduleRepository.Failure.Http(503), MedicationScheduleRepository.Failure.Http(408))) {
            Fixture().use { f ->
                f.loaded(); f.model.delete(f.target()); f.delete().continuation.resumeWithException(failure)
                val read = f.read(); assertTrue(f.model.state.value.loading)
                assertEquals(2, f.model.state.value.rows.size)
                read.continuation.resume(emptyList()); withTimeout(2000) { f.model.state.first { it.loaded } }
                assertEquals(MedicationScheduleViewModel.Notice.DELETE_UNCERTAIN, f.model.state.value.notice)
                assertTrue(f.deletes.tryReceive().isFailure); assertEquals(listOf("Legacy"), f.model.state.value.rows.map { it.name })
                f.model.refresh(); f.loaded(emptyList()); assertNull(f.model.state.value.notice)
            }
        }
    }
    @Test fun restorePendingDeleteRereadsWithoutSendingDeleteOrPersistingRows() = runBlocking {
        Fixture().use { f ->
            f.loaded(); f.model.delete(f.target()); val pending = f.delete()
            assertEquals(setOf("owner", "deleting"), f.saved.keys())
            Fixture(f.snapshot()).use { restored ->
                assertEquals(MedicationScheduleViewModel.Notice.DELETE_UNCERTAIN, restored.model.state.value.notice)
                restored.loaded(emptyList()); assertTrue(restored.deletes.tryReceive().isFailure)
            }
            pending.continuation.resume(Unit); f.loaded(emptyList())
        }
    }
    @Test fun sessionSwitchRejectsLateReadAndHidesLocalRows() = runBlocking {
        Fixture().use { f ->
            val old = f.read(); f.session.change("B"); val fresh = f.read()
            fresh.continuation.resume(listOf(item(name = "B"))); withTimeout(2000) { f.model.state.first { it.loaded } }
            old.continuation.resume(listOf(item(name = "A")))
            assertEquals("B", f.model.state.value.owner); assertEquals(listOf("B"), f.model.state.value.rows.map { it.name })
        }
    }
    @Test fun sessionChangeDuringDeleteDoesNotRefreshOrDeleteForNewOwner() = runBlocking {
        Fixture().use { f ->
            f.loaded(); val oldTarget = f.target(); f.model.delete(oldTarget); val pending = f.delete()
            f.session.change("B"); f.loaded(listOf(item(name = "B"))); pending.continuation.resume(Unit)
            assertTrue(f.reads.tryReceive().isFailure); f.model.delete(oldTarget); assertTrue(f.deletes.tryReceive().isFailure)
            assertEquals(listOf("B"), f.model.state.value.rows.map { it.name }); assertFalse(f.saved.contains("deleting"))
        }
    }
    @Test fun logoutIsCheckedSynchronouslyBeforeLocalAndServerActions() = runBlocking {
        Fixture().use { f ->
            f.loaded(); val target = f.target(true); f.session.id = null; f.model.delete(target)
            assertTrue(f.model.state.value.rows.isEmpty()); assertNull(f.model.state.value.owner)
            assertTrue(f.legacy.removed.isEmpty()); assertTrue(f.deletes.tryReceive().isFailure)
            f.model.refresh(); assertTrue(f.reads.tryReceive().isFailure)
        }
    }
    @Test fun loadFailureDoesNotHideLegacyAndExplicitRetryRecovers() = runBlocking {
        Fixture().use { f ->
            f.read().continuation.resumeWithException(MedicationScheduleRepository.Failure.Http(503))
            withTimeout(2000) { f.model.state.first { it.error != null } }
            assertEquals(listOf("Legacy"), f.model.state.value.rows.map { it.name }); assertFalse(f.model.state.value.loaded)
            f.model.refresh(); f.loaded(); assertNull(f.model.state.value.error)
        }
    }
    @Test fun clearedScopeRejectsLateReplyAndForeignSavedDeleteIsNotRestored() = runBlocking {
        val f = Fixture(); val pending = f.read(); f.close(); pending.continuation.resume(listOf(item()))
        assertFalse(f.model.state.value.loaded)
        Fixture(SavedStateHandle(mapOf("owner" to "B", "deleting" to true))).use { restored ->
            assertNull(restored.model.state.value.notice); restored.loaded(); assertTrue(restored.deletes.tryReceive().isFailure)
        }
    }
}
