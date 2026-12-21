package com.example.myhealth.ui.notification

import com.example.myhealth.ui.diary.CatalogSession

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.Collections
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

class MedicineCatalogViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val search: suspend (String, Int, String) -> MedicineCatalogRepository.Page,
    scope: CoroutineScope? = null,
    initialSlot: String? = null,
) : ViewModel() {
    data class Selection(val item: MedicineCatalogRepository.Item, val slot: String?, val sessionId: String)
    data class UiState(
        val slot: String? = null,
        val revision: Long = 0,
        val query: String = "",
        val page: Int = 1,
        val items: List<MedicineCatalogRepository.Item> = emptyList(),
        val total: Int = 0,
        val loading: Boolean = false,
        val error: MedicineCatalogRepository.Failure? = null,
        val sessionId: String? = null,
    ) {
        val hasNext: Boolean get() = page.toLong() * MedicineCatalogRepository.PAGE_SIZE < total
    }

    private val workScope = scope ?: viewModelScope
    private var owner = session.currentId()
    private val slot: String? = if (saved.contains("slot")) saved["slot"] else initialSlot
    private var generation = 0L
    private var request: Job? = null
    private val restored = !saved.contains("session") || saved.get<String>("session") == owner
    private val mutableState = MutableStateFlow(UiState(
        slot = slot,
        query = if (restored) saved["query"] ?: "" else "",
        page = if (restored) (saved.get<Int>("page") ?: 1).coerceAtLeast(1) else 1,
        sessionId = owner,
    ))
    val state = mutableState.asStateFlow()

    init {
        persist()
        load()
        workScope.launch { session.changes.collect { checkSession() } }
    }

    /** Also checked synchronously before actions and after responses, without waiting for the observer. */
    fun checkSession(): Boolean {
        val current = session.currentId()
        if (current != owner) {
            owner = current
            generation++
            request?.cancel()
            mutableState.value = UiState(slot = slot, revision = generation, sessionId = current)
            persist()
            load()
            return false
        }
        return current != null
    }

    fun setQuery(query: String) {
        if (!checkSession() || state.value.query == query) return
        mutableState.value = UiState(slot = slot, query = query, sessionId = owner)
        persist()
        load(debounce = true)
    }

    fun previous() {
        if (!checkSession()) return
        val current = state.value
        if (!current.loading && current.page > 1) changePage(current.page - 1)
    }

    fun next() {
        if (!checkSession()) return
        val current = state.value
        if (!current.loading && current.error == null && current.hasNext) changePage(current.page + 1)
    }

    fun retry() {
        if (checkSession() && !state.value.loading) load()
    }

    fun refresh() {
        if (checkSession()) load()
    }

    fun select(id: Int, expectedSession: String?, revision: Long): Selection? {
        if (!checkSession()) return null
        val current = state.value
        if (expectedSession != owner || revision != current.revision || current.loading || current.error != null) return null
        val item = current.items.find { it.id == id } ?: return null
        return Selection(item, slot, owner!!)
    }

    private fun changePage(page: Int) {
        mutableState.value = state.value.copy(page = page)
        persist()
        load()
    }

    private fun persist() {
        saved["slot"] = slot
        saved["query"] = state.value.query
        saved["page"] = state.value.page
        saved["session"] = owner
    }

    private fun load(debounce: Boolean = false) {
        val id = ++generation
        request?.cancel()
        val account = owner ?: return
        val query = state.value.query
        var page = state.value.page
        mutableState.value = state.value.copy(revision = id, items = emptyList(), loading = true, error = null)
        request = workScope.launch {
            if (debounce) delay(300)
            try {
                while (true) {
                    // Do not issue a queued request under a different account.
                    if (!accept(id, account)) return@launch
                    val result = search(query, page, account)
                    if (!accept(id, account)) return@launch
                    if (result.items.isEmpty() && page > 1) {
                        page = minOf(page - 1, maxOf(1,
                            ((result.total.toLong() + MedicineCatalogRepository.PAGE_SIZE - 1) /
                                MedicineCatalogRepository.PAGE_SIZE).toInt()))
                        mutableState.value = state.value.copy(page = page, total = result.total)
                        persist()
                        continue
                    }
                    mutableState.value = state.value.copy(
                        page = page,
                        items = Collections.unmodifiableList(result.items.toList()),
                        total = result.total, loading = false, error = null,
                    )
                    persist()
                    break
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: MedicineCatalogRepository.Failure) {
                if (accept(id, account)) mutableState.value = state.value.copy(loading = false, error = error)
            }
        }
    }

    private fun accept(id: Long, account: String): Boolean {
        if (!workScope.isActive) return false
        if (session.currentId() != owner) {
            checkSession()
            return false
        }
        return id == generation && account == owner
    }
}
