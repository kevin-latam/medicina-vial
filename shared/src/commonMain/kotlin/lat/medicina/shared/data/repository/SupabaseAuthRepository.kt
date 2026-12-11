package lat.medicina.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.AuthSession
import lat.medicina.shared.domain.model.AuthUser
import lat.medicina.shared.domain.repository.AuthRepository

@Serializable
private data class EmailRequest(val email: String, val password: String)

@Serializable
private data class SupabaseAuthResponse(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val user: SupabaseUser? = null,
    val error_description: String? = null,
    val msg: String? = null
)

@Serializable
private data class SupabaseUser(val id: String, val email: String? = null)

class SupabaseAuthRepository(
    private val client: HttpClient,
    private val config: AuthConfig
) : AuthRepository {

    override fun isConfigured(): Boolean =
        config.supabaseUrl.isNotBlank() && config.publishableKey.isNotBlank()

    override suspend fun signUpWithEmail(email: String, password: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return try {
            val response = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/signup") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email, password))
            }.body<SupabaseAuthResponse>()
            toAuthResult(response)
        } catch (error: Throwable) {
            AuthResult.Failure(error.message ?: "No se pudo crear la cuenta")
        }
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return try {
            val response = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=password") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email, password))
            }.body<SupabaseAuthResponse>()
            toAuthResult(response)
        } catch (error: Throwable) {
            AuthResult.Failure(error.message ?: "No se pudo iniciar sesión")
        }
    }

    override suspend fun getUser(accessToken: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return try {
            val user = client.get("${config.supabaseUrl.trimEnd('/')}/auth/v1/user") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
            }.body<SupabaseUser>()

            AuthResult.Success(
                AuthSession(
                    accessToken = accessToken,
                    refreshToken = "",
                    user = AuthUser(user.id, user.email)
                )
            )
        } catch (error: Throwable) {
            AuthResult.Failure(error.message ?: "No se pudo verificar la sesión")
        }
    }

    override suspend fun signOut(accessToken: String) {
        if (!isConfigured() || accessToken.isBlank()) return
        runCatching {
            client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/logout") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }
    }

    override fun getOAuthLoginUrl(provider: String, redirectTo: String): String {
        val baseUrl = config.supabaseUrl.trimEnd('/')
        return "$baseUrl/auth/v1/authorize?provider=$provider&redirect_to=${redirectTo.encodeURLParameter()}"
    }

    private fun toAuthResult(response: SupabaseAuthResponse): AuthResult {
        val accessToken = response.access_token
        val user = response.user
        if (accessToken.isNullOrBlank()) {
            return AuthResult.Failure(response.error_description ?: response.msg ?: "Supabase rechazó la solicitud")
        }

        return AuthResult.Success(
            AuthSession(
                accessToken = accessToken,
                refreshToken = response.refresh_token.orEmpty(),
                user = user?.let { AuthUser(it.id, it.email) }
            )
        )
    }
}
