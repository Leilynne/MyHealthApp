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
import com.example.myhealth.R
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import kotlinx.coroutines.launch

class ExerciseDetailFragment : Fragment() {
    private val duration = ExerciseDurationPickers()
    private lateinit var model: ExerciseDetailViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return ExerciseDetailViewModel(extras.createSavedStateHandle(),
                    PreferencesCatalogSession(requireContext().getSharedPreferences("MyHealthPrefs", 0)),
                    ExerciseDetailRepository(), arguments?.getInt("exerciseId") ?: 0) as T
            }
        })[ExerciseDetailViewModel::class.java]
    }
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                MyHealthComposeTheme {
                    val state = model.state.collectAsStateWithLifecycle().value
                    ExerciseDetailScreen(state, duration, model::setDuration, model::retry,
                        onSave = { commitDuration(); model.save() })
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect {
                    if (model.takeSuccessNotice()) Toast.makeText(requireContext(), R.string.exercise_session_saved, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    private fun commitDuration() {
        val state = model.state.value
        duration.commit(state.hours, state.minutes)
    }
    override fun onPause() {
        commitDuration()
        super.onPause()
    }
    override fun onDestroyView() {
        duration.release()
        super.onDestroyView()
    }
}
