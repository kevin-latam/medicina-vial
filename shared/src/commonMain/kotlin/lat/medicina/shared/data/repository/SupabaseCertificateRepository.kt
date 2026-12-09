package lat.medicina.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import lat.medicina.shared.data.remote.dto.PaymentIntentCheckRequestDto
import lat.medicina.shared.data.remote.dto.ReleaseCertificateRpcRequestDto
import lat.medicina.shared.data.remote.dto.ReserveCertificateRpcResponseDto
import lat.medicina.shared.data.remote.dto.UserCertificateViewDto
import lat.medicina.shared.data.remote.dto.toDomain
import lat.medicina.shared.data.remote.dto.toReserveRpcRequest
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.repository.CertificateRepository

class SupabaseCertificateRepository(
    private val client: HttpClient,
    private val config: AuthConfig,
) : CertificateRepository {

    private val baseUrl: String
        get() = config.supabaseUrl.trimEnd('/')

    override suspend fun findActiveForCurrentUser(
        accessToken: String,
    ): Result<CertificateEntitlement?> = safeSuspend {
        val rows = client.get("$baseUrl/rest/v1/user_certificates_view") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            url {
                parameters.append("select", "*")
                parameters.append("order", "issued_at_epoch_ms.desc")
                parameters.append("limit", "1")
            }
        }.body<List<UserCertificateViewDto>>()
        rows.firstOrNull()?.toDomain()
    }

    override suspend fun reserve(
        accessToken: String,
        request: TriageRequest,
        idempotencyKey: String,
    ): Result<CertificateReservation> = safeSuspend {
        val response = client.post("$baseUrl/rest/v1/rpc/reserve_certificate") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            header("Idempotency-Key", idempotencyKey)
            contentType(ContentType.Application.Json)
            setBody(request.toReserveRpcRequest(idempotencyKey))
        }
        if (!response.status.isSuccess()) {
            error("Error al reservar certificado (${response.status.value}): ${response.bodyAsText()}")
        }
        response.body<ReserveCertificateRpcResponseDto>().toDomain(idempotencyKey)
    }

    override suspend fun awaitPaymentConfirmation(
        accessToken: String,
        certId: String,
        paymentIntentId: String,
    ): Result<CertificateEntitlement> = safeSuspend {
        val response = client.post("$baseUrl/functions/v1/certificate-payment-intent") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(PaymentIntentCheckRequestDto(certId = certId, paymentIntentId = paymentIntentId))
        }
        if (!response.status.isSuccess()) {
            error("Pago no confirmado (${response.status.value}): ${response.bodyAsText()}")
        }
        response.body<UserCertificateViewDto>().toDomain()
    }

    override suspend fun release(
        accessToken: String,
        certId: String,
        idempotencyKey: String,
    ): Result<Unit> = safeSuspend {
        val response = client.post("$baseUrl/rest/v1/rpc/release_certificate") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            header("Idempotency-Key", idempotencyKey)
            contentType(ContentType.Application.Json)
            setBody(ReleaseCertificateRpcRequestDto(certId = certId, idempotencyKey = idempotencyKey))
        }
        if (!response.status.isSuccess()) {
            error("No se pudo liberar la reserva (${response.status.value}): ${response.bodyAsText()}")
        }
    }

    private suspend inline fun <T> safeSuspend(block: () -> T): Result<T> =
        runCatching { block() }.onFailure { error ->
            if (error is CancellationException) throw error
        }
}
