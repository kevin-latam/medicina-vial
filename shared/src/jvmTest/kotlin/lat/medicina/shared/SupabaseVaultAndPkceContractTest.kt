package lat.medicina.shared

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.repository.SupabaseAuthRepository
import lat.medicina.shared.data.repository.SupabaseCertificateRepository
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.AuthResult
import lat.medicina.shared.domain.model.ResendConfirmationResult

class SupabaseVaultAndPkceContractTest {
    @Test
    fun oauthUrlIncludesPkceChallengeAndExchangesCodeOverBackchannel() = runTest {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val request = RecordedRequest(
                path = exchange.requestURI.path,
                query = exchange.requestURI.query.orEmpty(),
                method = exchange.requestMethod,
                apiKey = exchange.requestHeaders.getFirst("apikey"),
                body = exchange.requestBody.bufferedReader().use { it.readText() },
            )
            requests.add(request)
            val responseBody = """
                {
                  "access_token": "jwt-pkce-token",
                  "refresh_token": "refresh-pkce-token",
                  "user": { "id": "user-pkce-1", "email": "pkce@medicina.lat" }
                }
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, responseBody.size.toLong())
            exchange.responseBody.use { it.write(responseBody) }
        }
        server.start()

        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val authRepo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(supabaseUrl = baseUrl, publishableKey = "test-anon-key"),
            )

            val loginUrl = authRepo.getOAuthLoginUrl(
                provider = "google",
                redirectTo = "https://medicina.lat",
                codeChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            )
            assertTrue(loginUrl.contains("code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"))
            assertTrue(loginUrl.contains("code_challenge_method=s256"))

            val result = authRepo.exchangePkceCode(
                authCode = "auth-code-123",
                codeVerifier = "verifier-xyz-456",
            )
            assertTrue(result is AuthResult.Success)
            assertEquals("jwt-pkce-token", result.session.accessToken)
            assertEquals("user-pkce-1", result.session.user?.id)

            assertEquals(1, requests.size)
            assertEquals("/auth/v1/token", requests[0].path)
            assertEquals("grant_type=pkce", requests[0].query)
            assertEquals("POST", requests[0].method)
            assertEquals("test-anon-key", requests[0].apiKey)
            assertTrue(requests[0].body.contains(""""auth_code":"auth-code-123""""))
            assertTrue(requests[0].body.contains(""""code_verifier":"verifier-xyz-456""""))
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun signupRequiringEmailConfirmationIsReportedAsConfirmationRequired() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            // Supabase returns the created user at the top level, with no access token,
            // when the project requires email confirmation.
            val body = """
                {
                  "id": "user-unconfirmed-1",
                  "email": "pending@medicina.lat",
                  "confirmation_sent_at": "2026-12-18T15:00:00Z"
                }
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.signUpWithEmail("pending@medicina.lat", "password123")
            assertTrue(result is AuthResult.ConfirmationRequired)
            assertEquals("pending@medicina.lat", result.email)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun signupSendsPkceChallengeWhenProvided() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var receivedBody: String? = null
        server.createContext("/") { exchange ->
            receivedBody = exchange.requestBody.readBytes().decodeToString()
            val body = """{"id":"user-pkce-1","email":"pkce@medicina.lat"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.signUpWithEmail("pkce@medicina.lat", "password123", "challenge-value")
            assertTrue(result is AuthResult.ConfirmationRequired)
            // Without these fields GoTrue emits an implicit-flow link that leaks the token
            // through the URL fragment.
            assertTrue(receivedBody!!.contains("\"code_challenge\":\"challenge-value\""))
            assertTrue(receivedBody!!.contains("\"code_challenge_method\":\"s256\""))
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun signupOmitsPkceFieldsWhenNoChallenge() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var receivedBody: String? = null
        server.createContext("/") { exchange ->
            receivedBody = exchange.requestBody.readBytes().decodeToString()
            val body = """{"id":"user-no-pkce","email":"nopkce@medicina.lat"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            repo.signUpWithEmail("nopkce@medicina.lat", "password123")
            assertTrue(!receivedBody!!.contains("code_challenge"))
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun emailConfirmationExchangeRetriesUntilAVerifierMatches() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var attempts = 0
        server.createContext("/auth/v1/token") { exchange ->
            attempts++
            val request = exchange.requestBody.readBytes().decodeToString()
            val succeeded = request.contains("correct-verifier")
            val body = if (succeeded) {
                """
                    {
                      "access_token": "jwt-confirmed",
                      "refresh_token": "refresh-confirmed",
                      "user": { "id": "user-confirmed", "email": "confirm@medicina.lat" }
                    }
                """.trimIndent().toByteArray()
            } else {
                """
                    {"code":400,"error_code":"bad_code_verifier","msg":"invalid flow state"}
                """.trimIndent().toByteArray()
            }
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(if (succeeded) 200 else 400, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.exchangeEmailConfirmationCode(
                authCode = "auth-code-1",
                codeVerifiers = listOf("stale-verifier", "correct-verifier"),
            )
            assertTrue(result is AuthResult.Success)
            assertEquals("jwt-confirmed", result.session.accessToken)
            assertEquals(2, attempts)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun emailConfirmationExchangeReportsFailureWhenNoVerifierMatches() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/v1/token") { exchange ->
            val body = """
                {"code":400,"error_code":"bad_code_verifier","msg":"invalid flow state"}
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(400, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.exchangeEmailConfirmationCode(
                authCode = "auth-code-2",
                codeVerifiers = listOf("only-verifier"),
            )
            assertTrue(result is AuthResult.Failure)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun signupWithAutoConfirmedUserReturnsSession() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = """
                {
                  "access_token": "jwt-signup-token",
                  "refresh_token": "refresh-signup-token",
                  "user": { "id": "user-confirmed-1", "email": "auto@medicina.lat" }
                }
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.signUpWithEmail("auto@medicina.lat", "password123")
            assertTrue(result is AuthResult.Success)
            assertEquals("jwt-signup-token", result.session.accessToken)
            assertEquals("user-confirmed-1", result.session.user?.id)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun passwordGrantSurfacesEmailNotConfirmedError() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/auth/v1/token") { exchange ->
            val body = """
                {"code":400,"error_code":"email_not_confirmed","msg":"Email not confirmed"}
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(400, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.signInWithEmail("pending@medicina.lat", "password123")
            assertTrue(result is AuthResult.Failure)
            assertTrue(result.message.contains("confirmar"), result.message)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun resendConfirmationEmailPostsSignupTypeAndReportsSuccess() = runTest {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            requests.add(
                RecordedRequest(
                    path = exchange.requestURI.path,
                    query = exchange.requestURI.query.orEmpty(),
                    method = exchange.requestMethod,
                    apiKey = exchange.requestHeaders.getFirst("apikey"),
                    body = exchange.requestBody.bufferedReader().use { it.readText() },
                ),
            )
            val body = """{"message_id":"msg-1"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val result = repo.resendConfirmationEmail("pending@medicina.lat")
            assertEquals(ResendConfirmationResult.Sent, result)
            assertEquals("/auth/v1/resend", requests.single().path)
            assertTrue(requests.single().body.contains(""""type":"signup""""))
            assertTrue(requests.single().body.contains(""""email":"pending@medicina.lat""""))
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun resendConfirmationEmailReportsRateLimitDistinctly() = runTest {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = """
                {"code":429,"error_code":"over_email_send_rate_limit","msg":"email rate limit exceeded"}
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(429, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            assertEquals(
                ResendConfirmationResult.RateLimited,
                repo.resendConfirmationEmail("pending@medicina.lat"),
            )
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun resendConfirmationEmailReportsRateLimitWhenGoTrueAnswersWithHttp200() = runTest {
        // GoTrue reports the email-send throttle in the response body and still answers 200.
        // Trusting the status alone told the user the mail was on its way when nothing had
        // been sent, so the body has to be inspected even on a successful status.
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = """
                {"code":0,"error_code":"over_email_send_rate_limit","msg":"email rate limit exceeded"}
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseAuthRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            assertEquals(
                ResendConfirmationResult.RateLimited,
                repo.resendConfirmationEmail("pending@medicina.lat"),
            )
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun homeExamDeliveryQueriesDecryptedViewInsteadOfRawTable() = runTest {
        val paths = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            paths.add(exchange.requestURI.path)
            val body = """
                [
                  {
                    "delivery_id": "del-1",
                    "cert_id": "cert-1",
                    "holder_full_name": "PÉREZ, MARÍA",
                    "holder_cedula": "V 20.123.456",
                    "city": "Caracas",
                    "address": "Av. Principal 10",
                    "whatsapp_number": "+584125551234",
                    "fee_usd": 15,
                    "fee_ves": 900.0,
                    "paid": true,
                    "status": "SCHEDULED_PENDING"
                  }
                ]
            """.trimIndent().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()

        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repo = SupabaseCertificateRepository(
                client = client,
                config = AuthConfig(
                    supabaseUrl = "http://127.0.0.1:${server.address.port}",
                    publishableKey = "test-key",
                ),
            )
            val delivery = repo.findHomeExamDelivery("token", "cert-1").getOrThrow()
            assertNotNull(delivery)
            assertEquals("PÉREZ, MARÍA", delivery.holderFullName)
            assertEquals("Av. Principal 10", delivery.address)
            assertEquals(listOf("/rest/v1/user_home_exam_deliveries_view"), paths)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    @Test
    fun signupAcceptsNestedUserWithoutSession() = runTest {
        val result = signupResponse(
            """{"user":{"id":"user-nested","email":"person_under@yahoo.com"},"session":null}""",
        )
        assertTrue(result is AuthResult.ConfirmationRequired)
        assertEquals("person_under@yahoo.com", result.email)
    }

    @Test
    fun signupRejectsErrorsEvenWhenAUserIdOrTokenIsPresent() = runTest {
        for (status in listOf(200, 500)) {
            val result = signupResponse(
                """{"id":"user-1","access_token":"invalid-token","error_code":"unexpected_failure","msg":"Error sending confirmation email"}""",
                status,
            )
            assertTrue(result is AuthResult.Failure)
            assertEquals("Error sending confirmation email", result.message)
        }
    }

    @Test
    fun signupRejectsHttpFailureEvenWithoutAnErrorCode() = runTest {
        val result = signupResponse(
            """{"id":"user-1","msg":"Error sending confirmation email"}""",
            500,
        )
        assertTrue(result is AuthResult.Failure)
        assertEquals("Error sending confirmation email", result.message)
    }

    private suspend fun signupResponse(body: String, status: Int = 200): AuthResult {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val response = body.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, response.size.toLong())
            exchange.responseBody.use { it.write(response) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return try {
            SupabaseAuthRepository(
                client,
                AuthConfig("http://127.0.0.1:${server.address.port}", "test-key"),
            ).signUpWithEmail("person_under@yahoo.com", "password123")
        } finally {
            client.close()
            server.stop(0)
        }
    }

    private data class RecordedRequest(
        val path: String,
        val query: String,
        val method: String,
        val apiKey: String?,
        val body: String,
    )
}
