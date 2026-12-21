package com.example.myhealth.ui.notification

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.network.ApiClient
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import kotlinx.coroutines.launch

class AddLsDiaryActivity : AppCompatActivity() {
    private lateinit var model: MedicationEntryViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val repository = MedicationEntryRepository()
                // Old callers have no owner extra. Bind them once; never replace a catalog owner.
                val owner = if (intent.hasExtra(AddLsListActivity.EXTRA_OWNER))
                    intent.getStringExtra(AddLsListActivity.EXTRA_OWNER) else ApiClient.loginSessionId()
                @Suppress("UNCHECKED_CAST")
                return MedicationEntryViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)), repository::save,
                    intent.getIntExtra("medicine_id", 0), intent.getStringExtra("medicine_name"),
                    intent.getStringExtra("medicine_description"), intent.getStringExtra("time_of_day"), owner) as T
            }
        })[MedicationEntryViewModel::class.java]
        setContent { MyHealthComposeTheme { MedicationEntryScreen(model.state.collectAsStateWithLifecycle().value, model::save) } }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (isFinishing || isDestroyed) return@collect
                    when {
                        !state.sessionValid -> closeWithMessage(R.string.product_session_changed)
                        state.entry == null -> closeWithMessage(R.string.medication_invalid_data)
                        state.submission == MedicationEntryViewModel.Submission.SUCCEEDED -> {
                            if (model.pendingResult() != null) {
                                setResult(RESULT_OK)
                                model.resultHandled()
                                Toast.makeText(this@AddLsDiaryActivity, R.string.medication_added, Toast.LENGTH_SHORT).show()
                            }
                            finish()
                        }
                    }
                }
            }
        }
    }

    private fun closeWithMessage(message: Int) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

}
