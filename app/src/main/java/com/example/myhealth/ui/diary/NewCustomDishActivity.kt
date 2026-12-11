package com.example.myhealth.ui.diary

import android.content.Intent
import android.os.Bundle
import android.view.View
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
    private var pendingOptions = 0
    private var saving = false
    private val optionPages = mutableListOf<com.example.myhealth.ui.paging.PagedCollection<*>>()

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
        if (savedInstanceState?.containsKey("brandId") == true) {
            brands = listOf(BrandResponse.Member().apply { id = savedInstanceState.getInt("brandId"); name = savedInstanceState.getString("brandName") })
        }
        if (savedInstanceState?.containsKey("categoryId") == true) {
            categories = listOf(CategoryResponse.Member().apply { id = savedInstanceState.getInt("categoryId"); name = savedInstanceState.getString("categoryName") })
        }
        binding.brandSpinner.setOnClickListener { startActivityForResult(Intent(this, com.example.myhealth.ui.paging.OptionPickerActivity::class.java).putExtra("collection", "brand"), 201) }
        binding.categorySpinner.setOnClickListener { startActivityForResult(Intent(this, com.example.myhealth.ui.paging.OptionPickerActivity::class.java).putExtra("collection", "category"), 202) }
        loadOptions()
        binding.saveNewCustomDish.setOnClickListener { saveDish() }
        binding.retryOptions.setOnClickListener { loadOptions() }
    }

    private fun loadOptions() {
        if (pendingOptions > 0 || saving) return
        // Keep successful lists and their selection when retrying the failed request.
        pendingOptions = (if (brands.isEmpty()) 1 else 0) + (if (categories.isEmpty()) 1 else 0)
        updateFormState()
        if (brands.isEmpty()) {
            val pages = com.example.myhealth.ui.paging.PagedCollection("brand", BrandResponse.Member::class.java) { result ->
                if (!result.loading) { brands = result.rows.take(1); optionFinished() }
            }
            optionPages.add(pages)
            pages.reset(emptyMap())
        }
        if (categories.isEmpty()) {
            val pages = com.example.myhealth.ui.paging.PagedCollection("category", CategoryResponse.Member::class.java) { result ->
                if (!result.loading) { categories = result.rows.take(1); optionFinished() }
            }
            optionPages.add(pages)
            pages.reset(emptyMap())
        }
    }

    private fun optionFinished() {
        pendingOptions--
        updateFormState()
    }

    private fun updateFormState() {
        binding.brandSpinner.text = brands.firstOrNull()?.name ?: getString(R.string.choose_option)
        binding.categorySpinner.text = categories.firstOrNull()?.name ?: getString(R.string.choose_option)
        val loading = pendingOptions > 0
        val ready = brands.isNotEmpty() && categories.isNotEmpty()
        binding.optionsProgress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.optionsStatus.visibility = if (loading || !ready) View.VISIBLE else View.GONE
        binding.optionsStatus.setText(if (loading) R.string.food_options_loading else R.string.food_options_failed)
        binding.retryOptions.visibility = if (!loading && !ready) View.VISIBLE else View.GONE
        binding.brandSpinner.isEnabled = !loading && !saving && brands.isNotEmpty()
        binding.categorySpinner.isEnabled = !loading && !saving && categories.isNotEmpty()
        binding.saveNewCustomDish.isEnabled = !loading && !saving && ready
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
        if (saving || pendingOptions > 0 || brands.isEmpty() || categories.isEmpty()) return
        val name = binding.nameDish.text.toString().trim()
        binding.nameDish.error = if (name.isBlank()) getString(R.string.required_field) else null
        val calories = number(binding.caloriesInput, true)
        val proteins = number(binding.proteinsInput)
        val fats = number(binding.fatsInput)
        val carbs = number(binding.carbsInput)
        if (name.isBlank() || calories == null || proteins == null || fats == null || carbs == null) return
        val brand = brands.firstOrNull() ?: return
        val category = categories.firstOrNull() ?: return
        saving = true
        updateFormState()
        enqueue(ApiClient.getApiService().createFood(token,
            FoodRequest(name, "", proteins, fats, carbs, calories.toInt(), brand.id, category.id)), {
                saving = false
                updateFormState()
                Toast.makeText(this, R.string.request_failed, Toast.LENGTH_LONG).show()
            }) { food ->
            // Return to the existing picker so its meal type and activity result chain survive.
            setResult(RESULT_OK, Intent().putExtra("food_id", food.id))
            finish()
        }
    }

    private fun <T> enqueue(call: Call<T>, failure: () -> Unit, success: (T) -> Unit) {
        calls.add(call)
        call.enqueue(object : Callback<T> {
            override fun onResponse(call: Call<T>, response: Response<T>) {
                calls.remove(call)
                if (isFinishing || isDestroyed) return
                val body = response.body()
                if (response.isSuccessful && body != null) success(body) else failure()
            }
            override fun onFailure(call: Call<T>, error: Throwable) {
                calls.remove(call)
                if (!call.isCanceled && !isFinishing && !isDestroyed) failure()
            }
        })
    }

    @Deprecated("Compatibility with the existing result chain")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val id = data.getIntExtra("id", 0)
        val name = data.getStringExtra("name") ?: return
        if (id <= 0) return
        if (requestCode == 201) brands = listOf(BrandResponse.Member().apply { this.id = id; this.name = name })
        if (requestCode == 202) categories = listOf(CategoryResponse.Member().apply { this.id = id; this.name = name })
        updateFormState()
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        brands.firstOrNull()?.let { state.putInt("brandId", it.id); state.putString("brandName", it.name) }
        categories.firstOrNull()?.let { state.putInt("categoryId", it.id); state.putString("categoryName", it.name) }
    }

    override fun onDestroy() {
        calls.toList().forEach { it.cancel() }
        optionPages.forEach { it.cancel() }
        super.onDestroy()
    }
}
