package lat.medicina.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.AuthSession
import lat.medicina.shared.domain.model.AuthUser
import lat.medicina.shared.domain.model.ResendConfirmationResult
import lat.medicina.shared.domain.repository.AuthRepository

@Serializable
private data class EmailRequest(val email: String, val password: String)

/**
 * Signup payload. Sending [codeChallenge] makes GoTrue create a PKCE flow state, so the
 * confirmation link returns `?code=` instead of putting the session token in the URL fragment.
 */
@Serializable
private data class SignupRequest(
    val email: String,
    val password: String,
    @SerialName("code_challenge") val codeChallenge: String? = null,
    @SerialName("code_challenge_method") val codeChallengeMethod: String? = null,
)

@Serializable
private data class GoogleTokenRequest(
    val provider: String,
    @SerialName("id_token") val idToken: String,
    val nonce: String,
)

@Serializable
private data class ResendRequest(val type: String, val email: String)

@Serializable
private data class PkceTokenRequest(
    @SerialName("auth_code") val authCode: String,
    @SerialName("code_verifier") val codeVerifier: String,
)

@Serializable
private data class SupabaseAuthResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseUser? = null,
    val code: Int? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
) {
    val errorMessage: String?
        get() = errorDescription ?: msg
}

/**
 * GoTrue signals an email-send throttle with `over_email_send_rate_limit` (or the shorter
 * `over_email_send_rate`) in the body, and it may do so with an HTTP 200. Older builds used
 * `over_request_email_send_rate_limit`.
 */
private fun SupabaseAuthResponse.isEmailSendRateLimited(): Boolean {
    val code = errorCode ?: return false
    return code.contains("email_send_rate_limit") || code == "over_email_send_rate"
}

@Serializable
private data class SupabaseSignupResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseSignupUser? = null,
    val id: String? = null,
    val email: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
)

@Serializable
private data class SupabaseUser(val id: String, val email: String? = null)

@Serializable
private data class SupabaseSignupUser(
    val id: String? = null,
    val email: String? = null,
)

private const val PKCE_CHALLENGE_METHOD = "s256"

@Suppress("TooManyFunctions")
class SupabaseAuthRepository(
    private val client: HttpClient,
    private val config: AuthConfig,
) : AuthRepository {
    override fun isConfigured(): Boolean =
        config.supabaseUrl.isNotBlank() && config.publishableKey.isNotBlank()

    override suspend fun signUpWithEmail(
        email: String,
        password: String,
        codeChallenge: String?,
    ): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")
        return safeAuthCall("No se pudo crear la cuenta") {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/signup") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(
                    SignupRequest(
                        email = email,
                        password = password,
                        codeChallenge = codeChallenge?.takeIf { it.isNotBlank() },
                        codeChallengeMethod = PKCE_CHALLENGE_METHOD
                            .takeIf { !codeChallenge.isNullOrBlank() },
                    ),
                )
            }
            toSignupResult(httpResponse.status.isSuccess(), httpResponse.body<SupabaseSignupResponse>(), email)
        }
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")
        return safeAuthCall("No se pudo iniciar sesión") {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=password") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email, password))
            }
            val payload = httpResponse.body<SupabaseAuthResponse>()
            when {
                payload.errorCode == "email_not_confirmed" -> AuthResult.ConfirmationRequired(email)
                !httpResponse.status.isSuccess() ->
                    AuthResult.Failure(friendlyAuthError(payload) ?: "No se pudo iniciar sesión")
                else -> toAuthResult(payload)
            }
        }
    }

    override suspend fun resendConfirmationEmail(email: String): ResendConfirmationResult {
        if (!isConfigured()) return ResendConfirmationResult.Failure("Supabase no está configurado")
        return try {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/resend") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(ResendRequest(type = "signup", email = email))
            }
            val payload = httpResponse.body<SupabaseAuthResponse>()
            when {
                // GoTrue reports the email-send throttle in the body with an HTTP 200, so the
                // error_code has to be inspected before the status is trusted. Checking the
                // status first reported a throttled resend as sent, and the user was told the
                // mail was on its way when no mail had left the platform.
                payload.isEmailSendRateLimited() -> ResendConfirmationResult.RateLimited
                httpResponse.status.isSuccess() && payload.errorCode == null && payload.errorDescription == null ->
                    ResendConfirmationResult.Sent
                else -> ResendConfirmationResult.Failure(
                    payload.errorMessage ?: "No se pudo reenviar el correo",
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            ResendConfirmationResult.Failure("No se pudo reenviar el correo")
        }
    }

    override suspend fun exchangePkceCode(authCode: String, codeVerifier: String): AuthResult = when {
        !isConfigured() -> AuthResult.Failure("Supabase no está configurado")
        authCode.isBlank() || codeVerifier.isBlank() -> AuthResult.Failure("Código PKCE inválido")
        else -> safeAuthCall("No se pudo completar el inicio de sesión PKCE") {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=pkce") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(PkceTokenRequest(authCode = authCode, codeVerifier = codeVerifier))
            }
            val payload = httpResponse.body<SupabaseAuthResponse>()
            if (!httpResponse.status.isSuccess()) {
                AuthResult.Failure(
                    payload.errorMessage ?: "No se pudo validar el código PKCE",
                )
            } else {
                toAuthResult(payload)
            }
        }
    }

    override suspend fun signInWithGoogle(idToken: String, nonce: String): AuthResult = when {
        !isConfigured() -> AuthResult.Failure("Supabase no está configurado")
        idToken.isBlank() || nonce.isBlank() -> AuthResult.Failure("Token de Google inválido")
        else -> safeAuthCall(
            "No se pudo iniciar sesión con Google",
            networkMessage = "No se pudo conectar. Revisa tu conexión y vuelve a intentarlo.",
        ) {
            val httpResponse = client.post(
                "${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=id_token",
            ) {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(GoogleTokenRequest(provider = "google", idToken = idToken, nonce = nonce))
            }
            if (!httpResponse.status.isSuccess()) {
                val reason = when (httpResponse.status) {
                    HttpStatusCode.TooManyRequests -> "Demasiados intentos. Espera un momento y vuelve a intentarlo."
                    HttpStatusCode.BadRequest, HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden ->
                        "El servicio rechazó el acceso con Google. Vuelve a elegir tu cuenta."
                    else -> "No se pudo iniciar sesión con Google"
                }
                AuthResult.Failure(reason)
            } else {
                toAuthResult(httpResponse.body<SupabaseAuthResponse>())
            }
        }
    }

    override suspend fun getUser(accessToken: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")
        return safeAuthCall("No se pudo verificar la sesión") {
            val response = client.get("${config.supabaseUrl.trimEnd('/')}/auth/v1/user") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
            }
            if (response.status == HttpStatusCode.Unauthorized ||
                response.status == HttpStatusCode.Forbidden
            ) {
                return@safeAuthCall AuthResult.Failure("Vuelve a iniciar sesión para continuar.")
            }
            if (!response.status.isSuccess()) {
                return@safeAuthCall AuthResult.Failure("No se pudo verificar la sesión")
            }
            val user = response.body<SupabaseUser>()
            AuthResult.Success(
                AuthSession(
                    accessToken = accessToken,
                    refreshToken = "",
                    user = AuthUser(user.id, user.email),
                ),
            )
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

    override fun getOAuthLoginUrl(
        provider: String,
        redirectTo: String,
        codeChallenge: String?,
    ): String {
        val baseUrl = config.supabaseUrl.trimEnd('/')
        val baseAuthorize = "$baseUrl/auth/v1/authorize?provider=${provider.encodeURLParameter()}" +
            "&redirect_to=${redirectTo.encodeURLParameter()}"
        return if (codeChallenge.isNullOrBlank()) {
            baseAuthorize
        } else {
            "$baseAuthorize&code_challenge=${codeChallenge.encodeURLParameter()}&code_challenge_method=s256"
        }
    }

    private suspend inline fun safeAuthCall(
        fallbackMessage: String,
        networkMessage: String = fallbackMessage,
        block: () -> AuthResult,
    ): AuthResult = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: IOException) {
        AuthResult.Failure(networkMessage)
    } catch (_: Throwable) {
        AuthResult.Failure(fallbackMessage)
    }

    private fun toAuthResult(response: SupabaseAuthResponse): AuthResult {
        val accessToken = response.accessToken
        val user = response.user
        if (accessToken.isNullOrBlank()) {
            return AuthResult.Failure(
                friendlyAuthError(response) ?: "Supabase rechazó la solicitud",
            )
        }
        return AuthResult.Success(
            AuthSession(
                accessToken = accessToken,
                refreshToken = response.refreshToken.orEmpty(),
                user = user?.let { AuthUser(it.id, it.email) },
            ),
        )
    }
}

private fun toSignupResult(
    isSuccess: Boolean,
    response: SupabaseSignupResponse,
    requestedEmail: String,
): AuthResult {
    val failure = AuthResult.Failure(
        response.errorDescription ?: response.msg ?: "Supabase rechazó la solicitud",
    )
    if (!isSuccess || response.errorCode != null) return failure
    val accessToken = response.accessToken
    val signedUpUser = response.user
        ?: response.id?.let { SupabaseSignupUser(id = it, email = response.email) }
    // Supabase returns the created user at the top level (no access token) when the
    // project requires email confirmation.
    return if (accessToken.isNullOrBlank()) {
        if (!signedUpUser?.id.isNullOrBlank()) {
            AuthResult.ConfirmationRequired(signedUpUser.email ?: requestedEmail)
        } else {
            failure
        }
    } else {
        AuthResult.Success(
            AuthSession(
                accessToken = accessToken,
                refreshToken = response.refreshToken.orEmpty(),
                user = signedUpUser?.let { AuthUser(it.id.orEmpty(), it.email) },
            ),
        )
    }
}

/**
 * Maps a Supabase `error_code` to an actionable message, falling back to the raw payload text.
 */
private fun friendlyAuthError(response: SupabaseAuthResponse): String? = when (response.errorCode) {
    "email_not_confirmed" -> "Debes confirmar tu correo antes de iniciar sesión. Revisa tu bandeja de entrada."
    "invalid_credentials" -> "Correo o contraseña incorrectos."
    "over_email_send_rate_limit", "over_email_send_rate" ->
        "Demasiados correos enviados. Espera un momento e inténtalo de nuevo."
    "email_address_invalid" -> "El correo electrónico no es válido."
    else -> response.errorMessage
}
