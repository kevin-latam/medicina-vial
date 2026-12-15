package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.github
import org.jetbrains.compose.resources.painterResource

private const val GITHUB_BUTTON_SIZE_DP = 36
private const val GITHUB_ICON_SIZE_DP = 20

/** Public source repository for the project. */
const val MEDICINA_VIAL_REPO_URL = "https://github.com/kevin-latam/medicina-vial"

/**
 * Public data-protection and key-management documentation. Linked from the header so users can
 * audit the encryption, retention, and crypto-shredding claims without leaving the app.
 */
const val MEDICINA_VIAL_PRIVACY_DOC_URL =
    "https://github.com/kevin-latam/medicina-vial/blob/master/docs/DATA_AND_KEY_MANAGEMENT.md"

/**
 * Top-bar affordance that opens the public source repository in a new tab. Rendered as a
 * square badge to match the header's geometric language.
 */
@Suppress("FunctionNaming")
@Composable
fun GitHubRepoButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Abrir repositorio en GitHub",
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.semantics { this.contentDescription = contentDescription },
    ) {
        Surface(
            modifier = Modifier.size(GITHUB_BUTTON_SIZE_DP.dp),
            shape = RoundedCornerShape(8.dp),
            color = HeroCream,
            border = BorderStroke(1.5.dp, HeroInk),
        ) {
            Image(
                painter = painterResource(Res.drawable.github),
                contentDescription = null,
                modifier = Modifier.size(GITHUB_ICON_SIZE_DP.dp),
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(HeroInk),
            )
        }
    }
}
