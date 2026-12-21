package com.example.myhealth.ui.paging

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.myhealth.network.ApiClient
import com.example.myhealth.network.ApiService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reference data only. The existing loader owns pagination, cancellation and response parsing. */
class OptionPickerViewModel(saved: SavedStateHandle, initialCollection: String?, api: ApiService = ApiClient.getApiService()) : ViewModel() {
    data class UiState(val rows: List<OptionPickerActivity.Option> = emptyList(), val page: Int = 1,
        val total: Int = 0, val loading: Boolean = false, val failed: Boolean = false, val revision: Long = 0) {
        val hasNext get() = page.toLong() * PagedCollection.PAGE_SIZE < total
    }
    val collection: String? = (if(saved.contains("collection")) saved.get<String>("collection") else initialCollection)
        ?.takeIf {it == "brand" || it == "category"}
    private val mutableState = MutableStateFlow(UiState(page = (saved.get<Int>("page") ?: 1).coerceAtLeast(1)))
    val state = mutableState.asStateFlow()
    private var closed = false
    private var selected = false
    private val pages: PagedCollection<OptionPickerActivity.Option>? = collection?.let {kind ->
        PagedCollection(api,kind,OptionPickerActivity.Option::class.java) {loaded ->
            if(!closed) {
                saved["page"] = loaded.page
                mutableState.value = UiState(loaded.rows,loaded.page,loaded.total,loaded.loading,loaded.failed,state.value.revision+1)
            }
        }
    }
    init {
        saved["collection"] = collection
        pages?.reset(emptyMap(), state.value.page)
    }
    fun previous() {if(!closed && !selected) pages?.previous()}
    fun next() {if(!closed && !selected && !state.value.failed) pages?.next()}
    fun retry() {if(!closed && !selected && !state.value.loading && state.value.failed) pages?.refresh()}
    fun select(index: Int, revision: Long): OptionPickerActivity.Option? {
        val snapshot=state.value
        if(closed || selected || snapshot.loading || snapshot.failed || snapshot.revision != revision) return null
        return snapshot.rows.getOrNull(index)?.also {selected=true}
    }
    override fun onCleared() {closed=true;pages?.cancel()}
}
