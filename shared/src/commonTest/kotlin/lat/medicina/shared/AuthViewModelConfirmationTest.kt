package lat.medicina.shared

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import lat.medicina.shared.domain.model.AccountStoreState
import lat.medicina.shared.domain.model.AuthProvider
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.AuthSession
import lat.medicina.shared.domain.model.AuthUser
import lat.medicina.shared.domain.model.ResendConfirmationResult
import lat.medicina.shared.domain.model.SavedAccount
import lat.medicina.shared.domain.repository.AccountPersistence
import lat.medicina.shared.domain.repository.AuthRepository
import lat.medicina.shared.domain.service.PkceCallback
import lat.medicina.shared.domain.service.PkceChallenge
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.AuthViewModel
import lat.medicina.shared.presentation.GoogleSignIn
import lat.medicina.shared.presentation.GoogleSignInResult
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Covers the email-confirmation flow: signup that needs confirmation parks the UI on the
 * confirmation screen, resend reports its outcome, and sign-in on an unconfirmed account
 * lands on the same screen instead of a generic error.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelConfirmationTest {

    private val testDispatcher = StandardTestDispatcher()
    private val storage = object : AccountPersistence {
        var saved = AccountStoreState()
        override suspend fun load() = saved
        override suspend fun save(account: SavedAccount): AccountStoreState {
            saved = AccountStoreState(account.userId, saved.withoutUser(account.userId).accounts + account)
            return saved
        }
        override suspend fun remove(userId: String) {
            saved = saved.withoutUser(userId)
        }
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        // Unregister platform callbacks before removing the dispatcher used by viewModelScope.
        try {
            store.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    /** Deterministic stand-in for the wasm factory, which awaits a real `crypto.subtle` promise. */
    private val testPkce = suspend {
        PkceChallenge(codeVerifier = "verifier-1", codeChallenge = "challenge-1")
    }

    private val store = ViewModelStore()

    private fun createViewModel(
        repository: AuthRepository,
        pkceChallengeFactory: suspend () -> PkceChallenge?,
        persistence: AccountPersistence,
        openProvider: (String) -> Boolean = { false },
    ): AuthViewModel = ViewModelProvider.create(
        store,
        viewModelFactory {
            initializer { AuthViewModel(repository, pkceChallengeFactory, persistence, openProvider) }
        },
    )[AuthViewModel::class]

    private class FakeAuthRepository(
        var signUpResult: AuthResult = AuthResult.ConfirmationRequired("pending@medicina.lat"),
        var signInResult: AuthResult = AuthResult.Failure("Correo o contraseña incorrectos."),
        var resendResult: ResendConfirmationResult = ResendConfirmationResult.Sent,
    ) : AuthRepository {
        var resendCalls: Int = 0
        var lastResendEmail: String? = null

        var lastSignupChallenge: String? = null
        var exchanges = 0

        var googleRequest: Pair<String, String>? = null
        var restoreFailure: AuthResult.Failure? = null

        override suspend fun signInWithGoogle(idToken: String, nonce: String): AuthResult {
            googleRequest = idToken to nonce
            return signInResult
        }

        override suspend fun exchangePkceCode(authCode: String, codeVerifier: String): AuthResult {
            exchanges++
            return if (authCode == "callback" && codeVerifier == "verifier-1") {
                AuthResult.Success(AuthSession("test-session", "", null))
            } else {
                AuthResult.Failure("Invalid callback")
            }
        }

        override suspend fun signUpWithEmail(
            email: String,
            password: String,
            codeChallenge: String?,
        ): AuthResult {
            lastSignupChallenge = codeChallenge
            return signUpResult
        }

        override suspend fun signInWithEmail(email: String, password: String): AuthResult = signInResult

        override suspend fun resendConfirmationEmail(email: String): ResendConfirmationResult {
            resendCalls++
            lastResendEmail = email
            return resendResult
        }

        override suspend fun getUser(accessToken: String): AuthResult =
            restoreFailure ?: AuthResult.Success(
                AuthSession(
                    accessToken = accessToken,
                    refreshToken = "",
                    user = AuthUser("user-1", "user@medicina.lat"),
                ),
            )

        override fun getOAuthLoginUrl(
            provider: String,
            redirectTo: String,
            codeChallenge: String?
        ): String =
            "https://example.supabase.co/auth/v1/authorize?provider=$provider"

        override fun isConfigured(): Boolean = true
    }

    @Test
    fun returningFromAddAccountPreservesVerifiedSessionAndKeepsTokenOutOfDrawer() = runTest {
        val original = AuthSession("fake-token", "", AuthUser("user-1", "one@example.com"))
        val repository = FakeAuthRepository(signInResult = AuthResult.Success(original))
        val vm = createViewModel(repository, testPkce, storage)
        vm.signIn("one@example.com", "password123")
        advanceUntilIdle()
        vm.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()
        vm.returnToForm()
        assertEquals(original, vm.session.value)
        assertEquals("user-1", vm.accountStore.value.activeUserId)
        assertTrue(vm.accountStore.value.accounts.all { it.accessToken.isEmpty() })
        vm.signOut()
        advanceUntilIdle()
        assertNull(vm.session.value)
        assertNull(vm.accountStore.value.activeUserId)
    }

    @Test
    fun cancellingProviderBeforeChallengeCompletesDoesNotRedirect() = runTest {
        var launched = false
        val vm = createViewModel(FakeAuthRepository(), testPkce, storage) { launched = true; true }
        vm.launchOAuth(AuthProvider.GOOGLE)
        vm.returnToForm()
        advanceUntilIdle()
        assertTrue(!launched)
        assertIs<AuthUiState.SignedOut>(vm.uiState.value)
    }

    @Test
    fun providerCallbackSignsInWithoutASecondClick() = runTest(testDispatcher) {
        val repository = FakeAuthRepository()
        var launches = 0
        val viewModel = createViewModel(repository, testPkce, storage) {
            launches++
            true
        }
        repeat(2) { viewModel.launchOAuth(AuthProvider.GOOGLE) }
        advanceUntilIdle()
        assertEquals(1, launches)
        assertIs<AuthUiState.Connecting>(viewModel.uiState.value)
        viewModel.handleCallback(PkceCallback("callback", "verifier-1"))
        advanceUntilIdle()
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)
        assertEquals(1, repository.exchanges)
        viewModel.signOut()
        advanceUntilIdle()
    }

    @Test
    fun providerLaunchFailureDoesNotLeaveAStuckSpinner() = runTest(testDispatcher) {
        val viewModel = createViewModel(FakeAuthRepository(), testPkce, storage) { false }
        viewModel.launchOAuth(AuthProvider.GOOGLE)
        advanceUntilIdle()
        assertIs<AuthUiState.Error>(viewModel.uiState.value)
    }

    @Test
    fun signupNeedingConfirmationParksUiOnConfirmationScreen() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(repository, testPkce, storage)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals("pending@medicina.lat", state.email)
        assertTrue(!state.isResending)
        assertNull(state.resendMessage)
    }

    @Test
    fun signUpNeverSendsABlankPkceChallenge() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(repository, testPkce, storage)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()

        // A blank challenge would make GoTrue create a PKCE flow state whose verifier could
        // never be verified, breaking the confirmation link entirely.
        assertTrue(repository.lastSignupChallenge?.isBlank() != true)
    }

    @Test
    fun resendConfirmationEmailReportsSuccessAndTargetsTheSameAddress() = runTest {
        val repository = FakeAuthRepository()
        var challenges = 0
        val viewModel = createViewModel(repository, persistence = storage, pkceChallengeFactory = {
            challenges++
            testPkce()
        })
        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()
        viewModel.resendConfirmationEmail()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(1, challenges)
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals(1, repository.resendCalls)
        assertEquals("pending@medicina.lat", repository.lastResendEmail)
        assertTrue(!state.isResending)
        assertTrue(
            state.resendMessage?.contains("Reenvío solicitado") == true,
            "expected a success message, was: ${state.resendMessage}",
        )
    }

    @Test
    fun resendConfirmationEmailSurfacesRateLimitWithoutLeavingTheScreen() = runTest {
        val repository = FakeAuthRepository(resendResult = ResendConfirmationResult.RateLimited)
        val viewModel = createViewModel(repository, testPkce, storage)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()
        viewModel.resendConfirmationEmail()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertTrue(
            state.resendMessage?.contains("Espera un minuto") == true,
            "expected a rate-limit message, was: ${state.resendMessage}",
        )
    }

    @Test
    fun signInOnUnconfirmedAccountLandsOnConfirmationScreen() = runTest {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.ConfirmationRequired("pending@medicina.lat"),
        )
        val viewModel = createViewModel(repository, testPkce, storage)

        viewModel.signIn("pending@medicina.lat", "password123")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals("pending@medicina.lat", state.email)
    }

    @Test
    fun confirmationInAnotherBrowserRequiresSuccessfulSignInNotAnotherEmail() = runTest {
        val email = "pending@example.com"
        val repository = FakeAuthRepository(
            signUpResult = AuthResult.ConfirmationRequired(email),
            signInResult = AuthResult.ConfirmationRequired(email),
        )
        val viewModel = createViewModel(repository, testPkce, storage)
        viewModel.signUp(email, "password123")
        advanceUntilIdle()
        viewModel.signIn(email, "password123")
        advanceUntilIdle()
        val pending = assertIs<AuthUiState.AwaitingEmailConfirmation>(viewModel.uiState.value)
        assertTrue(!pending.resendMessage.isNullOrBlank())

        repository.signInResult = AuthResult.Success(AuthSession("test-session", "", null))
        viewModel.signIn(email, "password123")
        advanceUntilIdle()
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)
        assertEquals(0, repository.resendCalls)
        viewModel.signOut()
        advanceUntilIdle()
    }

    @Test
    fun nativeGoogleTokenSkipsTheBrowserAndExchangesTheIdToken() = runTest(testDispatcher) {
        val repository = FakeAuthRepository(
            signInResult = AuthResult.Success(AuthSession("google-session", "", null)),
        )
        var launches = 0
        val viewModel = createViewModel(repository, testPkce, storage) {
            launches++
            true
        }
        viewModel.launchOAuth(
            AuthProvider.GOOGLE,
            GoogleSignIn { GoogleSignInResult.Token("test-token", "test-nonce") },
        )
        advanceUntilIdle()
        assertEquals("test-token" to "test-nonce", repository.googleRequest)
        assertEquals(0, launches)
        assertIs<AuthUiState.SignedIn>(viewModel.uiState.value)
        viewModel.signOut()
        advanceUntilIdle()
    }

    @Test
    fun nativeGoogleCancellationReturnsToSignedOutWithoutOpeningTheBrowser() =
        runTest(testDispatcher) {
            var launches = 0
            val viewModel = createViewModel(FakeAuthRepository(), testPkce, storage) {
                launches++
                true
            }
            viewModel.launchOAuth(
                AuthProvider.GOOGLE,
                GoogleSignIn { GoogleSignInResult.Cancelled },
            )
            advanceUntilIdle()
            assertEquals(0, launches)
            assertIs<AuthUiState.SignedOut>(viewModel.uiState.value)
        }

    @Test
    fun nativeGoogleFailureDoesNotOpenBrowser() = runTest(testDispatcher) {
        var launches = 0
        val viewModel = createViewModel(FakeAuthRepository(), testPkce, storage) {
            launches++
            true
        }
        viewModel.launchOAuth(
            AuthProvider.GOOGLE,
            GoogleSignIn { GoogleSignInResult.Failure("Interrumpido") },
        )
        advanceUntilIdle()
        assertEquals(0, launches)
        assertEquals(AuthUiState.Error("Interrumpido"), viewModel.uiState.value)
    }

    @Test
    fun nativeGoogleUnavailableFallsBackToTheBrowserPkceFlow() = runTest(testDispatcher) {
        var launches = 0
        val viewModel = createViewModel(FakeAuthRepository(), testPkce, storage) {
            launches++
            true
        }
        viewModel.launchOAuth(
            AuthProvider.GOOGLE,
            GoogleSignIn { GoogleSignInResult.Unavailable },
        )
        advanceUntilIdle()
        assertEquals(1, launches)
        assertIs<AuthUiState.Connecting>(viewModel.uiState.value)
        viewModel.returnToForm()
    }

    @Test
    fun dismissEmailConfirmationReturnsToSignedOut() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(repository, testPkce, storage)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()
        viewModel.returnToForm()
        advanceUntilIdle()

        assertEquals(AuthUiState.SignedOut, viewModel.uiState.value)
    }

    @Test
    fun failedStartupDoesNotSwitchAccountsOrDiscardStoredCredentials() = runTest(testDispatcher) {
        val original = SavedAccount("user-1", "user@medicina.lat", "fixture")
        storage.save(original)
        val repository = FakeAuthRepository().apply {
            restoreFailure = AuthResult.Failure("Vuelve a iniciar sesión.")
        }
        val viewModel = createViewModel(repository, testPkce, storage)
        advanceUntilIdle()
        assertEquals(AuthUiState.Error("Vuelve a iniciar sesión."), viewModel.uiState.value)
        assertNull(viewModel.session.value)
        assertEquals(listOf(original), storage.saved.accounts)
    }
}
