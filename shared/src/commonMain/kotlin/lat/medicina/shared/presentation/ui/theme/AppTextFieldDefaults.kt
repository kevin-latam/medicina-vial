package lat.medicina.shared.presentation.ui.theme

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Single app-wide outlined text-field style: no container fill so the field sits flush on the
 * cream card, HeroInk text/label/cursor, and HeroInk borders (slightly softer when unfocused).
 */
@Suppress("FunctionNaming")
@Composable
fun appTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedTextColor = HeroInk,
    unfocusedTextColor = HeroInk,
    focusedLabelColor = HeroInk,
    unfocusedLabelColor = HeroInk,
    focusedBorderColor = HeroInk,
    unfocusedBorderColor = HeroInk.copy(alpha = 0.75f),
    cursorColor = HeroInk,
)
