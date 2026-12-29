package lat.medicina.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import lat.medicina.shared.data.repository.SupabaseAuthRepository
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.AuthResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertFailsWith

/**
 * Guards the native Google sign-in exchange: the ID token goes to GoTrue's `id_token` grant
 * with the nonce, and a rejected response must never surface a session even when the body
 * contains a token field.
 */
class GoogleTokenExchangeTest {

    private val config = AuthConfig(
        supabaseUrl = "https://example.supabase.co",
        publishableKey = "sb_publishable_test"
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun capturingClient(
        body: String,
        status: HttpStatusCode,
        captured: MutableList<HttpRequestData>,
    ): HttpClient = HttpClient(MockEngine { request ->
        captured.add(request)
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
    }) {
        install(ContentNegotiation) { json(this@GoogleTokenExchangeTest.json) }
    }

    @Test
    fun googleTokenExchangePostsIdTokenGrant() = runTest {
        val captured = mutableListOf<HttpRequestData>()
        val client = capturingClient(
            body = """{"access_token":"session","user":{"id":"u","email":"test@example.org"}}""",
            status = HttpStatusCode.OK,
            captured = captured,
        )
        val repository = SupabaseAuthRepository(client, config)

        val result = repository.signInWithGoogle("fake-id-token", "fake-nonce")

        assertIs<AuthResult.Success>(result)
        assertEquals("session", result.session.accessToken)
        assertEquals("u", result.session.user?.id)
        assertEquals("test@example.org", result.session.user?.email)

        val request = captured.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/auth/v1/token", request.url.encodedPath)
        assertEquals("id_token", request.url.parameters["grant_type"])
        assertEquals("sb_publishable_test", request.headers["apikey"])

        val payload = json.parseToJsonElement((request.body as TextContent).text)
        assertEquals("google", payload.jsonObject["provider"]!!.jsonPrimitive.content)
        assertEquals("fake-id-token", payload.jsonObject["id_token"]!!.jsonPrimitive.content)
        assertEquals("fake-nonce", payload.jsonObject["nonce"]!!.jsonPrimitive.content)
    }

    @Test
    fun rejectedGoogleTokenFailsEvenWhenTheBodyCarriesAToken() = runTest {
        val captured = mutableListOf<HttpRequestData>()
        val client = capturingClient(
            body = """{"access_token":"session","error_code":"invalid_grant"}""",
            status = HttpStatusCode.Unauthorized,
            captured = captured,
        )
        val repository = SupabaseAuthRepository(client, config)

        val result = repository.signInWithGoogle("fake-id-token", "fake-nonce")

        assertIs<AuthResult.Failure>(result)
        assertEquals(1, captured.size)
    }

    @Test
    fun blankGoogleTokenIsRejectedBeforeAnyNetworkCall() = runTest {
        val captured = mutableListOf<HttpRequestData>()
        val client = capturingClient(
            body = """{"access_token":"session"}""",
            status = HttpStatusCode.OK,
            captured = captured,
        )
        val repository = SupabaseAuthRepository(client, config)

        assertIs<AuthResult.Failure>(repository.signInWithGoogle("", "fake-nonce"))
        assertIs<AuthResult.Failure>(repository.signInWithGoogle("fake-id-token", ""))
        assertEquals(0, captured.size)
    }

    @Test
    fun rejectedSessionsPromptForSignInButOutagesDoNot() = runTest {
        for (status in listOf(
            HttpStatusCode.Unauthorized,
            HttpStatusCode.Forbidden,
            HttpStatusCode.ServiceUnavailable,
        )) {
            val client = capturingClient("{}", status, mutableListOf())
            val result = SupabaseAuthRepository(client, config).getUser("saved")
            val message = assertIs<AuthResult.Failure>(result).message
            assertEquals(status != HttpStatusCode.ServiceUnavailable, message.contains("iniciar sesión"))
            client.close()
        }
    }

    @Test
    fun rejectedGoogleSignInReportsFixedMessagesWithoutProviderDetails() = runTest {
        val expectations = mapOf(
            HttpStatusCode.BadRequest to "El servicio rechazó el acceso con Google. Vuelve a elegir tu cuenta.",
            HttpStatusCode.Unauthorized to "El servicio rechazó el acceso con Google. Vuelve a elegir tu cuenta.",
            HttpStatusCode.Forbidden to "El servicio rechazó el acceso con Google. Vuelve a elegir tu cuenta.",
            HttpStatusCode.TooManyRequests to "Demasiados intentos. Espera un momento y vuelve a intentarlo.",
            HttpStatusCode.ServiceUnavailable to "No se pudo iniciar sesión con Google",
        )
        for ((status, expected) in expectations) {
            val client = capturingClient("""{"msg":"private"}""", status, mutableListOf())
            val result = SupabaseAuthRepository(client, config).signInWithGoogle("fake-id-token", "fake-nonce")
            val message = assertIs<AuthResult.Failure>(result).message
            assertEquals(expected, message)
            client.close()
        }
    }

    @Test
    fun googleSignInNetworkFailureReportsConnectionMessage() = runTest {
        val client = HttpClient(MockEngine { throw IOException("private") }) {
            install(ContentNegotiation) { json() }
        }
        val result = SupabaseAuthRepository(client, config).signInWithGoogle("fake-id-token", "fake-nonce")
        val message = assertIs<AuthResult.Failure>(result).message
        assertEquals("No se pudo conectar. Revisa tu conexión y vuelve a intentarlo.", message)
        client.close()
    }

    @Test
    fun googleSignInCancellationPropagates() = runTest {
        val client = HttpClient(MockEngine { throw CancellationException("private") }) {
            install(ContentNegotiation) { json() }
        }
        assertFailsWith<CancellationException> {
            SupabaseAuthRepository(client, config).signInWithGoogle("fake-id-token", "fake-nonce")
        }
        client.close()
    }
}
