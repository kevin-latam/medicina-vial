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

expect fun launchAuthRedirect(url: String)

expect fun openExternalUrl(url: String)
expect fun getBrowserOrigin(): String
expect suspend fun createPkceChallenge(): PkceChallenge?
expect fun readAuthCallbackPkceCode(): PkceCallback?
expect fun readAuthCallbackAccessToken(): String?
expect fun saveAuthAccessToken(token: String)
expect fun clearAuthAccessToken()
expect fun loadAccountStore(): AccountStoreState
expect fun saveAccountSession(account: SavedAccount): AccountStoreState
expect fun switchActiveAccount(userId: String): AccountStoreState
expect fun signOutActiveAccount(): AccountStoreState
expect fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit
expect fun pushBrowserHistoryState(route: String)
expect fun addAuthCallbackListener(onToken: (String) -> Unit): () -> Unit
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
            "El enlace de confirmación expiró o ya se usó. Crea la cuenta de nuevo para recibir otro correo."
        "access_denied" ->
            "No pudimos validar el enlace de confirmación. Intenta iniciar sesión o regístrate otra vez."
        else -> description ?: "No se pudo confirmar el correo."
    }
}
