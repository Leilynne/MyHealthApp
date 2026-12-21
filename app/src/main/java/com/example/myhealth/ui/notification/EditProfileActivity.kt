package com.example.myhealth.ui.notification

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.profile.EditProfileScreen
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
import com.example.myhealth.ui.login.LoginActivity
import com.example.myhealth.ui.profile.BirthDates
import com.example.myhealth.ui.profile.EditProfileViewModel
import com.example.myhealth.ui.profile.ProfileEditRepository
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.LocalDate
import kotlinx.coroutines.launch

class EditProfileActivity : AppCompatActivity() {
    private lateinit var model: EditProfileViewModel
    private var completing = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setTitle(R.string.editProfile)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        model = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                @Suppress("UNCHECKED_CAST")
                return EditProfileViewModel(extras.createSavedStateHandle(), PreferencesCatalogSession(getSharedPreferences("MyHealthPrefs", MODE_PRIVATE)), ProfileEditRepository()) as T
            }
        })[EditProfileViewModel::class.java]
        setContent {
            MyHealthComposeTheme {
                EditProfileScreen(model.state.collectAsStateWithLifecycle().value, model::edit,
                    onDate = ::showDate, onRetry = model::retryLoad, onSave = model::save)
            }
        }
        @Suppress("UNCHECKED_CAST")
        (supportFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<Long>)?.let(::attachDate)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.checkSession()
                model.state.collect { state ->
                    if (!state.sessionValid) {
                        (supportFragmentManager.findFragmentByTag(PICKER) as? MaterialDatePicker<*>)?.dismiss()
                        if (!completing) Toast.makeText(this@EditProfileActivity, R.string.product_session_changed, Toast.LENGTH_LONG).show()
                        finish(); return@collect
                    }
                    model.takeCompletion()?.let { result ->
                        completing = true
                        if (result.passwordChanged) {
                            for (slot in MedicationTimeSlot.values()) MedicationReminders.clear(this@EditProfileActivity, slot)
                            ApiClient.clearSession()
                            startActivity(Intent(this@EditProfileActivity, LoginActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                            Toast.makeText(this@EditProfileActivity, R.string.password_changed_sign_in, Toast.LENGTH_LONG).show()
                        } else {
                            setResult(RESULT_OK)
                            Toast.makeText(this@EditProfileActivity, R.string.profile_updated, Toast.LENGTH_SHORT).show()
                        }
                        finish()
                    }
                }
            }
        }
    }
    private fun showDate() {
        val owner = model.account() ?: return
        if (!model.state.value.editable || supportFragmentManager.findFragmentByTag(PICKER) != null) return
        val today = LocalDate.now()
        val initial = model.state.value.date?.takeUnless { it.isAfter(today) } ?: today.minusYears(25)
        val constraints = CalendarConstraints.Builder().setEnd(BirthDates.pickerValue(today)).setOpenAt(BirthDates.pickerValue(initial))
            .setValidator(DateValidatorPointBackward.before(BirthDates.pickerValue(today))).build()
        val picker = MaterialDatePicker.Builder.datePicker().setTheme(R.style.ThemeOverlay_MyHealth_DatePicker)
            .setTitleText(R.string.dateOfBirth).setSelection(BirthDates.pickerValue(initial)).setCalendarConstraints(constraints).build()
        picker.arguments?.putString("editorOwner", owner)
        attachDate(picker); picker.show(supportFragmentManager, PICKER)
    }
    private fun attachDate(picker: MaterialDatePicker<Long>) {
        val owner = picker.arguments?.getString("editorOwner")
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener { model.selectDate(BirthDates.fromPicker(it), owner) }
    }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }
    companion object { private const val PICKER = "profile-birth-date" }
}
