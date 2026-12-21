package com.example.myhealth.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.ui.diary.CatalogSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val session: CatalogSession,
    private val source: ProfileSource,
    scope: CoroutineScope? = null,
) : ViewModel() {
    data class UiState(
        val sessionId: String?, val profile: ProfileSource.Profile? = null,
        val loading: Boolean = false, val error: ProfileRepository.Failure? = null,
    ) {
        val canEdit get() = sessionId != null && profile != null && !loading && error == null
    }
    private val workScope = scope ?: viewModelScope
    private var readJob: Job? = null
    private var generation = 0L
    private val mutableState = MutableStateFlow(UiState(session.currentId()))
    val state = mutableState.asStateFlow()
    init { refresh(); workScope.launch { session.changes.collect { checkSession() } } }
    fun checkSession(): Boolean {
        val owner = session.currentId()
        if (owner != state.value.sessionId) {
            generation++; readJob?.cancel()
            mutableState.value = UiState(owner)
            if (owner != null) refresh()
            return false
        }
        return owner != null
    }
    fun refresh() {
        if (!checkSession()) return
        readJob?.cancel()
        val revision = ++generation
        val owner = state.value.sessionId!!
        mutableState.value = state.value.copy(loading = true, error = null)
        readJob = workScope.launch {
            try {
                val profile = source.load(owner)
                if (accept(owner, revision)) mutableState.value = state.value.copy(profile = profile, loading = false)
            } catch (error: CancellationException) { throw error
            } catch (error: ProfileRepository.Failure) {
                if (accept(owner, revision)) mutableState.value = state.value.copy(loading = false, error = error)
            }
        }
    }
    fun retry() { if (checkSession() && !state.value.loading) refresh() }
    private fun accept(owner: String, revision: Long) =
        workScope.isActive && checkSession() && state.value.sessionId == owner && generation == revision
    fun authorize(account: String?, editing: Boolean = false): Boolean =
        checkSession() && account == state.value.sessionId && (!editing || state.value.canEdit)
}
