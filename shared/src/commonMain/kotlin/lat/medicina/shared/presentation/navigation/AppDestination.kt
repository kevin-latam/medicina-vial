package lat.medicina.shared.presentation.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose routes backed by Kotlinx Serialization.
 */
@Serializable
sealed interface AppDestination {

    fun browserPath(): String = when (this) {
        Home -> "home"
        Certificate -> "certificate"
    }

    @Serializable
    data object Home : AppDestination

    @Serializable
    data object Certificate : AppDestination
}
