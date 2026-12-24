package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import lat.medicina.shared.domain.model.AuthProvider
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.google
import org.jetbrains.compose.resources.painterResource

@Suppress("FunctionNaming")
@Composable
fun AuthScreen(
    authState: AuthUiState,
    actions: AuthActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = remember { EmailFormState() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = modifier.imePadding().padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = HeroCream,
            contentColor = HeroInk,
            border = BorderStroke(2.dp, HeroInk),
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val back: () -> Unit = {
                    form.showProviders()
                    if (authState is AuthUiState.Error || authState is AuthUiState.Connecting ||
                        authState is AuthUiState.AwaitingEmailConfirmation
                    ) actions.onReturn()
                }
                AuthHeader(authState, form, back, onClose)
                when (authState) {
                    is AuthUiState.AwaitingEmailConfirmation -> EmailConfirmationScreen(
                        state = authState,
                        onResend = actions.onResend,
                        onContinue = { form.finishConfirmation(authState.email, actions) },
                        onCorrectEmail = {
                            form.email = authState.email
                            form.selectMode(true)
                            actions.onReturn()
                        },
                    )
                    is AuthUiState.Connecting -> AuthProgress("Continúa con ${authState.provider.label}")
                    AuthUiState.Loading -> AuthProgress("Comprobando tus datos…")
                    else -> LoginOptions(form, actions, (authState as? AuthUiState.Error)?.message)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun LoginOptions(form: EmailFormState, actions: AuthActions, error: String?) {
    if (form.usingEmail) {
        EmailAccessForm(form, actions, error)
    } else {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
        GoogleButton(actions.onLaunchOAuth)
        TextButton(onClick = {
            if (error != null) actions.onReturn()
            form.selectMode(false)
        }) { Text("Usar correo electrónico", color = HeroDeepBlue) }
        LegalLinks()
    }
}

@Suppress("FunctionNaming")
@Composable
private fun LegalLinks() {
    val uri = LocalUriHandler.current
    Row {
        TextButton(onClick = { uri.openUri("https://medicina.lat/privacy.html") }) {
            Text("Privacidad", color = HeroDeepBlue)
        }
        TextButton(onClick = { uri.openUri("https://medicina.lat/terms.html") }) {
            Text("Términos", color = HeroDeepBlue)
        }
    }
}

private val AuthProvider.label: String
    get() = when (this) {
        AuthProvider.GOOGLE -> "Google"
        AuthProvider.GITHUB -> "GitHub"
    }

@Suppress("FunctionNaming")
@Composable
private fun GoogleButton(onLaunch: (AuthProvider) -> Unit) {
    Button(
        onClick = { onLaunch(AuthProvider.GOOGLE) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, InkMuted),
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.White,
            contentColor = HeroInk,
        ),
    ) {
        Image(
            painter = painterResource(Res.drawable.google),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Text("Continuar con Google", Modifier.padding(start = 10.dp), fontWeight = FontWeight.Bold)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun AuthHeader(state: AuthUiState, form: EmailFormState, back: () -> Unit, close: () -> Unit) {
    val confirming = state is AuthUiState.AwaitingEmailConfirmation
    val title = when {
        confirming -> "Revisa tu correo"
        form.registering -> "Crear cuenta"
        else -> "Iniciar sesión"
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val canGoBack = form.usingEmail || confirming || state is AuthUiState.Connecting
        if (state !is AuthUiState.Loading && canGoBack) {
            AuthIcon(Modifier.align(Alignment.CenterStart), isBack = true, onClick = back)
        }
        Text(
            title,
            modifier = Modifier.padding(horizontal = 48.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        AuthIcon(Modifier.align(Alignment.CenterEnd), isBack = false, onClick = close)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun AuthIcon(modifier: Modifier, isBack: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.semantics {
        contentDescription = if (isBack) "Volver" else "Cerrar"
    }) {
        Canvas(Modifier.size(16.dp)) {
            val stroke = 2.dp.toPx()
            val edge = Offset(0f, center.y)
            if (isBack) {
                drawLine(HeroInk, edge, Offset(size.width, center.y), stroke, StrokeCap.Round)
                drawLine(HeroInk, edge, Offset(center.x, 0f), stroke, StrokeCap.Round)
                drawLine(HeroInk, edge, Offset(center.x, size.height), stroke, StrokeCap.Round)
            } else {
                drawLine(HeroInk, Offset.Zero, Offset(size.width, size.height), stroke, StrokeCap.Round)
                drawLine(HeroInk, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun AuthProgress(label: String) {
    CircularProgressIndicator(modifier = Modifier.size(30.dp), color = HeroDeepBlue)
    Text(label, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}
