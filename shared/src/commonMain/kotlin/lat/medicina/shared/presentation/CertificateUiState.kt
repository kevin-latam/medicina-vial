package lat.medicina.shared.presentation

import lat.medicina.shared.domain.model.BiologicalSex
import lat.medicina.shared.domain.model.CertificateEntitlement

sealed interface CertificateStep {
    data object Loading : CertificateStep
    data object TriageCapture : CertificateStep
    data class ProcessingPayment(val message: String) : CertificateStep
    data class ActiveTemporary(
        val certificate: CertificateEntitlement,
        val isOfflineCache: Boolean,
    ) : CertificateStep

    data class PhysicalClaimed(
        val certificate: CertificateEntitlement,
        val isOfflineCache: Boolean,
    ) : CertificateStep

    data class Rejected(
        val ruleId: String,
        val messageEs: String,
    ) : CertificateStep

    data class Error(
        val message: String,
        val canRetry: Boolean = true,
    ) : CertificateStep
}

data class CertificateUiState(
    val step: CertificateStep = CertificateStep.TriageCapture,
    val dateOfBirthInput: String = "",
    val dateOfBirthError: String? = null,
    val selectedSex: BiologicalSex = BiologicalSex.FEMALE,
    val activeCertId: String? = null,
    val activeIdempotencyKey: String? = null,
)

sealed interface CertificateEffect {
    data class CopyPickupCode(val code: String) : CertificateEffect
    data class ShowSnackbar(val message: String) : CertificateEffect
}
