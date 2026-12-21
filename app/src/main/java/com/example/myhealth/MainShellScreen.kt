package com.example.myhealth

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** IDs, titles and artwork from bottom_nav_menu.xml; no second set of routes. */
enum class MainSection(val id: Int, val title: Int, val icon: Int) {
    HEART(R.id.navigation_heart, R.string.title_heart, R.drawable.free_icon_font_heart_3916769),
    DIARY(R.id.navigation_diary, R.string.title_diary, R.drawable.free_icon_font_utensils_5074433),
    ACTIVITY(R.id.navigation_activity, R.string.title_activity, R.drawable.free_icon_font_running_6628166),
    MEDICATION(R.id.navigation_notification, R.string.title_notification, R.drawable.free_icon_font_pills_9856824),
}

data class MainShellState(val title: String = "", val section: Int = R.id.navigation_heart, val showUp: Boolean = false)

object MainShellTags {
    const val TOOLBAR = "mainToolbar"
    const val TITLE = "mainTitle"
    const val UP = "mainUp"
    const val PROFILE = "mainProfile"
    const val SECTIONS = "mainSections"
    const val BOTTOM = "mainBottomNavigation"
    const val RAIL = "mainNavigationRail"
    const val CONTENT = "mainContent"
    fun section(id: Int) = "mainSection$id"
    fun menu(id: Int) = "mainSectionMenu$id"
}

/** Same portrait bar, landscape 72 dp rail and compact-landscape sections fallback. */
@Composable
fun MainShellScreen(state: MainShellState, onSection: (Int) -> Unit, onUp: () -> Unit,
    onProfile: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // The old root compared its inset-adjusted height below the ActionBar with 280 dp.
    Column(Modifier.fillMaxSize().background(colorResource(R.color.app_surface_variant)).safeDrawingPadding()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val toolbarHeight = mainToolbarHeight()
            val compact = landscape && maxHeight - toolbarHeight < 280.dp
            Column(Modifier.fillMaxSize()) {
                MainToolbar(state, compact, onUp, onProfile, onSection)
                if (landscape) Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (!compact) MainRail(state.section, onSection)
                    Box(Modifier.weight(1f).fillMaxHeight().testTag(MainShellTags.CONTENT)) {
                        content()
                        if (!compact) VerticalDivider(Modifier.fillMaxHeight().align(Alignment.CenterStart), color = colorResource(R.color.app_outline))
                    }
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth().testTag(MainShellTags.CONTENT), content = content)
                    MainBottomBar(state.section, onSection)
                }
            }
        }
    }
}

/** MaterialComponents overrides actionBarSize for landscape/tablets; use the theme attribute. */
@Composable
private fun mainToolbarHeight(): Dp {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    return remember(context, configuration, density) {
        val values = context.obtainStyledAttributes(intArrayOf(androidx.appcompat.R.attr.actionBarSize))
        try { with(density) { values.getDimensionPixelSize(0, (56 * density.density).toInt()).toDp() } }
        finally { values.recycle() }
    }
}

@Composable
private fun MainToolbar(state: MainShellState, compact: Boolean,
    onUp: () -> Unit, onProfile: () -> Unit, onSection: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    // Closing a transient menu on a layout change avoids an orphaned compact-menu anchor.
    LaunchedEffect(compact) { if (!compact) menu = false }
    Box(Modifier.fillMaxWidth().height(mainToolbarHeight())
        .background(colorResource(R.color.app_surface_variant)).testTag(MainShellTags.TOOLBAR)) {
        Row(Modifier.fillMaxSize().padding(
            start = dimensionResource(androidx.appcompat.R.dimen.abc_action_bar_default_padding_start_material),
            end = dimensionResource(androidx.appcompat.R.dimen.abc_action_bar_default_padding_end_material)),
            verticalAlignment = Alignment.CenterVertically) {
            if (state.showUp) IconButton(onClick = onUp, modifier = Modifier.width(56.dp).fillMaxHeight().testTag(MainShellTags.UP)) {
                Icon(painterResource(androidx.appcompat.R.drawable.abc_ic_ab_back_material),
                    stringResource(androidx.appcompat.R.string.abc_action_bar_up_description), tint = colorResource(R.color.app_text), modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(16.dp))
            Text(state.title, Modifier.weight(1f).testTag(MainShellTags.TITLE), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = colorResource(R.color.app_text), style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium,
                    letterSpacing = 0.25.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)))
            IconButton(onProfile, Modifier.size(48.dp).testTag(MainShellTags.PROFILE)) {
                Icon(painterResource(R.drawable.ic_ui_profile), stringResource(R.string.ui_profile_title), tint = colorResource(R.color.app_text))
            }
            if (compact) Box {
                IconButton({ menu = true }, Modifier.size(48.dp).testTag(MainShellTags.SECTIONS)) {
                    Icon(painterResource(R.drawable.ic_navigation_sections), stringResource(R.string.navigation_sections), tint = colorResource(R.color.app_text))
                }
                DropdownMenu(menu, { menu = false }, containerColor = colorResource(R.color.app_surface)) {
                    MainSection.entries.forEach { section ->
                        DropdownMenuItem(text = { Text(stringResource(section.title)) }, onClick = {
                            menu = false; onSection(section.id)
                        }, modifier = Modifier.testTag(MainShellTags.menu(section.id)))
                    }
                }
            }
        }
        HorizontalDivider(Modifier.align(Alignment.BottomCenter), color = colorResource(R.color.app_outline))
    }
}

@Composable
private fun MainBottomBar(selected: Int, onSection: (Int) -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).background(colorResource(R.color.app_surface_variant))
        .testTag(MainShellTags.BOTTOM)) {
        Row(Modifier.align(Alignment.Center).widthIn(max = 672.dp).fillMaxWidth().selectableGroup()) {
            MainSection.entries.forEach { section ->
                val active = selected == section.id
                val color = colorResource(if (active) R.color.food_action else R.color.app_text_secondary)
                Column(Modifier.weight(1f).heightIn(min = 56.dp).selectable(active, role = Role.Tab,
                    onClick = { onSection(section.id) }).testTag(MainShellTags.section(section.id))
                    .padding(top = 8.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(section.icon), null, tint = color, modifier = Modifier.size(24.dp))
                    Text(stringResource(section.title), maxLines = 1, overflow = TextOverflow.Ellipsis, color = color,
                        // NavigationBarItemView keeps caption size independent of system font scaling.
                        style = TextStyle(fontSize = with(LocalDensity.current) { 12.dp.toSp() },
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = with(LocalDensity.current) { 0.4.dp.toSp() },
                            platformStyle = PlatformTextStyle(includeFontPadding = true)))
                }
            }
        }
        HorizontalDivider(Modifier.align(Alignment.TopCenter), color = colorResource(R.color.app_outline))
    }
}

@Composable
private fun MainRail(selected: Int, onSection: (Int) -> Unit) {
    BoxWithConstraints(Modifier.width(72.dp).fillMaxHeight().testTag(MainShellTags.RAIL)) {
        val itemHeight = minOf(72.dp, maxHeight / 4)
        Column(Modifier.align(Alignment.Center).selectableGroup()) {
            MainSection.entries.forEach { section ->
                val active = selected == section.id
                Box(Modifier.width(72.dp).height(itemHeight).selectable(active, role = Role.Tab,
                    onClick = { onSection(section.id) }).testTag(MainShellTags.section(section.id)), contentAlignment = Alignment.Center) {
                    Icon(painterResource(section.icon), stringResource(section.title),
                        tint = colorResource(if (active) R.color.food_action else R.color.app_text_secondary), modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}
