package com.example.myhealth.ui.diary

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.network.SessionScope

class AddMealActivity : AppCompatActivity() {
    private lateinit var model: FoodCatalogViewModel
    private var pendingSession: String? = null
    private var mealType: String? = null

    private val createProduct = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (acceptResult(result.resultCode)) {
            model.productCreated()
            val id = result.data?.getIntExtra("food_id", -1) ?: -1
            if (id > 0) openPortion(id)
        }
    }
    private val addPortion = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (acceptResult(result.resultCode)) { setResult(RESULT_OK); finish() }
    }
    private fun acceptResult(resultCode: Int): Boolean {
        val expectedSession = pendingSession
        pendingSession = null
        return model.checkSession() && expectedSession == model.state.value.sessionId && resultCode == RESULT_OK
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        mealType = intent.getStringExtra("meal_type")
        val preferences = getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val repository = FoodCatalogRepository()
                @Suppress("UNCHECKED_CAST")
                return FoodCatalogViewModel(extras.createSavedStateHandle(), PreferencesCatalogSession(preferences),
                    { query, page, session -> repository.search(query, page, SessionScope(session)) }) as T
            }
        })[FoodCatalogViewModel::class.java]
        pendingSession = savedInstanceState?.getString("pendingCatalogSession")
        setContent {
            MyHealthComposeTheme {
                val state = model.state.collectAsStateWithLifecycle().value
                FoodCatalogScreen(state, model::setQuery, model::previous, model::next, model::retry,
                    onCreate = {
                        if (model.checkSession()) {
                            pendingSession = model.state.value.sessionId
                            createProduct.launch(Intent(this, NewCustomDishActivity::class.java))
                        }
                    },
                    onSelect = { id -> if (model.select(id, state) != null) openPortion(id) })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.checkSession()
    }

    private fun openPortion(id: Int) {
        pendingSession = model.state.value.sessionId
        addPortion.launch(Intent(this, AddDishDiaryActivity::class.java)
            .putExtra("food_id", id).putExtra("meal_type", mealType)
            .putExtra(DiaryDates.EXTRA_DATE, intent.getStringExtra(DiaryDates.EXTRA_DATE)))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pendingCatalogSession", pendingSession)
        super.onSaveInstanceState(outState)
    }
}
