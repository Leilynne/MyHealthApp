package com.example.myhealth.ui.diary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myhealth.models.FoodItem
import com.example.myhealth.validation.DecimalInput
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PortionViewModel(
    private val saved: SavedStateHandle,
    private val session: CatalogSession,
    private val source: PortionSource,
    foodId: Int,
    mealType: String?,
    date: String?,
    scope: CoroutineScope? = null,
    today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {
    data class Meal(val foodId: Int, val type: String, val date: LocalDate)
    data class Nutrition(val calories: Double, val proteins: Double, val fats: Double, val carbs: Double)
    enum class Submission { IDLE, SAVING, FAILED, UNCERTAIN, SUCCEEDED }
    data class UiState(
        val meal: Meal? = null,
        val input: String = "",
        val grams: Int? = null,
        val food: PortionSource.Food? = null,
        val nutrition: Nutrition? = null,
        val loading: Boolean = false,
        val loadError: PortionRepository.Failure? = null,
        val submission: Submission = Submission.IDLE,
        val sessionValid: Boolean = true,
    ) {
        val editable get() = sessionValid && meal != null && submission != Submission.SAVING && submission != Submission.SUCCEEDED
        val canSave get() = editable && !loading && food != null && grams != null
    }
    private val workScope = scope ?: viewModelScope
    private val owner: String? = if (saved.contains("owner")) saved["owner"] else session.currentId()
    private val jobs = mutableListOf<Job>()
    private val meal = runCatching {
        val id = saved.get<Int>("foodId") ?: foodId
        val type = saved.get<String>("mealType") ?: mealType
        val day = LocalDate.parse(saved.get<String>("date") ?: date ?: today().toString())
        require(id > 0 && type in setOf("breakfast", "lunch", "dinner"))
        Meal(id, type!!, day)
    }.getOrNull()
    private val mutableState = MutableStateFlow(UiState(
        meal = meal, input = saved["input"] ?: "",
        submission = saved.get<String>("submission")?.let { Submission.valueOf(it) }?.let {
            if (it == Submission.SAVING) Submission.UNCERTAIN else it
        } ?: Submission.IDLE,
        sessionValid = owner != null && owner == session.currentId(),
    ))
    val state = mutableState.asStateFlow()

    init {
        saved["owner"] = owner
        meal?.let { saved["foodId"] = it.foodId; saved["mealType"] = it.type; saved["date"] = it.date.toString() }
        if (!state.value.sessionValid) invalidate() else {
            recalculate()
            if (state.value.submission != Submission.SUCCEEDED) retryFood()
        }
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
        listOf("input", "foodId", "mealType", "date", "submission").forEach { saved.remove<Any>(it) }
    }
    private fun accept() = workScope.isActive && checkSession()
    fun edit(input: String) {
        if (!checkSession() || !state.value.editable || input == state.value.input) return
        saved["input"] = input
        mutableState.value = state.value.copy(input = input)
        recalculate()
    }
    private fun recalculate() {
        val grams = try { DecimalInput.positiveInt(state.value.input) } catch (_: IllegalArgumentException) { null }
        val nutrition = state.value.food?.takeIf { grams != null }?.let { food ->
            val dto = FoodItem().apply {
                calories = food.calories; proteins = food.proteins; fats = food.fats; carbohydrates = food.carbs
            }
            val totals = NutritionTotals.portion(dto, grams!!.toDouble())
            Nutrition(totals.calories, totals.proteins, totals.fats, totals.carbohydrates)
        }
        mutableState.value = state.value.copy(grams = grams, nutrition = nutrition)
    }
    fun retryFood() {
        if (!checkSession() || !state.value.editable || state.value.loading) return
        mutableState.value = state.value.copy(loading = true, loadError = null)
        jobs += workScope.launch {
            try {
                val food = source.food(meal!!.foodId, owner!!)
                if (accept()) {
                    mutableState.value = state.value.copy(food = food, loading = false)
                    recalculate()
                }
            } catch (error: CancellationException) { throw error
            } catch (error: PortionRepository.Failure) {
                if (accept()) mutableState.value = state.value.copy(loading = false, loadError = error)
            }
        }
    }
    fun save() {
        if (!checkSession() || !state.value.canSave) return
        val context = state.value.meal!!
        val body = AddFoodIntakeRequest(context.type, context.foodId, state.value.grams!!, context.date.toString())
        setSubmission(Submission.SAVING)
        jobs += workScope.launch {
            try {
                source.save(body, owner!!)
                if (accept()) setSubmission(Submission.SUCCEEDED)
            } catch (error: CancellationException) { throw error
            } catch (_: PortionRepository.Failure) { if (accept()) setSubmission(Submission.FAILED) }
        }
    }
    private fun setSubmission(value: Submission) {
        saved["submission"] = value.name
        mutableState.value = state.value.copy(submission = value)
    }
}
