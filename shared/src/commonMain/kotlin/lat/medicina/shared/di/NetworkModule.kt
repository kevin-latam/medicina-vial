package lat.medicina.shared.di

import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.dsl.module

private const val HTTP_TIMEOUT_MILLIS = 15_000L
private const val SUPABASE_API_KEY_HEADER = "apikey"

val networkModule = module {
    single {
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }

    single {
        HttpClient {
            install(ContentNegotiation) {
                json(get())
            }
            install(HttpTimeout) {
                requestTimeoutMillis = HTTP_TIMEOUT_MILLIS
                connectTimeoutMillis = HTTP_TIMEOUT_MILLIS
                socketTimeoutMillis = HTTP_TIMEOUT_MILLIS
            }
            install(Logging) {
                level = LogLevel.INFO
                logger = object : Logger {
                    override fun log(message: String) {
                        Napier.d(tag = "HttpClient") { message }
                    }
                }
                sanitizeHeader { header ->
                    header.equals(HttpHeaders.Authorization, ignoreCase = true) ||
                        header.equals(SUPABASE_API_KEY_HEADER, ignoreCase = true)
                }
            }
        }
    }
}
