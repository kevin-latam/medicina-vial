package lat.medicina.shared.presentation

import androidx.compose.runtime.staticCompositionLocalOf

sealed interface GoogleSignInResult {
    class Token(val idToken: String, val nonce: String) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data class Failure(val message: String) : GoogleSignInResult
    data object Unavailable : GoogleSignInResult
}

fun interface GoogleSignIn {
    suspend fun request(): GoogleSignInResult
}

val LocalGoogleSignIn = staticCompositionLocalOf<GoogleSignIn?> { null }
