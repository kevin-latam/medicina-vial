package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.vision_face
import lat.medicina.shared.resources.vision_laptop
import lat.medicina.shared.resources.vision_phone
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Suppress("FunctionNaming")
@Composable
internal fun VisionSetup() {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val device = if (maxWidth < 400.dp) Res.drawable.vision_phone else Res.drawable.vision_laptop
        Column(Modifier.widthIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PositionExample(Res.drawable.vision_face, "1. Mira de frente, con luz uniforme y sin reflejos.")
            PositionExample(device, "2. Coloca la pantalla a la altura de los ojos, a 40–50 cm.")
            Text(
                "Son ilustraciones. No usamos la cámara ni tomamos fotos.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PositionExample(image: DrawableResource, instruction: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Image(
            painter = painterResource(image),
            contentDescription = null,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
        )
        Text(instruction, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = HeroInk)
    }
}
