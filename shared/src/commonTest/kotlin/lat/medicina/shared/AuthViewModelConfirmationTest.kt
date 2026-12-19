package lat.medicina.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.AuthSession
import lat.medicina.shared.domain.model.AuthUser
import lat.medicina.shared.domain.model.ResendConfirmationResult
import lat.medicina.shared.domain.repository.AuthRepository
import lat.medicina.shared.domain.service.PkceChallenge
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.AuthViewModel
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

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Deterministic stand-in for the wasm factory, which awaits a real `crypto.subtle` promise. */
    private val testPkce = suspend {
        PkceChallenge(codeVerifier = "verifier-1", codeChallenge = "challenge-1")
    }

    private class FakeAuthRepository(
        var signUpResult: AuthResult = AuthResult.ConfirmationRequired("pending@medicina.lat"),
        var signInResult: AuthResult = AuthResult.Failure("Correo o contraseña incorrectos."),
        var resendResult: ResendConfirmationResult = ResendConfirmationResult.Sent,
    ) : AuthRepository {
        var resendCalls: Int = 0
        var lastResendEmail: String? = null
        var lastSignupChallenge: String? = null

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
            AuthResult.Success(
                AuthSession(
                    accessToken = accessToken,
                    refreshToken = "",
                    user = AuthUser("user-1", "user@medicina.lat"),
                ),
            )

        override fun getOAuthLoginUrl(
            provider: String,
            redirectTo: String,
            codeChallenge: String?,
        ): String = "https://example.supabase.co/auth/v1/authorize?provider=$provider"

        override fun isConfigured(): Boolean = true
    }

    @Test
    fun signupNeedingConfirmationParksUiOnConfirmationScreen() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = AuthViewModel(repository, testPkce)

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
        val viewModel = AuthViewModel(repository, testPkce)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()

        // A blank challenge would make GoTrue create a PKCE flow state whose verifier could
        // never be verified, breaking the confirmation link entirely.
        assertTrue(repository.lastSignupChallenge?.isBlank() != true)
    }

    @Test
    fun resendConfirmationEmailReportsSuccessAndTargetsTheSameAddress() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = AuthViewModel(repository, testPkce)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()
        viewModel.resendConfirmationEmail()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals(1, repository.resendCalls)
        assertEquals("pending@medicina.lat", repository.lastResendEmail)
        assertTrue(!state.isResending)
        assertTrue(
            state.resendMessage?.contains("Reenvío solicitado") == true &&
                state.resendMessage.contains("GitHub o Google"),
            "expected a success message, was: ${state.resendMessage}",
        )
    }

    @Test
    fun resendConfirmationEmailSurfacesRateLimitWithoutLeavingTheScreen() = runTest {
        val repository = FakeAuthRepository(resendResult = ResendConfirmationResult.RateLimited)
        val viewModel = AuthViewModel(repository, testPkce)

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
        val viewModel = AuthViewModel(repository, testPkce)

        viewModel.signIn("pending@medicina.lat", "password123")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertIs<AuthUiState.AwaitingEmailConfirmation>(state)
        assertEquals("pending@medicina.lat", state.email)
    }

    @Test
    fun dismissEmailConfirmationReturnsToSignedOut() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = AuthViewModel(repository, testPkce)

        viewModel.signUp("pending@medicina.lat", "password123")
        advanceUntilIdle()
        viewModel.dismissEmailConfirmation()
        advanceUntilIdle()

        assertEquals(AuthUiState.SignedOut, viewModel.uiState.value)
    }
}
