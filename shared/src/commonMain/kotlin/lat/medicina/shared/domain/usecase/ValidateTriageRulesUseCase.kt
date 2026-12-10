package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.RuleOutcome
import lat.medicina.shared.domain.model.TriageRequest
import lat.medicina.shared.domain.service.DateTimeProvider
import lat.medicina.shared.domain.usecase.rules.TriageRule

class ValidateTriageRulesUseCase(
    private val rules: List<TriageRule>,
    private val dateTimeProvider: DateTimeProvider,
) {
    operator fun invoke(request: TriageRequest): RuleOutcome {
        val today = dateTimeProvider.today()
        for (rule in rules) {
            val outcome = rule.evaluate(request, today)
            if (outcome is RuleOutcome.Rejected) return outcome
        }
        return RuleOutcome.Allowed
    }
}
