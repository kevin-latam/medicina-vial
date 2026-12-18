package lat.medicina.shared.domain.model

import kotlinx.serialization.Serializable

data class AuthConfig(
    val supabaseUrl: String,
    val publishableKey: String
)

data class AuthUser(
    val id: String,
    val email: String?
)

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val user: AuthUser?
)

enum class AuthProvider(val value: String) {
    GOOGLE("google"),
    GITHUB("github")
}

sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult

    /** Signup succeeded but Supabase requires email confirmation before signing in. */
    data class ConfirmationRequired(val email: String) : AuthResult

    data class Failure(val message: String) : AuthResult
}

@Serializable
data class SavedAccount(
    val userId: String,
    val email: String,
    val accessToken: String
)

@Serializable
data class AccountStoreState(
    val activeUserId: String? = null,
    val accounts: List<SavedAccount> = emptyList()
)
