package com.example.myhealth.ui.diary

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.ui.paging.OptionPickerActivity
import kotlinx.coroutines.launch

class NewCustomDishActivity : AppCompatActivity() {
    private lateinit var model: NewProductViewModel
    private val brandPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) select(ProductSource.Kind.BRAND, it.data)
    }
    private val categoryPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) select(ProductSource.Kind.CATEGORY, it.data)
    }
    private fun select(kind: ProductSource.Kind, data: Intent?) {
        val name = data?.getStringExtra("name") ?: return
        model.select(kind, data.getIntExtra("id", 0), name)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return NewProductViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)), ProductRepository()) as T
            }
        })[NewProductViewModel::class.java]
        setContent {
            MyHealthComposeTheme {
                NewProductScreen(model.state.collectAsStateWithLifecycle().value, model::edit,
                    onBrand = { if (model.checkSession() && model.state.value.editable) brandPicker.launch(picker("brand")) },
                    onCategory = { if (model.checkSession() && model.state.value.editable) categoryPicker.launch(picker("category")) },
                    onRetry = model::retryOptions, onSave = model::save)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (isFinishing) return@collect
                    if (!state.sessionValid) {
                        Toast.makeText(this@NewCustomDishActivity, R.string.product_session_changed, Toast.LENGTH_LONG).show()
                        finish()
                        return@collect
                    }
                    if (state.submission == NewProductViewModel.Submission.SUCCEEDED) {
                        setResult(RESULT_OK, Intent().putExtra("food_id", state.resultId ?: return@collect))
                        Toast.makeText(this@NewCustomDishActivity, R.string.product_saved, Toast.LENGTH_SHORT).show()
                        finish()
                        return@collect
                    }

                }
            }
        }
    }

    private fun picker(collection: String) = Intent(this, OptionPickerActivity::class.java).putExtra("collection", collection)

}
