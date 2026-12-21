package com.example.myhealth.ui.paging

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.myhealth.R
import com.example.myhealth.ui.compose.MyHealthComposeTheme

/** The chosen id/name are the only result returned to the product form. */
class OptionPickerActivity : AppCompatActivity() {
    data class Option(val id: Int = 0, val name: String? = null)
    private lateinit var model: OptionPickerViewModel
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model=ViewModelProvider(this,object:ViewModelProvider.Factory {
            override fun <T:ViewModel> create(modelClass:Class<T>,extras:CreationExtras):T {
                @Suppress("UNCHECKED_CAST")
                return OptionPickerViewModel(extras.createSavedStateHandle(),intent.getStringExtra("collection")) as T
            }
        })[OptionPickerViewModel::class.java]
        if(model.collection == null) {finish();return}
        setTitle(if(model.collection == "brand") R.string.food_brand_label else R.string.food_category_label)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        setContent {MyHealthComposeTheme {
            val state=model.state.collectAsStateWithLifecycle().value
            OptionPickerScreen(state,model::previous,model::next,model::retry) {index ->
                if(!isFinishing && !isDestroyed) model.select(index,state.revision)?.let {option ->
                    setResult(RESULT_OK,Intent().putExtra("id",option.id).putExtra("name",option.name))
                    finish()
                }
            }
        }}
    }
}
