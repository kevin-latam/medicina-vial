package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk

/**
 * Shown after a successful signup when Supabase requires the user to confirm their email.
 * Offers a resend while they wait for the confirmation link.
 */
@Suppress("FunctionNaming")
@Composable
fun EmailConfirmationScreen(
    state: AuthUiState.AwaitingEmailConfirmation,
    onResend: () -> Unit,
    onChangeEmail: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HeroInk.copy(alpha = 0.52f))
            .padding(16.dp)
            .clickable(interactionSource = null, indication = null, onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clickable(interactionSource = null, indication = null, onClick = {}),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = HeroCream),
            border = BorderStroke(2.dp, HeroInk),
            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SelectionContainer {
                    ConfirmationHeader(email = state.email)
                }
                state.resendMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = HeroInk,
                        textAlign = TextAlign.Center,
                    )
                }
                ConfirmationActions(
                    isResending = state.isResending,
                    onResend = onResend,
                    onChangeEmail = onChangeEmail,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ConfirmationHeader(email: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Confirma tu correo",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Si tu registro requiere confirmación, recibirás un enlace en",
            style = MaterialTheme.typography.bodyMedium,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
        Text(
            text = email,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
        Text(
            text = "Abre el enlace para activar tu cuenta. Si no llega, revisa el correo y la carpeta " +
                "de spam. Si ya tienes cuenta, inicia sesión; si la creaste con GitHub o Google, " +
                "usa ese mismo proveedor. Volver a registrarte no añade una contraseña.",
            style = MaterialTheme.typography.bodySmall,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ConfirmationActions(
    isResending: Boolean,
    onResend: () -> Unit,
    onChangeEmail: () -> Unit,
) {
    Button(
        onClick = onResend,
        enabled = !isResending,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = HeroInk,
            contentColor = HeroCream,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
    ) {
        if (isResending) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = HeroCream,
            )
        } else {
            Text(
                text = "Reenviar correo",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    TextButton(onClick = onChangeEmail, enabled = !isResending) {
        Text(text = "Usar otro correo", color = HeroInk)
    }
}
