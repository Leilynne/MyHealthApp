package com.example.myhealth.ui.diary

import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.myhealth.R
import com.example.myhealth.databinding.NewCustomDishBinding
import com.example.myhealth.models.*
import com.example.myhealth.network.ApiClient
import com.example.myhealth.validation.DecimalInput
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class NewCustomDishActivity : AppCompatActivity() {
    private lateinit var binding: NewCustomDishBinding
    private var brands = emptyList<BrandResponse.Member>()
    private var categories = emptyList<CategoryResponse.Member>()
    private val calls = mutableListOf<Call<*>>()
    private lateinit var token: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = NewCustomDishBinding.inflate(layoutInflater)
        setContentView(binding.root)
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars =
            resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK !=
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        val auth = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE).getString("auth_token", null)
        if (auth.isNullOrBlank()) { finish(); return }
        token = "Bearer $auth"
        binding.saveNewCustomDish.isEnabled = false
        loadOptions()
        binding.saveNewCustomDish.setOnClickListener { saveDish() }
        binding.retryOptions.setOnClickListener { loadOptions() }
    }

    private fun loadOptions() {
        binding.retryOptions.visibility = android.view.View.GONE
        enqueue(ApiClient.getApiService().getBrands(token)) { response ->
            brands = response.member.orEmpty()
            binding.brandSpinner.adapter = options(brands.map { it.name })
            optionsReady()
        }
        enqueue(ApiClient.getApiService().getCategories(token)) { response ->
            categories = response.member.orEmpty()
            binding.categorySpinner.adapter = options(categories.map { it.name })
            optionsReady()
        }
    }

    private fun options(names: List<String>) = ArrayAdapter(this,
        android.R.layout.simple_spinner_item, names).apply {
        setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
    }

    private fun optionsReady() {
        binding.saveNewCustomDish.isEnabled = brands.isNotEmpty() && categories.isNotEmpty()
        if (!binding.saveNewCustomDish.isEnabled) binding.retryOptions.visibility = android.view.View.VISIBLE
    }

    private fun number(field: EditText, integer: Boolean = false): Double? = try {
        field.error = null
        if (integer) DecimalInput.positiveInt(field.text.toString()).toDouble()
        else DecimalInput.parse(field.text.toString(), true)
    } catch (error: IllegalArgumentException) {
        field.error = error.message
        null
    }

    private fun saveDish() {
        val name = binding.nameDish.text.toString().trim()
        binding.nameDish.error = if (name.isBlank()) getString(R.string.required_field) else null
        val calories = number(binding.caloriesInput, true)
        val proteins = number(binding.proteinsInput)
        val fats = number(binding.fatsInput)
        val carbs = number(binding.carbsInput)
        if (name.isBlank() || calories == null || proteins == null || fats == null || carbs == null) return
        val brand = brands.getOrNull(binding.brandSpinner.selectedItemPosition) ?: return
        val category = categories.getOrNull(binding.categorySpinner.selectedItemPosition) ?: return
        binding.saveNewCustomDish.isEnabled = false
        enqueue(ApiClient.getApiService().createFood(token,
            FoodRequest(name, "", proteins, fats, carbs, calories.toInt(), brand.id, category.id))) { food ->
            // Return to the existing picker so its meal type and activity result chain survive.
            setResult(RESULT_OK, Intent().putExtra("food_id", food.id))
            finish()
        }
    }

    private fun <T> enqueue(call: Call<T>, success: (T) -> Unit) {
        calls.add(call)
        call.enqueue(object : Callback<T> {
            override fun onResponse(call: Call<T>, response: Response<T>) {
                calls.remove(call)
                if (isFinishing || isDestroyed) return
                val body = response.body()
                if (response.isSuccessful && body != null) success(body) else failed()
            }
            override fun onFailure(call: Call<T>, error: Throwable) {
                calls.remove(call)
                if (!call.isCanceled && !isFinishing && !isDestroyed) failed()
            }
        })
    }

    private fun failed() {
        optionsReady()
        Toast.makeText(this, R.string.request_failed, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        calls.toList().forEach { it.cancel() }
        super.onDestroy()
    }
}
