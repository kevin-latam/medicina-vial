package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.TriageRequest

interface CertificateRepository {
    suspend fun findActiveForCurrentUser(accessToken: String): Result<CertificateEntitlement?>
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
}
