package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.AuthProvider
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.ResendConfirmationResult
import lat.medicina.shared.domain.repository.AccountPersistence
import lat.medicina.shared.domain.repository.AuthRepository
import lat.medicina.shared.domain.repository.PlatformAccountPersistence
import lat.medicina.shared.domain.service.PkceCallback
import lat.medicina.shared.domain.service.PkceChallenge
import lat.medicina.shared.domain.service.addAuthCallbackListener
import lat.medicina.shared.domain.service.addPkceCallbackListener
import lat.medicina.shared.domain.service.createPkceChallenge
import lat.medicina.shared.domain.service.loadEmailConfirmationVerifiers
import lat.medicina.shared.domain.service.saveEmailConfirmationVerifier
import lat.medicina.shared.domain.service.getBrowserOrigin
import lat.medicina.shared.domain.service.launchAuthRedirect
import lat.medicina.shared.domain.service.readAuthCallbackAccessToken
import lat.medicina.shared.domain.service.readAuthCallbackError
import lat.medicina.shared.domain.service.readAuthCallbackPkceCode

sealed interface AuthUiState {
    data object SignedOut : AuthUiState
    data object Loading : AuthUiState
    data class Connecting(val provider: AuthProvider) : AuthUiState
    data object SignedIn : AuthUiState
    data class Error(val message: String) : AuthUiState

    /** Signup succeeded; the user must click the confirmation link before signing in. */
    data class AwaitingEmailConfirmation(
        val email: String,
        val isResending: Boolean = false,
        val resendMessage: String? = null,
    ) : AuthUiState
}

class AuthViewModel(
    private val repository: AuthRepository,
    /**
     * Builds the PKCE challenge used to keep session tokens out of the confirmation link's URL
     * fragment. On wasm this awaits a real browser `crypto.subtle` promise, so it is injectable
     * to keep tests deterministic across platforms.
     */
    private val pkceChallengeFactory: suspend () -> PkceChallenge? = { createPkceChallenge() },
    persistence: AccountPersistence = PlatformAccountPersistence,
    private val openProvider: (String) -> Boolean = ::launchAuthRedirect,
) : ViewModel() {
    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val accounts = VerifiedAccounts(persistence)
    val accountStore = accounts.accountStore
    val session = accounts.session
    private var request: Job? = null

    private val removeCallbackListener: () -> Unit
    private val removePkceListener: () -> Unit

    init {
        removeCallbackListener = addAuthCallbackListener(
            onAccountsChanged = {
                viewModelScope.launch {
                    val previous = session.value
                    val account = accounts.refresh()
                    val waiting = _uiState.value as? AuthUiState.AwaitingEmailConfirmation
                    if (previous != null && session.value == null) returnToForm()
                    if (account != null && waiting != null && account.email.equals(waiting.email, ignoreCase = true)) {
                        switchAccount(account.userId)
                    }
                }
            },
            onError = {
                request?.cancel()
                _uiState.value = AuthUiState.Error(it.userMessage())
            },
        ) { token ->
            authenticate { repository.getUser(token) }
        }
        removePkceListener = addPkceCallbackListener(::handleCallback)
        val pkceCallback = readAuthCallbackPkceCode()
        val callbackError = if (pkceCallback == null) readAuthCallbackError() else null
        when {
            pkceCallback != null -> handleCallback(pkceCallback)
            callbackError != null -> _uiState.value = AuthUiState.Error(callbackError.userMessage())
            !repository.isConfigured() -> _uiState.value = AuthUiState.Error("Supabase no está configurado")
            else -> {
                val token = readAuthCallbackAccessToken()?.takeIf { it.isNotBlank() }
                viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    val active = accounts.refresh()
                    if (_uiState.value == AuthUiState.SignedOut && session.value == null) {
                        if (token != null) authenticate { repository.getUser(token) }
                        else active?.let { switchAccount(it.userId) }
                    }
                }
            }
        }
    }

    override fun onCleared() {
        removeCallbackListener()
        removePkceListener()
        super.onCleared()
    }

    internal fun handleCallback(callback: PkceCallback) = authenticate {
        if (callback.isEmailConfirmation) {
            val candidates = (listOf(callback.codeVerifier) + loadEmailConfirmationVerifiers()).distinct()
            repository.exchangeEmailConfirmationCode(callback.authCode, candidates)
        } else {
            repository.exchangePkceCode(callback.authCode, callback.codeVerifier)
        }
    }

    private fun authenticate(fetchSession: suspend () -> AuthResult) {
        val confirming = _uiState.value is AuthUiState.AwaitingEmailConfirmation
        request?.cancel()
        _uiState.value = AuthUiState.Loading
        request = viewModelScope.launch {
            val result = fetchSession()
            ensureActive()
            when (result) {
                is AuthResult.Success -> {
                    accounts.accept(result.session)
                    _uiState.value = AuthUiState.SignedIn
                }
                is AuthResult.ConfirmationRequired -> _uiState.value = AuthUiState.AwaitingEmailConfirmation(
                    email = result.email,
                    resendMessage = if (confirming) "Aún no se ha confirmado tu correo. Abre el enlace." else null,
                )
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun signUp(email: String, password: String) {
        if (_uiState.value is AuthUiState.Loading) return
        authenticate {
            val pkce = pkceChallengeFactory()
            val result = repository.signUpWithEmail(email, password, pkce?.codeChallenge)
            if (result is AuthResult.ConfirmationRequired && pkce != null) {
                saveEmailConfirmationVerifier(result.email, pkce.codeVerifier)
            }
            result
        }
    }

    /** Resends the signup confirmation email while the user waits on the confirmation screen. */
    fun resendConfirmationEmail() {
        val current = _uiState.value as? AuthUiState.AwaitingEmailConfirmation ?: return
        if (current.isResending) return
        val pending = current.copy(isResending = true, resendMessage = null)
        _uiState.value = pending
        viewModelScope.launch {
            // Resend submits no new challenge: keep the verifier matching the original link.
            val result = repository.resendConfirmationEmail(current.email)
            _uiState.update { state ->
                if (state !== pending) return@update state
                pending.copy(
                    isResending = false,
                    resendMessage = when (result) {
                        ResendConfirmationResult.Sent ->
                            "Reenvío solicitado. Si tu cuenta necesita confirmación, revisa tu correo y spam."
                        ResendConfirmationResult.RateLimited ->
                            "Espera un minuto antes de solicitar otro correo."
                        is ResendConfirmationResult.Failure -> result.message
                    },
                )
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (_uiState.value is AuthUiState.Loading) return
        authenticate { repository.signInWithEmail(email, password) }
    }

    fun launchOAuth(provider: AuthProvider, googleSignIn: GoogleSignIn? = null) {
        if (_uiState.value is AuthUiState.Connecting || _uiState.value is AuthUiState.Loading) return
        val pending = AuthUiState.Connecting(provider)
        _uiState.value = pending
        request = viewModelScope.launch {
            if (provider == AuthProvider.GOOGLE && googleSignIn != null) {
                val result = googleSignIn.request()
                if (_uiState.value !== pending) return@launch
                when (result) {
                    GoogleSignInResult.Cancelled -> {
                        _uiState.value = AuthUiState.SignedOut
                        return@launch
                    }
                    is GoogleSignInResult.Token -> {
                        authenticate {
                            repository.signInWithGoogle(result.idToken, result.nonce)
                        }
                        return@launch
                    }
                    is GoogleSignInResult.Failure -> {
                        _uiState.value = AuthUiState.Error(result.message)
                        return@launch
                    }
                    GoogleSignInResult.Unavailable -> Unit
                }
            }
            val launched = runCatching {
                val pkce = pkceChallengeFactory() ?: return@runCatching false
                ensureActive()
                openProvider(repository.getOAuthLoginUrl(provider.value, getBrowserOrigin(), pkce.codeChallenge))
            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(false)
            if (!launched && _uiState.value === pending) {
                _uiState.value = AuthUiState.Error("No se pudo abrir el proveedor. Inténtalo en el navegador.")
            }
        }
    }

    fun switchAccount(userId: String) {
        val account = accounts.find(userId) ?: return
        authenticate {
            val result = repository.getUser(account.accessToken)
            if (result is AuthResult.Failure) return@authenticate result
            if (result is AuthResult.Success && result.session.user?.id == userId &&
                account.email.equals(result.session.user.email, ignoreCase = true)
            ) result
            else AuthResult.Failure("No se pudo cambiar de cuenta. Inicia sesión de nuevo.")
        }
    }

    fun returnToForm() {
        request?.cancel()
        _uiState.value = AuthUiState.SignedOut
    }

    fun signOut() {
        val current = accounts.detach() ?: return
        returnToForm()
        viewModelScope.launch {
            current.user?.id?.let { accounts.forget(it) }
            repository.signOut(current.accessToken)
        }
    }
}
