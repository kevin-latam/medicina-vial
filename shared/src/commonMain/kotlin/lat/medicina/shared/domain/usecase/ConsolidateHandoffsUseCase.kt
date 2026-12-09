package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.AgentRole
import lat.medicina.shared.domain.model.ConsolidationResult
import lat.medicina.shared.domain.model.Handoff
import lat.medicina.shared.domain.model.HandoffStatus

/**
 * Merges specialist handoffs into one verdict (GH-600 Domain 5).
 *
 * The rule that matters: **missing evidence is a failure.** A specialist that produced no handoff is
 * as bad as one that reported `BLOCKED`, so both land in the result rather than being skipped. This
 * is why the consolidation job in `.github/workflows/orchestration.yml` runs with `if: always()` —
 * a silently absent reviewer must not look like a pass.
 *
 * The output is deterministic: roles are ordered by [AgentRole] declaration order, so the verdict does
 * not depend on the order handoffs were recorded in.
 */
class ConsolidateHandoffsUseCase {

    operator fun invoke(
        task: String,
        handoffs: List<Handoff>,
        roles: List<AgentRole> = AgentRole.entries,
    ): ConsolidationResult {
        val byRole = handoffs.associateBy { it.role }
        val ordered = roles.mapNotNull { byRole[it] }

        return ConsolidationResult(
            task = task,
            handoffs = ordered,
            missing = roles.filterNot { byRole.containsKey(it) },
            failed = ordered.filter { it.status == HandoffStatus.BLOCKED },
        )
    }
}
