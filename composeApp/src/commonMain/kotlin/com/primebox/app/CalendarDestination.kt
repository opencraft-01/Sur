package com.primebox.app

import androidx.compose.runtime.Composable
import com.primebox.app.features.calendar.CalendarScreen
import com.primebox.app.navigation.CalendarRoute
import com.primebox.app.navigation.DetailRoute
import com.primebox.app.navigation.NuvioNavigator

@Composable
internal fun CalendarDestination(
    route: CalendarRoute,
    navController: NuvioNavigator,
) {
    val onBack = rememberGuardedPopBackStack(navController, route)
    CalendarScreen(
        onBack = onBack,
        onOpenSeries = { entry ->
            navController.navigate(DetailRoute(type = entry.contentType, id = entry.contentId, title = entry.name))
        },
    )
}
