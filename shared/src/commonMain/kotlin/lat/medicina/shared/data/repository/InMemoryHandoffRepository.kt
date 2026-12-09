package lat.medicina.shared.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import lat.medicina.shared.domain.model.AgentRole
import lat.medicina.shared.domain.model.Handoff
import lat.medicina.shared.domain.repository.HandoffRepository

/**
 * Thread-safe in-memory [HandoffRepository] used for single-process coordination and tests.
 *
 * Durable handoffs for humans and other agents belong in GitHub artifacts (workflow uploads, job
 * summaries, PR comments) — this keeps the latest handoff per role so the consolidation step can
 * merge them without hidden session state.
 */
class InMemoryHandoffRepository : HandoffRepository {

    private val mutex = Mutex()
    private val handoffs = mutableMapOf<AgentRole, Handoff>()

    override suspend fun save(handoff: Handoff) {
        mutex.withLock {
            handoffs[handoff.role] = handoff
        }
    }

    override suspend fun all(): List<Handoff> = mutex.withLock { handoffs.values.toList() }
}
