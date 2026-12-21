package com.example.myhealth.ui.registration

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.login.RegistrationScreen
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.MainActivity
import com.example.myhealth.R
import com.example.myhealth.ui.login.LoginActivity
import com.example.myhealth.ui.login.PreferencesLoginSession
import com.example.myhealth.ui.profile.BirthDates
import com.example.myhealth.ui.registration.RegistrationViewModel.Field
import com.google.android.material.datepicker.MaterialDatePicker
import kotlinx.coroutines.launch

class RegisterActivity : AppCompatActivity() {
    private lateinit var model: RegistrationViewModel
    private var navigating = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return RegistrationViewModel(extras.createSavedStateHandle(), PreferencesLoginSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)),
                    RegistrationRepository(), intent.getStringExtra("open_screen")) as T
            }
        })[RegistrationViewModel::class.java]
        setContent {
            MyHealthComposeTheme {
                RegistrationScreen(model.state.collectAsStateWithLifecycle().value, model::edit,
                    onDate = { if (model.checkSession() && model.state.value.editable) BirthDates.show(this, PICKER, model.state.value.date, model::selectDate) },
                    onRegister = model::register, onLogin = ::recoverLogin)
            }
        }
        BirthDates.attachRestored(this, PICKER, model::selectDate)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (isFinishing) return@collect
                    if (!state.sessionValid) {
                        (supportFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<*>)?.dismiss()
                        if (!navigating) {
                            Toast.makeText(this@RegisterActivity, R.string.product_session_changed, Toast.LENGTH_LONG).show()
                            finish()
                        }
                        return@collect
                    }
                    model.takeDestination()?.let { screen ->
                        navigating = true
                        setResult(RESULT_OK)
                        if (!intent.getBooleanExtra(RETURN_TO_LOGIN, false)) startActivity(Intent(this@RegisterActivity, MainActivity::class.java).putExtra("open_screen", screen))
                        Toast.makeText(this@RegisterActivity, R.string.registration_succeeded, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            }
        }
    }
    private fun recoverLogin() {
        navigating = true
        val email = model.state.value.fields[Field.EMAIL].orEmpty().trim()
        if (model.recoverLogin()) {
            if (intent.getBooleanExtra(RETURN_TO_LOGIN, false)) setResult(RESULT_CANCELED, Intent().putExtra("email", email))
            else startActivity(Intent(this, LoginActivity::class.java).putExtra("open_screen", model.screen).putExtra("email", email))
            finish()
        } else { navigating = false; finish() }
    }
    companion object {
        private const val PICKER = "registration-birth-date"
        const val RETURN_TO_LOGIN = "return_to_login"
    }
}
