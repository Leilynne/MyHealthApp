package com.example.myhealth.ui.login

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.myhealth.ui.registration.RegisterActivity
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {
    private lateinit var model: LoginViewModel
    private val registration = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.checkSession()
        if (result.resultCode == RESULT_CANCELED) result.data?.getStringExtra("email")?.let {
            model.editEmail(it); model.editPassword("")
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_MyHealth)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return LoginViewModel(extras.createSavedStateHandle(), PreferencesLoginSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)),
                    LoginRepository(), intent.getStringExtra("open_screen"), initialEmail = intent.getStringExtra("email")) as T
            }
        })[LoginViewModel::class.java]
        setContent {
            MyHealthComposeTheme {
                LoginScreen(model.state.collectAsStateWithLifecycle().value, model::editEmail, model::editPassword, model::login,
                    onRegister = { if (model.canRegister()) registration.launch(Intent(this, RegisterActivity::class.java)
                        .putExtra("open_screen", model.screen).putExtra(RegisterActivity.RETURN_TO_LOGIN, true)) })
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (isFinishing) return@collect
                    model.takeDestination()?.let { screen ->
                        startActivity(Intent(this@LoginActivity, MainActivity::class.java).putExtra("open_screen", screen))
                        finish()
                    }
                }
            }
        }
    }
}
