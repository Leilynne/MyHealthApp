package com.example.myhealth.ui.notification

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.profile.ProfileScreen
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myhealth.R
import com.example.myhealth.health.HealthConnectActivity
import com.example.myhealth.health.HealthSync
import com.example.myhealth.network.ApiClient
import com.example.myhealth.ui.diary.PreferencesCatalogSession
import com.example.myhealth.ui.login.LoginActivity
import com.example.myhealth.ui.profile.AppTheme
import com.example.myhealth.ui.profile.ProfileRepository
import com.example.myhealth.ui.profile.ProfileViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class ProfileActivity : AppCompatActivity() {
    private lateinit var model: ProfileViewModel
    private var logoutOwner: String? = null
    private var logoutDialog: AlertDialog? = null
    private var themeDialog: AlertDialog? = null
    private var themeSelection by mutableIntStateOf(0)
    private var resumed = false
    private val themeNames = intArrayOf(R.string.profile_theme_system, R.string.profile_theme_light, R.string.profile_theme_dark)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setTitle(R.string.ui_profile_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return ProfileViewModel(PreferencesCatalogSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)), ProfileRepository()) as T
            }
        })[ProfileViewModel::class.java]
        themeSelection = AppTheme.selection(this)
        setContent {
            MyHealthComposeTheme {
                val state = model.state.collectAsStateWithLifecycle().value
                ProfileScreen(state, getString(themeNames[themeSelection]),
                    onEdit = { if (model.authorize(state.sessionId, editing = true)) startActivity(Intent(this, EditProfileActivity::class.java)) },
                    onHealth = { startActivity(Intent(this, HealthConnectActivity::class.java)) },
                    onTheme = { showTheme() }, onLogout = { confirmLogout(state.sessionId) }, onRetry = model::retry)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect(::render)
            }
        }
    }
    private fun confirmLogout(owner: String?) {
        if (!model.authorize(owner) || logoutDialog != null) return
        logoutOwner = owner
        logoutDialog = MaterialAlertDialogBuilder(this).setMessage(R.string.profile_logout_confirm)
            .setNegativeButton(R.string.diary_cancel, null)
            .setPositiveButton(R.string.exit) { _, _ ->
                if (model.authorize(owner)) {
                    for (slot in MedicationTimeSlot.values()) MedicationReminders.clear(this, slot)
                    HealthSync.disconnect(this)
                    ApiClient.clearSession()
                    startActivity(Intent(this, LoginActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    finish()
                }
            }.show().also { current ->
                current.setOnDismissListener { if (logoutDialog === current) { logoutDialog = null; logoutOwner = null } }
            }
    }
    private fun render(state: ProfileViewModel.UiState) {
        if (logoutOwner != state.sessionId) logoutDialog?.dismiss()
    }
    private fun showTheme() {
        themeDialog = MaterialAlertDialogBuilder(this).setTitle(R.string.profile_theme)
            .setSingleChoiceItems(themeNames.map(::getString).toTypedArray(), AppTheme.selection(this)) { dialog, which ->
                dialog.dismiss()
                themeSelection = which
                AppTheme.set(this, which)
            }.setNegativeButton(R.string.diary_cancel, null).show()
    }
    override fun onResume() {
        super.onResume()
        if (resumed) model.refresh()
        resumed = true
    }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }
    override fun onDestroy() {
        logoutDialog?.dismiss(); themeDialog?.dismiss()
        super.onDestroy()
    }
}
