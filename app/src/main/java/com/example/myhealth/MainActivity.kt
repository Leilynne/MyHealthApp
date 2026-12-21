package com.example.myhealth

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.Navigation
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.NavigationUI
import com.example.myhealth.ui.compose.MyHealthComposeTheme
import com.example.myhealth.ui.notification.ProfileActivity

class MainActivity : AppCompatActivity() {
    private lateinit var controller: NavController
    private var shell by mutableStateOf(MainShellState())
    private val configuration = AppBarConfiguration.Builder(R.id.navigation_heart,
        R.id.navigation_diary, R.id.navigation_activity, R.id.navigation_notification).build()
    private val destinationChanged = NavController.OnDestinationChangedListener { _, destination, _ ->
        renderDestination(destination)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            MyHealthComposeTheme {
                MainShellScreen(shell, ::selectSection, { onSupportNavigateUp() },
                    { startActivity(Intent(this, ProfileActivity::class.java)) }) {
                    // Preserve Fragment scopes, saved tab stacks, route IDs/actions and Back handling.
                    androidx.compose.ui.viewinterop.AndroidView(factory = {
                        val hostView = layoutInflater.inflate(R.layout.main_navigation_host, null, false)
                        ViewCompat.setOnApplyWindowInsetsListener(hostView) { _, _ -> WindowInsetsCompat.CONSUMED }
                        val host = supportFragmentManager.findFragmentById(R.id.nav_host_fragment_activity_main) as NavHostFragment
                        controller = host.navController
                        // On restore the outer container is new, while the NavHost is retained.
                        Navigation.setViewNavController(hostView, controller)
                        controller.addOnDestinationChangedListener(destinationChanged)
                        if (savedInstanceState == null) {
                            when (intent.getStringExtra("open_screen")) {
                                "notification" -> selectSection(R.id.navigation_notification)
                                "heart" -> selectSection(R.id.navigation_heart)
                            }
                        }
                        hostView
                    }, modifier = androidx.compose.ui.Modifier.matchParentSize())
                }
            }
        }
    }

    /** The same NavigationUI tab operation as the old NavigationBarView, including save/restore. */
    fun selectSection(destination: Int): Boolean {
        if (!::controller.isInitialized || MainSection.entries.none { it.id == destination }) return false
        val menu = PopupMenu(this, View(this)).menu
        menuInflater.inflate(R.menu.bottom_nav_menu, menu)
        return NavigationUI.onNavDestinationSelected(menu.findItem(destination), controller)
    }

    private fun renderDestination(destination: NavDestination) {
        val selected = MainSection.entries.firstOrNull { section -> destination.hierarchy.any { it.id == section.id } }
        val label = destination.label?.toString().orEmpty()
        title = label
        shell = MainShellState(label, selected?.id ?: R.id.navigation_heart,
            !configuration.isTopLevelDestination(destination))
    }

    override fun onSupportNavigateUp() = if (::controller.isInitialized) controller.navigateUp() || super.onSupportNavigateUp()
        else super.onSupportNavigateUp()

    override fun onDestroy() {
        if (::controller.isInitialized) controller.removeOnDestinationChangedListener(destinationChanged)
        super.onDestroy()
    }
}
