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
import lat.medicina.shared.domain.model.SavedAccount
import lat.medicina.shared.domain.repository.AuthRepository
import lat.medicina.shared.domain.service.PkceCallback
import lat.medicina.shared.domain.service.addAuthCallbackListener
import lat.medicina.shared.domain.service.addPkceCallbackListener
import lat.medicina.shared.domain.service.clearAuthAccessToken
import lat.medicina.shared.domain.service.createPkceChallenge
import lat.medicina.shared.domain.service.getBrowserOrigin
import lat.medicina.shared.domain.service.launchAuthRedirect
import lat.medicina.shared.domain.service.loadAccountStore
import lat.medicina.shared.domain.service.readAuthCallbackAccessToken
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
}

class AuthViewModel(
    private val repository: AuthRepository,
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
        val callbackToken = if (pkceCallback == null) readAuthCallbackAccessToken() else null
        when {
            pkceCallback != null -> completeCallbackAuth {
                repository.exchangePkceCode(pkceCallback.authCode, pkceCallback.codeVerifier)
            }
            !callbackToken.isNullOrBlank() -> completeCallbackAuth {
                repository.getUser(callbackToken)
            }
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
                                signOutActiveAccount()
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
            when (val result = repository.signUpWithEmail(email, password)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> _uiState.update {
                    AuthUiState.Error(
                        "Cuenta creada. Confirma tu correo (${result.email}) antes de iniciar sesión.",
                    )
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun signIn(email: String, password: String) {
        viewModelScope.launch {
            _uiState.update { AuthUiState.Loading }
            when (val result = repository.signInWithEmail(email, password)) {
                is AuthResult.Success -> persistSignedInSession(result.session)
                is AuthResult.ConfirmationRequired -> _uiState.update {
                    AuthUiState.Error("Debes confirmar tu correo antes de iniciar sesión.")
                }
                is AuthResult.Failure -> _uiState.update { AuthUiState.Error(result.message) }
            }
        }
    }

    fun launchOAuth(provider: AuthProvider) {
        viewModelScope.launch {
            val pkce = createPkceChallenge()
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

    fun signOutActiveAccount() {
        val currentState = _uiState.value
        val activeToken = (currentState as? AuthUiState.SignedIn)?.session?.accessToken
            ?: _accountStore.value.accounts
                .find { it.userId == _accountStore.value.activeUserId }
                ?.accessToken
        val nextStore = removeActiveAccount()
        _accountStore.update { nextStore }
        clearAuthAccessToken()
        _uiState.update { AuthUiState.SignedOut }
        if (!activeToken.isNullOrBlank()) {
            viewModelScope.launch { repository.signOut(activeToken) }
        }
    }

    fun signOut() {
        signOutActiveAccount()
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
        _uiState.update { AuthUiState.SignedIn(session) }
    }

    fun activeAccessToken(): String? =
        (uiState.value as? AuthUiState.SignedIn)?.session?.accessToken
}
