package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.CertificateVerificationResult
import lat.medicina.shared.domain.repository.CertificateRepository

class VerifyCertificatePassUseCase(
    private val repository: CertificateRepository,
) {
    suspend operator fun invoke(passToken: String): Result<CertificateVerificationResult> {
        val trimmed = passToken.trim()
        return if (trimmed.isEmpty()) {
            Result.success(
                CertificateVerificationResult(valid = false, status = "INVALID"),
            )
        } else {
            repository.verifyPassToken(trimmed)
        }
    }
}
