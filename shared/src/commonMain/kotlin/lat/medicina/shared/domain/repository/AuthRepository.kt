package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.AuthResult

interface AuthRepository {
    suspend fun signUpWithEmail(email: String, password: String): AuthResult
    suspend fun signInWithEmail(email: String, password: String): AuthResult
    suspend fun exchangePkceCode(authCode: String, codeVerifier: String): AuthResult =
        AuthResult.Failure("PKCE no está soportado")
    suspend fun getUser(accessToken: String): AuthResult
    suspend fun signOut(accessToken: String) = Unit
    fun getOAuthLoginUrl(
        provider: String,
        redirectTo: String,
        codeChallenge: String? = null,
    ): String
    fun isConfigured(): Boolean
}
