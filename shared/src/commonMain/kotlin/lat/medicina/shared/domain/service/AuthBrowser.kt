package lat.medicina.shared.domain.service

import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.SavedAccount

data class PkceChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
)

data class PkceCallback(
    val authCode: String,
    val codeVerifier: String,
    /** True when the verifier came from the email-confirmation store rather than an OAuth flow. */
    val isEmailConfirmation: Boolean = false,
)

expect fun launchAuthRedirect(url: String): Boolean

expect fun openExternalUrl(url: String)
expect fun getBrowserOrigin(): String
expect suspend fun createPkceChallenge(): PkceChallenge?
expect fun readAuthCallbackPkceCode(): PkceCallback?
expect fun readAuthCallbackAccessToken(): String?
expect suspend fun loadAccountStore(): AccountStoreState
expect suspend fun saveAccountSession(account: SavedAccount): AccountStoreState
expect suspend fun removeSavedAccount(userId: String): AccountStoreState
expect fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit
expect fun pushBrowserHistoryState(route: String)
expect fun replaceBrowserHistoryWithHome()
expect fun addAuthCallbackListener(
    onAccountsChanged: () -> Unit,
    onError: (AuthCallbackError) -> Unit,
    onToken: (String) -> Unit,
): () -> Unit
expect fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit
expect fun readInitialVerifyToken(): String?

/** Reads a Supabase confirmation-link error (`#error_code=otp_expired`) and clears it from the URL. */
expect fun readAuthCallbackError(): AuthCallbackError?

/**
 * Persists the PKCE verifier for an email-confirmation flow so the callback can exchange the
 * returned `?code=` for a session, even when the link is opened in a different browser tab.
 */
expect fun saveEmailConfirmationVerifier(email: String, codeVerifier: String)

/** Every verifier still awaiting confirmation, newest first. */
expect fun loadEmailConfirmationVerifiers(): List<String>

/** Drops every stored email-confirmation verifier for [email]. */
expect fun clearEmailConfirmationVerifiers(email: String)

data class AuthCallbackError(
    val code: String,
    val description: String?,
) {
    /** Human-readable explanation for a confirmation link that could not be applied. */
    fun userMessage(): String = when (code) {
        "otp_expired" ->
            "El enlace venció o ya se usó. Inicia sesión para solicitar otro si aún lo necesitas."
        "access_denied" ->
            "Se canceló el acceso. Puedes volver a intentarlo."
        "missing_verifier" ->
            "Si confirmaste tu correo en otro dispositivo, vuelve al registro y pulsa «Ya confirmé mi correo» " +
                "o inicia sesión aquí. Para Google, vuelve a intentarlo desde este navegador."
        else -> "No se pudo completar el acceso. Inténtalo de nuevo."
    }
}
