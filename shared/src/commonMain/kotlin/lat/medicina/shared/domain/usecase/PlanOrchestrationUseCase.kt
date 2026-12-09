package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.AgentRole
import lat.medicina.shared.domain.model.ConsolidationPlan
import lat.medicina.shared.domain.model.OrchestrationPlan
import lat.medicina.shared.domain.model.SpecialistPlan

/**
 * Builds the Domain 5 coordination graph for one task: specialists in parallel, consolidation waiting
 * on all of them.
 *
 * The two structural rules are encoded here rather than left to reviewer memory:
 *  - every specialist has an empty `needs`, so nothing serialises the fan-out by accident;
 *  - consolidation `needs` every specialist, so it can never run early and report a false pass.
 *
 * [concurrencyGroup] mirrors the expression used by the workflows in this repository, and
 * `cancelInProgress` records the "only the newest run on a shared PR branch matters" decision.
 */
class PlanOrchestrationUseCase {

    operator fun invoke(
        task: String,
        roles: List<AgentRole> = AgentRole.entries,
        workflowName: String = "Agent Orchestration",
        headRef: String? = null,
    ): OrchestrationPlan = OrchestrationPlan(
        task = task,
        specialists = roles.map { SpecialistPlan(role = it, needs = emptyList()) },
        consolidation = ConsolidationPlan(needs = roles, artifact = "orchestration/report.md"),
        concurrencyGroup = concurrencyGroup(workflowName, headRef),
        cancelInProgress = true,
    )

    /**
     * `<workflow>-<headRef>`, falling back to the workflow name when there is no head ref (for
     * example on `workflow_dispatch`), so dispatch runs never cancel unrelated runs.
     */
    private fun concurrencyGroup(workflowName: String, headRef: String?): String =
        if (headRef.isNullOrBlank()) workflowName else "$workflowName-$headRef"
}
