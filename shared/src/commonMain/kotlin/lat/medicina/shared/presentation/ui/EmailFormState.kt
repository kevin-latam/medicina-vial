package lat.medicina.shared.presentation.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Kept in memory only while the dialog is open; passwords never enter saved instance state. */
internal class EmailFormState {
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    private enum class Step { PROVIDERS, LOGIN, REGISTER }

    private var step by mutableStateOf(Step.PROVIDERS)
    val usingEmail get() = step != Step.PROVIDERS
    val registering get() = step == Step.REGISTER

    fun selectMode(signUp: Boolean) {
        step = if (signUp) Step.REGISTER else Step.LOGIN
        password = ""
    }

    fun showProviders() {
        step = Step.PROVIDERS
        password = ""
    }

    fun finishConfirmation(address: String, actions: AuthActions) {
        // A link opened in another browser cannot sign this tab in. Use the normal password grant.
        if (password.isNotEmpty() && email.trim().equals(address, ignoreCase = true)) {
            step = Step.LOGIN
            actions.onSignIn(address, password)
        } else {
            email = address
            selectMode(false)
            actions.onReturn()
        }
    }
}
