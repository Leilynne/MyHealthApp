package com.example.myhealth.ui.diary

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.myhealth.R
import com.example.myhealth.databinding.AddMealBinding
import com.example.myhealth.models.FoodItem
import com.example.myhealth.models.FoodListResponse
import com.example.myhealth.network.ApiClient
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

class AddMealActivity : AppCompatActivity() {
    private lateinit var binding: AddMealBinding
    private lateinit var adapter: DishAdapter
    private var foods = emptyList<FoodItem>()
    private var loading: Call<FoodListResponse>? = null
    private var mealType: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        binding = AddMealBinding.inflate(layoutInflater)
        setContentView(binding.root)
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root).isAppearanceLightStatusBars =
            resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK !=
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        mealType = intent.getStringExtra("meal_type")
        adapter = DishAdapter(this) { food -> openPortion(food.id) }
        binding.rvDishes.layoutManager = LinearLayoutManager(this)
        binding.rvDishes.adapter = adapter
        binding.toAddDish.setOnClickListener {
            startActivityForResult(Intent(this, NewCustomDishActivity::class.java), 103)
        }
        binding.retryFood.setOnClickListener { loadFoodList() }
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { filter() }
            override fun afterTextChanged(s: Editable?) {}
        })
        loadFoodList()
    }

    private fun openPortion(id: Int) {
        startActivityForResult(Intent(this, AddDishDiaryActivity::class.java)
            .putExtra("food_id", id).putExtra("meal_type", mealType)
            .putExtra(DiaryDates.EXTRA_DATE, intent.getStringExtra(DiaryDates.EXTRA_DATE)), 102)
    }

    @Deprecated("Activity result compatibility with existing diary")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == 102) { setResult(RESULT_OK); finish() }
        if (requestCode == 103) {
            loadFoodList()
            val id = data?.getIntExtra("food_id", -1) ?: -1
            if (id > 0) openPortion(id)
        }
    }

    private fun filter() {
        val query = binding.etSearch.text.toString().trim()
        val matches = foods.filter { it.name.contains(query, ignoreCase = true) }
        adapter.setData(matches)
        binding.foodStatus.text = if (matches.isEmpty()) getString(R.string.food_empty)
            else getString(R.string.food_count, matches.size)
    }

    private fun loadFoodList() {
        loading?.cancel()
        binding.foodProgress.visibility = View.VISIBLE
        binding.retryFood.visibility = View.GONE
        binding.foodStatus.setText(R.string.loading_food)
        val token = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE).getString("auth_token", "")
        val call = ApiClient.getApiService().getAllFood("Bearer $token")
        loading = call
        call.enqueue(object : Callback<FoodListResponse> {
            override fun onResponse(call: Call<FoodListResponse>, response: Response<FoodListResponse>) {
                if (call !== loading || isDestroyed || isFinishing) return
                binding.foodProgress.visibility = View.GONE
                if (response.isSuccessful && response.body() != null) {
                    foods = response.body()!!.member.orEmpty()
                    filter()
                } else failed()
            }
            override fun onFailure(call: Call<FoodListResponse>, error: Throwable) {
                if (!call.isCanceled && call === loading && !isDestroyed && !isFinishing) failed()
            }
        })
    }

    private fun failed() {
        binding.foodProgress.visibility = View.GONE
        binding.foodStatus.setText(R.string.request_failed)
        binding.retryFood.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        loading?.cancel()
        super.onDestroy()
    }
}
