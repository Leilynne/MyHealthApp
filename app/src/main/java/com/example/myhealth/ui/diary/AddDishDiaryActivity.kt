package com.example.myhealth.ui.diary

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import kotlinx.coroutines.launch

class AddDishDiaryActivity : AppCompatActivity() {
    private lateinit var model: PortionViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return PortionViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)), PortionRepository(),
                    intent.getIntExtra("food_id", -1), intent.getStringExtra("meal_type"),
                    intent.getStringExtra(DiaryDates.EXTRA_DATE)) as T
            }
        })[PortionViewModel::class.java]
        setContent {
            MyHealthComposeTheme {
                PortionScreen(model.state.collectAsStateWithLifecycle().value,
                    model::edit, model::retryFood, model::save)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (isFinishing) return@collect
                    when {
                        !state.sessionValid -> {
                            Toast.makeText(this@AddDishDiaryActivity, R.string.product_session_changed, Toast.LENGTH_LONG).show()
                            finish()
                        }
                        state.meal == null -> {
                            Toast.makeText(this@AddDishDiaryActivity, R.string.portion_invalid_context, Toast.LENGTH_LONG).show()
                            finish()
                        }
                        state.submission == PortionViewModel.Submission.SUCCEEDED -> {
                            setResult(RESULT_OK)
                            Toast.makeText(this@AddDishDiaryActivity, R.string.portion_added, Toast.LENGTH_SHORT).show()
                            finish()
                        }
                    }
                }
            }
        }
    }
}
