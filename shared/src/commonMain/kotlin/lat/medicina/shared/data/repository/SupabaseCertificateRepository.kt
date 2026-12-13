package lat.medicina.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import lat.medicina.shared.data.remote.dto.DeleteCertificateRpcRequestDto
import lat.medicina.shared.data.remote.dto.DeleteCertificateRpcResponseDto
import lat.medicina.shared.data.remote.dto.HomeExamDeliveryDto
import lat.medicina.shared.data.remote.dto.HomeExamEdgeRequestDto
import lat.medicina.shared.data.remote.dto.PaymentIntentCheckRequestDto
import lat.medicina.shared.data.remote.dto.ReleaseCertificateRpcRequestDto
import lat.medicina.shared.data.remote.dto.ReserveCertificateRpcResponseDto
import lat.medicina.shared.data.remote.dto.ServicePricingRowDto
import lat.medicina.shared.data.remote.dto.UserCertificateViewDto
import lat.medicina.shared.data.remote.dto.VerifyPassRpcRequestDto
import lat.medicina.shared.data.remote.dto.VerifyPassRpcResponseDto
import lat.medicina.shared.data.remote.dto.toDomain
import lat.medicina.shared.data.remote.dto.toReserveRpcRequest
import lat.medicina.shared.domain.model.AuthConfig
import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.ServicePricing
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.repository.CertificateRepository
import lat.medicina.shared.domain.repository.UserDataErasureRepository

class SupabaseCertificateRepository(
    private val client: HttpClient,
    private val config: AuthConfig,
) : CertificateRepository, UserDataErasureRepository by SupabaseUserDataErasureRepository(client, config) {

    private val baseUrl: String
        get() = config.supabaseUrl.trimEnd('/')

    override suspend fun findActiveForCurrentUser(
        accessToken: String,
    ): Result<CertificateEntitlement?> = findAllForCurrentUser(accessToken).map { list ->
        list.firstOrNull { it.status == CertificateStatus.ACTIVE_TEMP }
    }

    override suspend fun findAllForCurrentUser(
        accessToken: String,
    ): Result<List<CertificateEntitlement>> = safeSuspend {
        val response = client.get("$baseUrl/rest/v1/user_certificates_view") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            url {
                parameters.append("select", "*")
                parameters.append("order", "issued_at_epoch_ms.desc")
            }
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudieron cargar tus certificados.",
        )
        response.body<List<UserCertificateViewDto>>().map { it.toDomain() }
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
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "Error al reservar certificado.",
        )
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
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo confirmar el pago.",
        )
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
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo liberar la reserva.",
        )
    }

    override suspend fun verifyPassToken(
        passToken: String,
    ): Result<CertificateVerificationResult> = safeSuspend {
        val response = client.post("$baseUrl/rest/v1/rpc/verify_certificate_pass") {
            header("apikey", config.publishableKey)
            contentType(ContentType.Application.Json)
            setBody(VerifyPassRpcRequestDto(passToken = passToken))
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo verificar el certificado.",
        )
        response.body<VerifyPassRpcResponseDto>().toDomain()
    }

    override suspend fun getServicePricing(): Result<ServicePricing> = safeSuspend {
        val response = client.get("$baseUrl/rest/v1/service_pricing") {
            header("apikey", config.publishableKey)
            url {
                parameters.append("select", "code,amount_ves")
            }
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo consultar la tarifa vigente.",
        )
        val rows = response.body<List<ServicePricingRowDto>>()
        val defaults = ServicePricing()
        val byCode = rows.associate { it.code to it.amountVes }
        ServicePricing(
            baseAmountVes = byCode["base"] ?: defaults.baseAmountVes,
            deliveryAmountVes = byCode["delivery"] ?: defaults.deliveryAmountVes,
        )
    }

    override suspend fun findHomeExamDelivery(
        accessToken: String,
        certId: String,
    ): Result<HomeExamDelivery?> = safeSuspend {
        val response = client.get("$baseUrl/rest/v1/user_home_exam_deliveries_view") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            url {
                parameters.append("select", "*")
                parameters.append("cert_id", "eq.$certId")
                parameters.append("limit", "1")
            }
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo consultar el examen a domicilio.",
        )
        response.body<List<HomeExamDeliveryDto>>().firstOrNull()?.toDomain()
    }

    override suspend fun requestHomeExamDelivery(
        accessToken: String,
        certId: String,
        city: String,
        address: String,
        whatsappNumber: String,
    ): Result<HomeExamDelivery> = safeSuspend {
        val response = client.post("$baseUrl/functions/v1/certificate-payment-intent") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(
                HomeExamEdgeRequestDto(
                    certId = certId,
                    city = city,
                    address = address,
                    whatsappNumber = whatsappNumber,
                ),
            )
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo registrar el examen a domicilio.",
        )
        response.body<HomeExamDeliveryDto>().toDomain()
    }
}

private class SupabaseUserDataErasureRepository(
    private val client: HttpClient,
    private val config: AuthConfig,
) : UserDataErasureRepository {
    private val baseUrl: String
        get() = config.supabaseUrl.trimEnd('/')

    override suspend fun deleteUserCertificate(
        accessToken: String,
        certId: String?,
    ): Result<Boolean> = safeSuspend {
        val response = client.post("$baseUrl/rest/v1/rpc/delete_user_certificate") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(DeleteCertificateRpcRequestDto(certId = certId))
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudo eliminar el certificado.",
        )
        response.body<DeleteCertificateRpcResponseDto>().deleted
    }

    override suspend fun deleteAllUserData(
        accessToken: String,
    ): Result<Unit> = safeSuspend {
        val response = client.post("$baseUrl/rest/v1/rpc/delete_all_user_data") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(emptyMap<String, String>())
        }
        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "No se pudieron eliminar tus datos.",
        )
    }
}

private suspend inline fun <T> safeSuspend(block: () -> T): Result<T> =
    runCatching { block() }.onFailure { error ->
        if (error is CancellationException) throw error
    }
