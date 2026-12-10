package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.CertificateEntitlement
import lat.medicina.shared.domain.model.CertificateStatus
import lat.medicina.shared.domain.repository.CertificateCache
import lat.medicina.shared.domain.repository.CertificateRepository

class ProcessPaymentIntentUseCase(
    private val repository: CertificateRepository,
    private val cache: CertificateCache,
) {
    suspend operator fun invoke(
        userId: String,
        accessToken: String,
        certId: String,
        paymentIntentId: String,
    ): Result<CertificateEntitlement> {
        val result = repository.awaitPaymentConfirmation(
            accessToken = accessToken,
            certId = certId,
            paymentIntentId = paymentIntentId,
        )
        result.getOrNull()?.let { entitlement ->
            if (entitlement.status == CertificateStatus.ACTIVE_TEMP ||
                entitlement.status == CertificateStatus.PHYSICAL_CLAIMED
            ) {
                cache.save(userId, entitlement)
            }
        }
        return result
    }
}
