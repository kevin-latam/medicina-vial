package lat.medicina.shared.domain.usecase.rules

import lat.medicina.shared.domain.model.CalendarDate
import lat.medicina.shared.domain.model.RuleOutcome
import lat.medicina.shared.domain.model.TriageRequest

interface TriageRule {
    val id: String
    fun evaluate(request: TriageRequest, today: CalendarDate): RuleOutcome
}

object MustHaveAgeRule : TriageRule {
    override val id: String = "must_have_age"

    override fun evaluate(request: TriageRequest, today: CalendarDate): RuleOutcome =
        if (request.dateOfBirth >= today) {
            RuleOutcome.Rejected(
                ruleId = id,
                messageEs = "Debes tener edad para continuar",
            )
        } else {
            RuleOutcome.Allowed
        }
}
