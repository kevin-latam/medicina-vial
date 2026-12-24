package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted

@Suppress("FunctionNaming")
@Composable
internal fun EmailConfirmationScreen(
    state: AuthUiState.AwaitingEmailConfirmation,
    onResend: () -> Unit,
    onContinue: () -> Unit,
    onCorrectEmail: () -> Unit,
) {
    SelectionContainer {
        Text(state.email, fontWeight = FontWeight.Bold, color = HeroDeepBlue, textAlign = TextAlign.Center)
    }
    Text(
        "Abre el enlace de confirmación. Si lo haces en otro dispositivo, vuelve aquí.",
        textAlign = TextAlign.Center,
    )
    Text(
        state.resendMessage ?: "Si no encuentras el correo, revisa la carpeta de spam.",
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
        textAlign = TextAlign.Center,
    )
    Button(
        onClick = onContinue,
        enabled = !state.isResending,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) { Text("Ya confirmé mi correo") }
    OutlinedButton(
        onClick = onResend,
        enabled = !state.isResending,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(if (state.isResending) "Solicitando envío…" else "Reenviar correo", color = HeroInk) }
    TextButton(onClick = onCorrectEmail) { Text("Corregir el correo", color = HeroDeepBlue) }
}
