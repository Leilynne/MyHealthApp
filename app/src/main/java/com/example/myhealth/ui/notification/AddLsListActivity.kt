package com.example.myhealth.ui.notification

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import kotlinx.coroutines.launch

class AddLsListActivity : AppCompatActivity() {
    private lateinit var model: MedicineCatalogViewModel
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val repository = MedicineCatalogRepository()
                @Suppress("UNCHECKED_CAST")
                return MedicineCatalogViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)), repository::search,
                    initialSlot = intent.getStringExtra("time_of_day")) as T
            }
        })[MedicineCatalogViewModel::class.java]
        setContent {
            MyHealthComposeTheme {
                val state = model.state.collectAsStateWithLifecycle().value
                MedicineCatalogScreen(state, model::setQuery, model::previous, model::next, model::retry, onSelect = {open(it, state)})
            }
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.checkSession() } }
    }
    private fun open(id: Int, snapshot: MedicineCatalogViewModel.UiState) {
        if (isFinishing || isDestroyed) return
        val choice = model.select(id, snapshot.sessionId, snapshot.revision) ?: return
        startActivity(Intent(this, AddLsDiaryActivity::class.java)
            .putExtra("medicine_id", choice.item.id).putExtra("medicine_name", choice.item.name)
            .putExtra("medicine_description", choice.item.description).putExtra("time_of_day", choice.slot)
            .putExtra(EXTRA_OWNER, choice.sessionId))
    }
    companion object { const val EXTRA_OWNER = "medicine_session" }
}
