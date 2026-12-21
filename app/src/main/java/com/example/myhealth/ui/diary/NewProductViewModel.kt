package com.example.myhealth.ui.diary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.models.FoodRequest
import com.example.myhealth.validation.DecimalInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NewProductViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: ProductSource,
    scope: CoroutineScope? = null,
) : ViewModel() {
    enum class Field { NAME, CALORIES, PROTEINS, FATS, CARBS }
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class UiState(
        val fields: Map<Field, String> = emptyMap(),
        val errors: Map<Field, String> = emptyMap(),
        val brand: ProductSource.Option? = null,
        val category: ProductSource.Option? = null,
        val loading: Set<ProductSource.Kind> = emptySet(),
        val submission: Submission = Submission.IDLE,
        val resultId: Int? = null,
        val sessionValid: Boolean = true,
    ) {
        val ready get() = brand != null && category != null && loading.isEmpty()
        val editable get() = sessionValid && submission != Submission.SAVING && submission != Submission.SUCCEEDED
        val canSave get() = editable && ready
    }
    private val workScope = scope ?: viewModelScope
    private val owner: String? = if (saved.contains("owner")) saved["owner"] else session.currentId()
    private val jobs = mutableListOf<Job>()
    private fun option(kind: ProductSource.Kind): ProductSource.Option? {
        val id = saved.get<Int>("${kind.name}Id") ?: return null
        val name = saved.get<String>("${kind.name}Name") ?: return null
        return ProductSource.Option(id, name)
    }
    private val mutableState = MutableStateFlow(UiState(
        fields = Field.entries.associateWith { saved.get<String>(it.name) ?: "" },
        brand = option(ProductSource.Kind.BRAND), category = option(ProductSource.Kind.CATEGORY),
        submission = saved.get<String>("submission")?.let { Submission.valueOf(it) }?.let {
            if (it == Submission.SAVING) Submission.UNCERTAIN else it
        } ?: Submission.IDLE,
        resultId = saved["result"], sessionValid = owner != null && owner == session.currentId(),
    ))
    val state = mutableState.asStateFlow()

    init {
        saved["owner"] = owner
        if (!state.value.sessionValid) invalidate() else retryOptions()
        workScope.launch { session.changes.collect { checkSession() } }
    }

    fun checkSession(): Boolean {
        if (!state.value.sessionValid) return false
        if (owner == null || owner != session.currentId()) { invalidate(); return false }
        return true
    }
    private fun invalidate() {
        mutableState.value = UiState(sessionValid = false)
        jobs.forEach { it.cancel() }
        Field.entries.forEach { saved.remove<String>(it.name) }
        ProductSource.Kind.entries.forEach { saved.remove<Int>("${it.name}Id"); saved.remove<String>("${it.name}Name") }
        saved.remove<Int>("result")
        saved["submission"] = Submission.IDLE.name
        mutableState.value = UiState(sessionValid = false)
    }
    private fun accept() = workScope.isActive && checkSession()

    fun edit(field: Field, value: String) {
        if (!checkSession() || !state.value.editable || state.value.fields[field] == value) return
        saved[field.name] = value
        mutableState.value = state.value.copy(fields = state.value.fields + (field to value), errors = state.value.errors - field)
    }
    fun select(kind: ProductSource.Kind, id: Int, name: String) {
        if (!checkSession() || !state.value.editable || state.value.loading.isNotEmpty() || id <= 0) return
        setOption(kind, ProductSource.Option(id, name))
    }
    private fun setOption(kind: ProductSource.Kind, option: ProductSource.Option) {
        saved["${kind.name}Id"] = option.id
        saved["${kind.name}Name"] = option.name
        mutableState.value = if (kind == ProductSource.Kind.BRAND) state.value.copy(brand = option)
            else state.value.copy(category = option)
    }
    fun retryOptions() {
        if (!checkSession() || !state.value.editable || state.value.loading.isNotEmpty()) return
        val missing = ProductSource.Kind.entries.filter {
            if (it == ProductSource.Kind.BRAND) state.value.brand == null else state.value.category == null
        }.toSet()
        mutableState.value = state.value.copy(loading = missing)
        missing.forEach { kind ->
            jobs += workScope.launch {
                try {
                    val option = source.initialOption(kind, owner!!)
                    if (accept()) setOption(kind, option)
                } catch (error: CancellationException) { throw error
                } catch (_: ProductRepository.Failure) { /* Missing option exposes retry after all loads finish. */
                } finally {
                    if (accept()) mutableState.value = state.value.copy(loading = state.value.loading - kind)
                }
            }
        }
    }
    fun save() {
        if (!checkSession() || !state.value.canSave) return
        val fields = state.value.fields
        val errors = mutableMapOf<Field, String>()
        val name = fields[Field.NAME].orEmpty().trim()
        if (name.isBlank()) errors[Field.NAME] = "required"
        fun number(field: Field, integer: Boolean = false): Double? = try {
            val text = fields[field].orEmpty()
            if (integer) DecimalInput.positiveInt(text).toDouble() else DecimalInput.parse(text, true)
        } catch (error: IllegalArgumentException) { errors[field] = error.message.orEmpty(); null }
        val calories = number(Field.CALORIES, true)
        val proteins = number(Field.PROTEINS)
        val fats = number(Field.FATS)
        val carbs = number(Field.CARBS)
        mutableState.value = state.value.copy(errors = errors.toMap())
        if (errors.isNotEmpty()) return
        val body = FoodRequest(name, "", proteins!!, fats!!, carbs!!, calories!!.toInt(),
            state.value.brand!!.id, state.value.category!!.id)
        submitState(Submission.SAVING)
        jobs += workScope.launch {
            try {
                val id = source.create(body, owner!!)
                if (accept()) {
                    saved["result"] = id
                    mutableState.value = state.value.copy(resultId = id)
                    submitState(Submission.SUCCEEDED)
                }
            } catch (error: CancellationException) { throw error
            } catch (_: ProductRepository.Failure) { if (accept()) submitState(Submission.FAILED) }
        }
    }
    private fun submitState(submission: Submission) {
        saved["submission"] = submission.name
        mutableState.value = state.value.copy(submission = submission)
    }
}
