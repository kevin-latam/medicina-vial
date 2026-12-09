package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.repository.CertificateRepository

class ReleaseCertificateUseCase(
    private val repository: CertificateRepository,
) {
    suspend operator fun invoke(
        accessToken: String,
        certId: String,
        idempotencyKey: String,
    ): Result<Unit> = repository.release(
        accessToken = accessToken,
        certId = certId,
        idempotencyKey = idempotencyKey,
    )
}
