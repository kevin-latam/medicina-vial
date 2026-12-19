package lat.medicina.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.AuthProvider
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.AuthSession
import lat.medicina.shared.domain.model.ResendConfirmationResult
import lat.medicina.shared.domain.model.SavedAccount
import lat.medicina.shared.domain.repository.AuthRepository
import lat.medicina.shared.domain.service.PkceCallback
import lat.medicina.shared.domain.service.PkceChallenge
import lat.medicina.shared.domain.service.AuthCallbackError
import lat.medicina.shared.domain.service.addAuthCallbackListener
import lat.medicina.shared.domain.service.addPkceCallbackListener
import lat.medicina.shared.domain.service.clearAuthAccessToken
import lat.medicina.shared.domain.service.clearEmailConfirmationVerifiers
import lat.medicina.shared.domain.service.createPkceChallenge
import lat.medicina.shared.domain.service.loadEmailConfirmationVerifiers
import lat.medicina.shared.domain.service.saveEmailConfirmationVerifier
import lat.medicina.shared.domain.service.getBrowserOrigin
import lat.medicina.shared.domain.service.launchAuthRedirect
import lat.medicina.shared.domain.service.loadAccountStore
import lat.medicina.shared.domain.service.readAuthCallbackAccessToken
import lat.medicina.shared.domain.service.readAuthCallbackError
import lat.medicina.shared.domain.service.readAuthCallbackPkceCode
import lat.medicina.shared.domain.service.saveAccountSession
import lat.medicina.shared.domain.service.saveAuthAccessToken
import lat.medicina.shared.domain.service.switchActiveAccount
import lat.medicina.shared.domain.service.signOutActiveAccount as removeActiveAccount

sealed interface AuthUiState {
    data object SignedOut : AuthUiState
    data object Loading : AuthUiState
    data class SignedIn(val session: AuthSession) : AuthUiState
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
) : ViewModel() {
    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _accountStore = MutableStateFlow(loadAccountStore())
    val accountStore: StateFlow<AccountStoreState> = _accountStore.asStateFlow()

    private val removeCallbackListener: () -> Unit
    private val removePkceListener: () -> Unit

    init {
        removeCallbackListener = addAuthCallbackListener { token ->
            completeCallbackAuth { repository.getUser(token) }
        }
        removePkceListener = addPkceCallbackListener { cb ->
            completeCallbackAuth { repository.exchangePkceCode(cb.authCode, cb.codeVerifier) }
        }
        val pkceCallback = readAuthCallbackPkceCode()
        val emailVerifiers = if (pkceCallback?.isEmailConfirmation == true) {
            loadEmailConfirmationVerifiers()
        } else {
            emptyList()
        }
        val callbackToken = if (pkceCallback == null) readAuthCallbackAccessToken() else null
        val callbackError = if (pkceCallback == null && callbackToken.isNullOrBlank()) {
            readAuthCallbackError()
        } else {
            null
        }
        when {
            pkceCallback != null -> completeCallbackAuth {
                if (emailVerifiers.isEmpty()) {
                    repository.exchangePkceCode(pkceCallback.authCode, pkceCallback.codeVerifier)
                } else {
                    repository.exchangeEmailConfirmationCode(pkceCallback.authCode, emailVerifiers)
                }
            }
            !callbackToken.isNullOrBlank() -> completeCallbackAuth {
                repository.getUser(callbackToken)
            }
            callbackError != null -> _uiState.update { AuthUiState.Error(callbackError.userMessage()) }
            else -> {
                val activeAccount = _accountStore.value.accounts.find {
                    it.userId == _accountStore.value.activeUserId
                }
                if (activeAccount != null) {
                    viewModelScope.launch {
                        _uiState.update { AuthUiState.Loading }
                        when (val result = repository.getUser(activeAccount.accessToken)) {
                            is AuthResult.Success -> persistSignedInSession(result.session)
                            is AuthResult.ConfirmationRequired,
                            is AuthResult.Failure,
                            -> {
                                dismissEmailConfirmation(signOut = true)
                                _uiState.update { AuthUiState.SignedOut }
                            }
                        }
                    }
                } else if (!repository.isConfigured()) {
                    _uiState.update { AuthUiState.Error("Supabase no está configurado") }
                }
            }
        }
    }

    override fun onCleared() {
        removeCallbackListener()
        removePkceListener()
        super.onCleared()
    }

    private fun completeCallbackAuth(fetchSession: suspend () -> AuthResult) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = fetchSession()) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> {
                    clearAuthAccessToken()
                    _uiState.update { AuthUiState.Error("Debes confirmar tu correo antes de iniciar sesión.") }
                }
                is AuthResult.Failure -> {
                    clearAuthAccessToken()
                    _uiState.update { AuthUiState.Error(result.message) }
                }
            }
        }
    }

    fun signUp(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            // A PKCE challenge keeps the confirmation link from carrying the session token in its
            // URL fragment; the verifier is persisted so the callback can redeem the code.
            val pkce = pkceChallengeFactory()
            when (val result = repository.signUpWithEmail(email, password, pkce?.codeChallenge)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> {
                    pkce?.let { saveEmailConfirmationVerifier(result.email, it.codeVerifier) }
                    _uiState.update { AuthUiState.AwaitingEmailConfirmation(email = result.email) }
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    /** Resends the signup confirmation email while the user waits on the confirmation screen. */
    fun resendConfirmationEmail() {
        val current = _uiState.value as? AuthUiState.AwaitingEmailConfirmation ?: return
        if (current.isResending) return
        _uiState.update { current.copy(isResending = true, resendMessage = null) }
        viewModelScope.launch {
            val refreshed = pkceChallengeFactory()
            val result = repository.resendConfirmationEmail(current.email)
            if (refreshed != null) {
                saveEmailConfirmationVerifier(current.email, refreshed.codeVerifier)
            }
            _uiState.update { state ->
                val awaiting = state as? AuthUiState.AwaitingEmailConfirmation ?: return@update state
                awaiting.copy(
                    isResending = false,
                    resendMessage = when (result) {
                        ResendConfirmationResult.Sent ->
                            "Reenvío solicitado. Si tu cuenta necesita confirmación, recibirás un correo. " +
                                "Si te registraste con GitHub o Google, inicia sesión con ese proveedor."
                        ResendConfirmationResult.RateLimited ->
                            "Ya enviamos un correo hace poco. Espera un minuto antes de reintentar."
                        is ResendConfirmationResult.Failure -> result.message
                    },
                )
            }
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = repository.signInWithEmail(email, password)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> _uiState.update {
                    AuthUiState.AwaitingEmailConfirmation(email = email)
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun launchOAuth(provider: AuthProvider) {
        viewModelScope.launch {
            val pkce = pkceChallengeFactory()
            launchAuthRedirect(
                repository.getOAuthLoginUrl(
                    provider = provider.value,
                    redirectTo = getBrowserOrigin(),
                    codeChallenge = pkce?.codeChallenge,
                ),
            )
        }
    }

    fun switchAccount(userId: String) {
        val account = _accountStore.value.accounts.find { it.userId == userId } ?: return
        val nextStore = switchActiveAccount(userId)
        _accountStore.update { nextStore }
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = repository.getUser(account.accessToken)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired,
                is AuthResult.Failure,
                -> _uiState.update { AuthUiState.Error("No se pudo cambiar de cuenta.") }
            }
        }
    }

    /**
     * Clears the pending confirmation state so the user can correct the address, or signs the
     * active account out when [signOut] is true.
     */
    fun dismissEmailConfirmation(signOut: Boolean = false) {
        val currentState = _uiState.value
        (currentState as? AuthUiState.AwaitingEmailConfirmation)?.email
            ?.let(::clearEmailConfirmationVerifiers)
        val activeToken = (currentState as? AuthUiState.SignedIn)?.session?.accessToken
            ?: _accountStore.value.accounts
                .find { it.userId == _accountStore.value.activeUserId }
                ?.accessToken
        val nextStore = removeActiveAccount()
        _accountStore.update { nextStore }
        clearAuthAccessToken()
        _uiState.update { AuthUiState.SignedOut }
        if (signOut && !activeToken.isNullOrBlank()) {
            viewModelScope.launch { repository.signOut(activeToken) }
        }
    }

    private fun persistSignedInSession(session: AuthSession) {
        val userId = session.user?.id.orEmpty()
        val email = session.user?.email.orEmpty()
        if (userId.isNotBlank() && email.isNotBlank()) {
            val nextStore = saveAccountSession(
                SavedAccount(userId = userId, email = email, accessToken = session.accessToken),
            )
            _accountStore.update { nextStore }
        }
        session.accessToken.takeIf { it.isNotBlank() }?.let(::saveAuthAccessToken)
        // The confirmation link has served its purpose; drop the verifiers it could have used.
        email.takeIf { it.isNotBlank() }?.let(::clearEmailConfirmationVerifiers)
        _uiState.update { AuthUiState.SignedIn(session) }
    }

    fun activeAccessToken(): String? =
        (uiState.value as? AuthUiState.SignedIn)?.session?.accessToken
}
