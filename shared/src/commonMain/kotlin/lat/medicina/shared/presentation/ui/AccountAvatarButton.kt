package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroIceBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk

private const val AVATAR_SIZE_DP = 40
private const val AVATAR_BORDER_DP = 2
private const val AVATAR_ICON_SIZE_DP = 20

/**
 * Top-bar account affordance. Renders a filled initials badge when signed in and a person
 * outline when signed out, so the login state stays visible from every screen. Tapping opens
 * the account drawer.
 */
@Suppress("FunctionNaming")
@Composable
fun AccountAvatarButton(
    accountEmail: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSignedIn = !accountEmail.isNullOrBlank()
    val description = if (isSignedIn) "Cuenta: $accountEmail" else "Iniciar sesión"
    IconButton(
        onClick = onClick,
        modifier = modifier.semantics { contentDescription = description },
    ) {
        Surface(
            modifier = Modifier.size(AVATAR_SIZE_DP.dp),
            shape = CircleShape,
            color = if (isSignedIn) HeroDeepBlue else HeroCream,
            border = BorderStroke(
                width = AVATAR_BORDER_DP.dp,
                color = if (isSignedIn) HeroIceBlue else HeroInk,
            ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isSignedIn) {
                    Text(
                        text = accountInitials(accountEmail.orEmpty()),
                        color = HeroCream,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                    )
                } else {
                    UserAccountIcon(tint = HeroInk, size = AVATAR_ICON_SIZE_DP.dp)
                }
            }
        }
    }
}

/**
 * Derives up to two uppercase initials from an email: the first letters of the local-part
 * segments (`juan.perez@x.com` -> `JP`), or the first two characters when the local part has a
 * single segment (`kevin@x.com` -> `KE`). Falls back to `?` when there is nothing to show.
 */
internal fun accountInitials(email: String): String {
    val localPart = email.substringBefore('@')
    val segments = localPart.split('.', '_', '-', '+', ' ').filter { it.isNotBlank() }
    val letters = when {
        segments.size >= 2 -> "${segments[0].first()}${segments[1].first()}"
        segments.size == 1 -> segments[0].take(2)
        else -> ""
    }
    return letters.uppercase().ifEmpty { "?" }
}
