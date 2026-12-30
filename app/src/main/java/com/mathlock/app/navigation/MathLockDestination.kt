package com.mathlock.app.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mathlock.app.R

enum class MathLockDestination(
    val route: String,
    @param:StringRes val labelResId: Int,
    val screenTitle: String,
    @param:DrawableRes val iconResId: Int
) {
    Dashboard(
        route = "dashboard",
        labelResId = R.string.nav_dashboard,
        screenTitle = "Dashboard",
        iconResId = R.drawable.ic_nav_dashboard
    ),
    ProtectedApps(
        route = "protected_apps",
        labelResId = R.string.nav_protected_apps,
        screenTitle = "Protected apps",
        iconResId = R.drawable.ic_nav_apps
    ),
    Settings(
        route = "settings",
        labelResId = R.string.nav_settings,
        screenTitle = "Settings",
        iconResId = R.drawable.ic_nav_settings
    )
}
