package com.lagradost.cloudstream3.ui.primenav

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.preference.PreferenceManager
import com.lagradost.cloudstream3.R
import com.lagradost.cloudstream3.ui.home.primehero.PrimeTheme

private const val STYLE_KEY = "prime_nav_style"

/** Destinations in bar order. */
val primeNavDestinations = listOf(
    R.id.navigation_home,
    R.id.navigation_search,
    R.id.navigation_library,
    R.id.navigation_downloads,
    R.id.navigation_settings,
)

/** PrimeBox's navigation bar, docked or floating as chosen in the interface settings. */
@Composable
fun PrimeNavHost(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    var style by remember { mutableStateOf(prefs.getString(STYLE_KEY, "docked")) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == STYLE_KEY) style = prefs.getString(STYLE_KEY, "docked")
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val items = listOf(
        NavBarItem(stringResource(R.string.title_home), R.drawable.home_icon_outline_24, R.drawable.home_icon_filled_24),
        NavBarItem(stringResource(R.string.title_search), R.drawable.search_icon, R.drawable.search_icon),
        NavBarItem(stringResource(R.string.library), R.drawable.library_icon, R.drawable.library_icon_filled),
        NavBarItem(stringResource(R.string.title_downloads), R.drawable.netflix_download, R.drawable.netflix_download),
        NavBarItem(stringResource(R.string.title_settings), R.drawable.settings_icon_outline, R.drawable.settings_icon_filled),
    )
    PrimeTheme {
        if (style == "floating") FloatingNavBar(items, selectedIndex, onSelect)
        else DockedNavBar(items, selectedIndex, onSelect)
    }
}
