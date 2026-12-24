package lat.medicina.shared.presentation.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroDeepBlue
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.InkMuted
import lat.medicina.shared.presentation.ui.theme.appTextFieldColors

private const val MIN_SIGNUP_LENGTH = 6
private val EMAIL_SHAPE = Regex("""[^\s@]+@[^\s@]+""")

@Suppress("FunctionNaming")
@Composable
internal fun EmailAccessForm(form: EmailFormState, actions: AuthActions, error: String?) {
    var feedback by remember(error) { mutableStateOf(error) }
    val submit: () -> Unit = {
        val email = form.email.trim()
        feedback = when {
            !EMAIL_SHAPE.matches(email) -> "Escribe un correo válido."
            form.password.isEmpty() -> "Escribe tu contraseña."
            form.registering && form.password.length < MIN_SIGNUP_LENGTH -> "Usa al menos 6 caracteres."
            else -> null
        }
        if (feedback == null) {
            if (form.registering) actions.onSignUp(email, form.password)
            else actions.onSignIn(email, form.password)
        }
    }
    OutlinedTextField(
        value = form.email,
        onValueChange = { form.email = it; feedback = null },
        label = { Text("Correo electrónico") },
        singleLine = true,
        colors = appTextFieldColors(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    PasswordInput(form, submit, onEdit = { feedback = null })
    if (form.registering) {
        Text(
            "Mínimo 6 caracteres. Te pediremos confirmar tu correo.",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
        )
    }
    feedback?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    Button(
        onClick = submit,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) {
        Text(if (form.registering) "Crear cuenta" else "Entrar", fontWeight = FontWeight.Bold)
    }
    TextButton(onClick = {
        feedback = null
        form.selectMode(!form.registering)
    }) {
        Text(
            if (form.registering) "¿Ya tienes cuenta? Inicia sesión" else "¿No tienes cuenta? Crear cuenta",
            color = HeroDeepBlue,
            textAlign = TextAlign.Center,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PasswordInput(form: EmailFormState, submit: () -> Unit, onEdit: () -> Unit) {
    var visible by remember(form.registering) { mutableStateOf(false) }
    OutlinedTextField(
        value = form.password,
        onValueChange = { form.password = it; onEdit() },
        label = { Text(if (form.registering) "Crea una contraseña" else "Contraseña") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            TextButton(onClick = { visible = !visible }) {
                Text(if (visible) "Ocultar" else "Mostrar", color = HeroDeepBlue)
            }
        },
        colors = appTextFieldColors(),
        modifier = Modifier.fillMaxWidth(),
    )
}
