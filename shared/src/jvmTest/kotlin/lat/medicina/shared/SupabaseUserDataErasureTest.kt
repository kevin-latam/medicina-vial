package lat.medicina.shared

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import lat.medicina.shared.data.repository.SupabaseCertificateRepository
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.repository.CertificateRepository
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SupabaseUserDataErasureTest {
    @Test
    fun delegatedDeletionUsesSelectedCertificateAndPropagatesFailures() = runTest {
        val requests = CopyOnWriteArrayList<Request>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val request = Request(
                path = exchange.requestURI.path,
                method = exchange.requestMethod,
                authorization = exchange.requestHeaders.getFirst("Authorization"),
                apiKey = exchange.requestHeaders.getFirst("apikey"),
                body = exchange.requestBody.bufferedReader().use { it.readText() },
            )
            requests.add(request)
            val status = if (request.authorization == "Bearer denied") 403 else 200
            val body = """{"deleted":true,"cert_id":"selected"}""".toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = HttpClient(CIO) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val repository: CertificateRepository = SupabaseCertificateRepository(
                client = client,
                config = AuthConfig("http://127.0.0.1:${server.address.port}", "test-key"),
            )
            assertTrue(repository.deleteUserCertificate("token", "selected").getOrThrow())
            repository.deleteAllUserData("token").getOrThrow()
            assertTrue(repository.deleteUserCertificate("denied", "selected").isFailure)

            assertEquals(
                listOf(
                    "/rest/v1/rpc/delete_user_certificate",
                    "/rest/v1/rpc/delete_all_user_data",
                    "/rest/v1/rpc/delete_user_certificate",
                ),
                requests.map { it.path },
            )
            assertTrue(requests.all { it.method == "POST" && it.apiKey == "test-key" })
            assertEquals("Bearer token", requests[0].authorization)
            assertEquals("""{"p_cert_id":"selected"}""", requests[0].body)
            assertEquals("{}", requests[1].body)
        } finally {
            client.close()
            server.stop(0)
        }
    }

    private data class Request(
        val path: String,
        val method: String,
        val authorization: String?,
        val apiKey: String?,
        val body: String,
    )
}
