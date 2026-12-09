package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.Handoff

/**
 * Persistence seam for specialist handoffs (GH-600 Domain 5).
 *
 * Implementations may back this with an in-memory map, a file, or a GitHub artifact. The domain layer
 * depends only on this interface, so the coordination logic stays pure Kotlin and platform-portable —
 * the same convention Domain 3 and Domain 4 use for their repositories.
 */
interface HandoffRepository {

    /** Creates or replaces the handoff for [Handoff.role] on a task. */
    suspend fun save(handoff: Handoff)

    /** Returns every recorded handoff, in insertion order. */
    suspend fun all(): List<Handoff>
}
