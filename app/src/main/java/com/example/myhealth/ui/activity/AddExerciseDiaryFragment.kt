package com.example.myhealth.ui.activity

import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.navigation.fragment.NavHostFragment
import com.example.myhealth.R
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import kotlinx.coroutines.launch

class AddExerciseDiaryFragment : Fragment() {
    private lateinit var model: ExerciseCatalogViewModel
    private var hadView = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val repository = ExerciseCatalogRepository()
                @Suppress("UNCHECKED_CAST")
                return ExerciseCatalogViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)),
                    repository::search) as T
            }
        })[ExerciseCatalogViewModel::class.java]
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    ExerciseCatalogScreen(state, model::setQuery, model::previous, model::next, model::retry,
                        onCreate = {
                            if (model.canCreate(state.sessionId)) NavHostFragment.findNavController(this@AddExerciseDiaryFragment)
                                .navigate(R.id.action_addExerciseDiary_to_newCustomExercise)
                        }, onSelect = { id ->
                            if (model.canOpenItem(id, state.sessionId)) NavHostFragment.findNavController(this@AddExerciseDiaryFragment)
                                .navigate(R.id.action_addExerciseDiary_to_exerciseDetail, Bundle().apply { putInt("exerciseId", id) })
                        })
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (hadView) model.refresh()
        hadView = true
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.checkSession() }
        }
    }
}
