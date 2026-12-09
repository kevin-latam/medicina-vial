package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.AgentRole
import lat.medicina.shared.domain.model.OwnershipConflict
import lat.medicina.shared.domain.model.pathsOverlap

/**
 * Conflict prevention for multi-agent work: reports every path claimed by more than one role.
 *
 * Two agents that own the same path will race on the same files. Checking ownership *before* work
 * starts is the Domain 5 conflict-prevention rule made executable — the answer to a conflict is to
 * give the roles disjoint areas, not to hope the merge works out.
 *
 * Returns an empty list for the repository's default [AgentRole] ownership, which is disjoint by
 * construction.
 */
class DetectOwnershipConflictsUseCase {

    operator fun invoke(roles: List<AgentRole> = AgentRole.entries): List<OwnershipConflict> =
        rolePairs(roles).flatMap { (left, right) -> conflictsBetween(left, right) }

    private fun rolePairs(roles: List<AgentRole>): List<Pair<AgentRole, AgentRole>> =
        roles.indices.flatMap { i -> (i + 1 until roles.size).map { j -> roles[i] to roles[j] } }

    private fun conflictsBetween(left: AgentRole, right: AgentRole): List<OwnershipConflict> =
        left.ownedPaths.flatMap { leftPath ->
            right.ownedPaths
                .filter { rightPath -> pathsOverlap(leftPath, rightPath) }
                .map { rightPath -> OwnershipConflict(listOf(leftPath, rightPath), listOf(left, right)) }
        }
}
