package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.model.HomeExamDelivery
import lat.medicina.shared.domain.model.ServicePricing
import lat.medicina.shared.domain.model.TriageRequest

interface CertificateRepository : UserDataErasureRepository {
    suspend fun findActiveForCurrentUser(accessToken: String): Result<CertificateEntitlement?>
    suspend fun findAllForCurrentUser(accessToken: String): Result<List<CertificateEntitlement>> =
        findActiveForCurrentUser(accessToken).map { listOfNotNull(it) }
    suspend fun reserve(
        accessToken: String,
        request: TriageRequest,
        idempotencyKey: String,
    ): Result<CertificateReservation>

    suspend fun awaitPaymentConfirmation(
        accessToken: String,
        certId: String,
        paymentIntentId: String,
    ): Result<CertificateEntitlement>

    suspend fun release(
        accessToken: String,
        certId: String,
        idempotencyKey: String,
    ): Result<Unit>

    suspend fun verifyPassToken(passToken: String): Result<CertificateVerificationResult>

    suspend fun getServicePricing(): Result<ServicePricing> = Result.success(ServicePricing())

    suspend fun findHomeExamDelivery(
        accessToken: String,
        certId: String,
    ): Result<HomeExamDelivery?> = Result.success(null)

    suspend fun requestHomeExamDelivery(
        accessToken: String,
        certId: String,
        city: String,
        address: String,
        whatsappNumber: String,
    ): Result<HomeExamDelivery> = Result.failure(UnsupportedOperationException("Not implemented"))
}

interface UserDataErasureRepository {
    suspend fun deleteUserCertificate(
        accessToken: String,
        certId: String? = null,
    ): Result<Boolean> = Result.success(false)

    suspend fun deleteAccount(
        userId: String,
        accessToken: String,
    ): Result<Unit> = Result.failure(UnsupportedOperationException())
}
