package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.CertificateReservation
import lat.medicina.shared.domain.model.RuleOutcome
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.repository.CertificateRepository

sealed interface ReserveCertificateResult {
    data class Reserved(val reservation: CertificateReservation) : ReserveCertificateResult
    data class Rejected(val ruleId: String, val messageEs: String) : ReserveCertificateResult
    data class Failed(val message: String) : ReserveCertificateResult
}

class SubmitTriageAndReserveUseCase(
    private val validateTriageRules: ValidateTriageRulesUseCase,
    private val repository: CertificateRepository,
) {
    suspend operator fun invoke(
        accessToken: String,
        request: TriageRequest,
        idempotencyKey: String,
    ): ReserveCertificateResult {
        when (val outcome = validateTriageRules(request)) {
            is RuleOutcome.Rejected -> return ReserveCertificateResult.Rejected(
                ruleId = outcome.ruleId,
                messageEs = outcome.messageEs,
            )
            RuleOutcome.Allowed -> Unit
        }

        val reservationResult = repository.reserve(
            accessToken = accessToken,
            request = request,
            idempotencyKey = idempotencyKey,
        )
        return reservationResult.fold(
            onSuccess = { ReserveCertificateResult.Reserved(it) },
            onFailure = {
                ReserveCertificateResult.Failed(
                    it.message ?: "No se pudo reservar el certificado temporal",
                )
            },
        )
    }
}
