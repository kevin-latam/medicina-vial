package lat.medicina.shared.presentation.navigation

import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import lat.medicina.shared.domain.service.pushBrowserHistoryState
import lat.medicina.shared.domain.service.replaceBrowserHistoryWithHome

internal fun NavHostController.openCertificate() {
    if (currentDestination?.hasRoute<AppDestination.Certificate>() == true) return
    navigate(AppDestination.Certificate) { launchSingleTop = true }
    pushBrowserHistoryState(AppDestination.Certificate.browserPath())
}

internal fun NavHostController.goHome() {
    if (currentDestination?.hasRoute<AppDestination.Home>() != true &&
        !popBackStack<AppDestination.Home>(inclusive = false)
    ) {
        navigate(AppDestination.Home) {
            popUpTo(graph.id) { inclusive = false }
            launchSingleTop = true
        }
    }
    replaceBrowserHistoryWithHome()
}
