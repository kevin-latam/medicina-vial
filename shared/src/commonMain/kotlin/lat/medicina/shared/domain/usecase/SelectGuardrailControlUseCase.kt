package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.GUARDRAIL_CONTROL_SELECTION
import lat.medicina.shared.domain.model.GuardrailControl

/**
 * Answers "which control enforces this outcome?" (GH-600 Domain 6).
 *
 * The lookup is case-insensitive and trims input, because this is read by humans as often as by code.
 * An unknown scenario returns `null` — **not** the nearest match — so a caller has to ask a human
 * instead of silently acting on the wrong control. "There is no control for this" is a real and
 * important answer.
 */
class SelectGuardrailControlUseCase {

    operator fun invoke(scenario: String): GuardrailControl? {
        val needle = scenario.trim().lowercase()
        return GUARDRAIL_CONTROL_SELECTION.firstOrNull { it.scenario.lowercase() == needle }
    }
}
