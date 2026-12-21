package com.example.myhealth.ui.activity

import android.widget.Toast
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

class NewCustomExerciseFragment : Fragment() {
    private lateinit var model: NewExerciseViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val repository = ExerciseCreationRepository()
                @Suppress("UNCHECKED_CAST")
                return NewExerciseViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)),
                    repository::create) as T
            }
        })[NewExerciseViewModel::class.java]
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    NewExerciseScreen(state, model::edit, model::save)
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect {
                    val nav = NavHostFragment.findNavController(this@NewCustomExerciseFragment)
                    val id = model.pendingResult()
                    if (id != null && nav.currentDestination?.id == R.id.newCustomExerciseFragment) {
                        nav.navigate(R.id.action_newCustomExercise_to_exerciseDetail, Bundle().apply { putInt("exerciseId", id) })
                        model.resultHandled()
                        Toast.makeText(requireContext(), R.string.exercise_saved, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
