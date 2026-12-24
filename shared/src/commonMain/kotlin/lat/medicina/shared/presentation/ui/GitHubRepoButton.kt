package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk

/** Public source repository for the project. */
const val MEDICINA_VIAL_REPO_URL = "https://github.com/kevin-latam/medicina-vial"

/**
 * Public data-protection and key-management documentation. Linked from the header so users can
 * audit the encryption, retention, and crypto-shredding claims without leaving the app.
 */
const val MEDICINA_VIAL_PRIVACY_DOC_URL =
    "https://github.com/kevin-latam/medicina-vial/blob/master/docs/DATA_AND_KEY_MANAGEMENT.md"

@Suppress("FunctionNaming")
@Composable
internal fun GitHubRepoButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) {
        Text("Ver en GitHub", fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.padding(start = 10.dp).size(10.dp)) {
            val tip = Offset(size.width, 0f)
            val stroke = 1.5.dp.toPx()
            drawLine(HeroCream, Offset(0f, size.height), tip, stroke, StrokeCap.Round)
            drawLine(HeroCream, Offset.Zero, tip, stroke, StrokeCap.Round)
            drawLine(HeroCream, Offset(size.width, size.height), tip, stroke, StrokeCap.Round)
        }
    }
}
