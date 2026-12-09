package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.SessionState

/**
 * Persistence seam for resumable session state (GH-600 Domain 3).
 *
 * Implementations may back this with an in-memory map, DataStore, or a durable GitHub artifact. The
 * domain layer only depends on this interface so it stays pure Kotlin and platform-portable.
 */
interface SessionStateRepository {

    /** Returns the stored state for [sessionId], or `null` when nothing has been persisted yet. */
    suspend fun load(sessionId: String): SessionState?

    /** Creates or replaces the state for [state.sessionId]. */
    suspend fun save(state: SessionState)

    /** Permanently removes persisted state, mirroring `deleteSession()` semantics. */
    suspend fun delete(sessionId: String)
}
