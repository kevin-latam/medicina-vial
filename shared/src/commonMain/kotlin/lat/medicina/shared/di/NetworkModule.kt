package lat.medicina.shared.di

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import org.koin.dsl.module

private const val HTTP_TIMEOUT_MILLIS = 15_000L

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
            // Even URL-only HTTP logs can expose certificate identifiers and verification links.
        }
    }
}
