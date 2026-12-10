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

class AddMealActivity : AppCompatActivity() {
    private lateinit var binding: AddMealBinding
    private lateinit var adapter: DishAdapter
    private lateinit var pages: com.example.myhealth.ui.paging.PagedCollection<FoodItem>
    private val searchHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val search = Runnable { pages.search(binding.etSearch.text.toString()) }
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
        val bar = com.example.myhealth.ui.paging.PagingBar.below(binding.rvDishes)
        pages = com.example.myhealth.ui.paging.PagedCollection("food", FoodItem::class.java) { state ->
            bar.render(state)
            adapter.setData(state.rows)
            binding.rvDishes.scrollToPosition(0)
        }
        bar.bind(pages)
        binding.foodProgress.visibility = View.GONE
        binding.foodStatus.visibility = View.GONE
        binding.retryFood.visibility = View.GONE
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { searchHandler.removeCallbacks(search); searchHandler.postDelayed(search, 300) }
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

    private fun loadFoodList() { pages.search(binding.etSearch.text.toString()) }

    override fun onDestroy() {
        searchHandler.removeCallbacksAndMessages(null)
        pages.cancel()
        super.onDestroy()
    }
}
