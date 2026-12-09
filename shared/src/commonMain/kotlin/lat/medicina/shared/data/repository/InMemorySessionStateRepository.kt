package lat.medicina.shared.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import lat.medicina.shared.domain.model.SessionState
import lat.medicina.shared.domain.repository.SessionStateRepository

/**
 * Thread-safe in-memory [SessionStateRepository] used for single-process resume and tests.
 *
 * It deliberately does not persist across processes: durable handoff for humans and other agents
 * belongs in GitHub artifacts (PRs, issues, workflow artifacts), not in hidden session context.
 */
class InMemorySessionStateRepository : SessionStateRepository {

    private val mutex = Mutex()
    private val states = mutableMapOf<String, SessionState>()

    override suspend fun load(sessionId: String): SessionState? = mutex.withLock {
        states[sessionId]
    }

    override suspend fun save(state: SessionState) {
        mutex.withLock {
            states[state.sessionId] = state
        }
    }

    override suspend fun delete(sessionId: String) {
        mutex.withLock {
            states.remove(sessionId)
        }
    }
}
