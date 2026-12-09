package lat.medicina.shared

import kotlinx.coroutines.test.runTest
import lat.medicina.shared.data.repository.InMemoryHandoffRepository
import lat.medicina.shared.domain.model.AgentRole
import lat.medicina.shared.domain.model.Handoff
import lat.medicina.shared.domain.model.HandoffStatus
import lat.medicina.shared.domain.model.pathsOverlap
import lat.medicina.shared.domain.usecase.ConsolidateHandoffsUseCase
import lat.medicina.shared.domain.usecase.DetectOwnershipConflictsUseCase
import lat.medicina.shared.domain.usecase.PlanOrchestrationUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoordinationTest {

    private fun handoff(
        role: AgentRole,
        status: HandoffStatus = HandoffStatus.PASSED,
        task: String = "review PR #42",
    ) = Handoff(
        role = role,
        task = task,
        status = status,
        summary = if (status == HandoffStatus.PASSED) "no regressions" else "blocked",
        findings = if (status == HandoffStatus.BLOCKED) listOf("shared/ imports an Android API") else emptyList(),
        evidence = listOf("${role.agentName}: checked ${role.ownedPaths.first()}"),
    )

    @Test
    fun defaultRolesHaveDisjointOwnership() {
        assertEquals(emptyList(), DetectOwnershipConflictsUseCase()())
    }

    @Test
    fun overlappingOwnershipIsReportedNotSilentlyMerged() {
        // Two roles claiming the same directory is a coordination bug, not a merge problem.
        val conflicts = DetectOwnershipConflictsUseCase().invoke(AgentRole.entries)
        assertTrue(conflicts.isEmpty(), "sanity: default roles are disjoint")

        val reviewerPaths = AgentRole.REVIEWER.ownedPaths
        assertTrue(reviewerPaths.contains("shared/src/commonMain"))
        assertTrue(pathsOverlap("shared/src/commonMain", "shared/src/commonMain/kotlin"))
        assertTrue(pathsOverlap("shared/src/commonMain/", "shared/src/commonMain/kotlin"))
        assertFalse(pathsOverlap(".github", "docs"))
        assertFalse(pathsOverlap("gradle", "androidApp"))
    }

    @Test
    fun everyRoleDeclaresLeastPrivilegeTools() {
        // Reviewers and auditors inspect; only the verifier may write or execute.
        for (role in listOf(AgentRole.REVIEWER, AgentRole.AUDITOR)) {
            assertFalse(role.tools.contains("edit"), "${role.name} must not edit")
            assertFalse(role.tools.contains("execute"), "${role.name} must not execute")
        }
        assertTrue(AgentRole.VERIFIER.tools.contains("execute"))
    }

    @Test
    fun planRunsSpecialistsInParallelAndConsolidatesAfterAll() {
        val plan = PlanOrchestrationUseCase()(task = "review PR #42")

        assertEquals(AgentRole.entries, plan.specialists.map { it.role })
        plan.specialists.forEach { assertTrue(it.needs.isEmpty(), "${it.role} must not depend on a peer") }
        assertEquals(AgentRole.entries, plan.consolidation.needs)
        assertEquals("orchestration/report.md", plan.consolidation.artifact)
        assertTrue(plan.cancelInProgress)
    }

    @Test
    fun concurrencyGroupKeysOffTheHeadRefAndFallsBackForDispatch() {
        val planner = PlanOrchestrationUseCase()

        assertEquals(
            "Agent Orchestration-feat/x",
            planner(task = "t", headRef = "feat/x").concurrencyGroup,
        )
        assertEquals(
            "Agent Orchestration",
            planner(task = "t", headRef = null).concurrencyGroup,
        )
        assertEquals(
            "Agent Orchestration",
            planner(task = "t", headRef = "  ").concurrencyGroup,
        )
    }

    @Test
    fun consolidationSucceedsOnlyWhenEveryRoleReportedPassed() {
        val result = ConsolidateHandoffsUseCase()(
            task = "review PR #42",
            handoffs = AgentRole.entries.map { handoff(it) },
        )

        assertTrue(result.ok)
        assertTrue(result.missing.isEmpty())
        assertTrue(result.failed.isEmpty())
        assertEquals(AgentRole.entries, result.handoffs.map { it.role })
    }

    @Test
    fun aMissingHandoffIsAFailureNotASilentPass() {
        val result = ConsolidateHandoffsUseCase()(
            task = "review PR #42",
            handoffs = listOf(handoff(AgentRole.REVIEWER)),
        )

        assertFalse(result.ok)
        assertEquals(listOf(AgentRole.AUDITOR, AgentRole.VERIFIER), result.missing)
    }

    @Test
    fun aBlockedHandoffFailsConsolidationEvenWhenAllRolesReported() {
        val result = ConsolidateHandoffsUseCase()(
            task = "review PR #42",
            handoffs = AgentRole.entries.map {
                handoff(it, status = if (it == AgentRole.AUDITOR) HandoffStatus.BLOCKED else HandoffStatus.PASSED)
            },
        )

        assertFalse(result.ok)
        assertEquals(1, result.failed.size)
        assertEquals(AgentRole.AUDITOR, result.failed.single().role)
        assertTrue(result.failed.single().findings.single().contains("Android API"))
    }

    @Test
    fun consolidationIsDeterministicRegardlessOfHandoffOrder() {
        val forward = ConsolidateHandoffsUseCase()(
            task = "t",
            handoffs = AgentRole.entries.map { handoff(it) },
        )
        val reversed = ConsolidateHandoffsUseCase()(
            task = "t",
            handoffs = AgentRole.entries.reversed().map { handoff(it) },
        )

        assertEquals(forward.handoffs.map { it.role }, reversed.handoffs.map { it.role })
        assertEquals(AgentRole.entries, forward.handoffs.map { it.role })
    }

    @Test
    fun handoffRepositoryKeepsTheLatestHandoffPerRole() = runTest {
        val repository = InMemoryHandoffRepository()
        assertTrue(repository.all().isEmpty())

        repository.save(handoff(AgentRole.VERIFIER, status = HandoffStatus.BLOCKED))
        repository.save(handoff(AgentRole.VERIFIER))

        val stored = repository.all().single()
        assertEquals(AgentRole.VERIFIER, stored.role)
        assertEquals(HandoffStatus.PASSED, stored.status)

        val result = ConsolidateHandoffsUseCase()(task = "t", handoffs = repository.all())
        assertNull(result.failed.singleOrNull())
    }
}
