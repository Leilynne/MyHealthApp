package com.example.myhealth.ui.diary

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

class FoodCatalogViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val search: suspend (String, Int, String) -> FoodCatalogRepository.Page,
    scope: CoroutineScope? = null,
) : ViewModel() {
    data class Item(val id: Int, val name: String)
    data class UiState(
        val query: String = "",
        val page: Int = 1,
        val items: List<Item> = emptyList(),
        val total: Int = 0,
        val loading: Boolean = false,
        val error: FoodCatalogRepository.Failure? = null,
        val sessionId: String? = null,
    ) {
        val hasNext: Boolean get() = page.toLong() * FoodCatalogRepository.PAGE_SIZE < total
    }

    private val workScope = scope ?: viewModelScope
    private var owner = session.currentId()
    private var generation = 0L
    private var request: Job? = null
    private val restored = !saved.contains("session") || saved.get<String>("session") == owner
    private val mutableState = MutableStateFlow(UiState(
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
            mutableState.value = UiState(sessionId = current)
            persist()
            load()
            return false
        }
        return current != null
    }

    fun setQuery(query: String) {
        if (!checkSession() || state.value.query == query) return
        mutableState.value = UiState(query = query, sessionId = owner)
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

    /** Reject a click captured from an older composition, query, page or account. */
    fun select(id: Int, shown: UiState): Item? {
        if (!checkSession() || shown !== state.value || shown.loading || shown.error != null) return null
        return shown.items.find { it.id == id }
    }

    fun productCreated() {
        if (checkSession()) changePage(1)
    }

    private fun changePage(page: Int) {
        mutableState.value = state.value.copy(page = page)
        persist()
        load()
    }

    private fun persist() {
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
        mutableState.value = state.value.copy(items = emptyList(), loading = true, error = null)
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
                            ((result.total.toLong() + FoodCatalogRepository.PAGE_SIZE - 1) /
                                FoodCatalogRepository.PAGE_SIZE).toInt()))
                        mutableState.value = state.value.copy(page = page, total = result.total)
                        persist()
                        continue
                    }
                    mutableState.value = state.value.copy(
                        page = page,
                        items = Collections.unmodifiableList(result.items.map { Item(it.id, it.name) }),
                        total = result.total, loading = false, error = null,
                    )
                    persist()
                    break
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: FoodCatalogRepository.Failure) {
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
