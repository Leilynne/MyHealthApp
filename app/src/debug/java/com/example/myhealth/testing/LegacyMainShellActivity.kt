// Original shell, kept only for PixelCopy visual regression references.
package com.example.myhealth.testing

import com.example.myhealth.R

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.PopupMenu
import com.google.android.material.navigationrail.NavigationRailView
import androidx.appcompat.app.AppCompatActivity
import androidx.navigation.NavController
import androidx.navigation.Navigation
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.NavigationUI
import com.example.myhealth.ui.notification.ProfileActivity
import com.google.android.material.navigation.NavigationBarView

class LegacyMainShellActivity : AppCompatActivity() {
    private lateinit var controller: NavController
    private var compactNavigation = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.container)
        val divider = findViewById<View>(R.id.navigationDivider)
        val navigation = findViewById<NavigationBarView>(R.id.nav_view)
        val configuration = AppBarConfiguration.Builder(R.id.navigation_heart,
            R.id.navigation_diary, R.id.navigation_activity, R.id.navigation_notification).build()
        controller = Navigation.findNavController(this, R.id.nav_host_fragment_activity_main)
        NavigationUI.setupActionBarWithNavController(this, controller, configuration)
        // Both the portrait bottom bar and landscape rail share the same menu and back stacks.
        NavigationUI.setupWithNavController(navigation, controller)
        if (navigation is NavigationRailView) {
            // Keep every destination reachable when display scaling leaves too little height.
            root.addOnLayoutChangeListener { root, _, _, _, _, _, _, _, _ ->
                val availableHeight = root.height - root.paddingTop - root.paddingBottom
                val compact = availableHeight < (280 * resources.displayMetrics.density).toInt()
                if (compact != compactNavigation) {
                    compactNavigation = compact
                    navigation.visibility = if (compact) View.GONE else View.VISIBLE
                    divider.visibility = if (compact) View.GONE else View.VISIBLE
                    invalidateOptionsMenu()
                }
            }
        }
        if (savedInstanceState == null) {
            when (intent.getStringExtra("open_screen")) {
                "notification" -> navigation.selectedItemId = R.id.navigation_notification
                "heart" -> navigation.selectedItemId = R.id.navigation_heart
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_actions, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.openSections).isVisible = compactNavigation
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == R.id.openSections) {
            val anchor = findViewById<View>(R.id.openSections)
            PopupMenu(this, anchor).apply {
                menuInflater.inflate(R.menu.bottom_nav_menu, menu)
                setOnMenuItemClickListener { destination ->
                    NavigationUI.onNavDestinationSelected(destination, controller)
                }
                show()
            }
            return true
        }
        if (item.itemId == R.id.openProfile) {
            startActivity(Intent(this, ProfileActivity::class.java))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp() = controller.navigateUp() || super.onSupportNavigateUp()
}
