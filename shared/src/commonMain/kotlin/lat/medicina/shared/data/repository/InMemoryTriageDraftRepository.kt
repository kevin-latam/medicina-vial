package lat.medicina.shared.data.repository

import lat.medicina.shared.domain.model.TriageDraft
import lat.medicina.shared.domain.repository.TriageDraftRepository

/**
 * Draft storage that keeps everything in memory.
 *
 * Used on the targets that have no durable preference store wired up yet (JVM desktop, iOS) and as
 * the fallback on Android when the DataStore has not been initialized. The questionnaire still
 * behaves correctly, it just cannot be resumed after the process exits.
 */
class InMemoryTriageDraftRepository : TriageDraftRepository {
    private val store = mutableMapOf<String, TriageDraft>()

    override suspend fun load(userId: String): TriageDraft? = store[userId]

    override suspend fun save(userId: String, draft: TriageDraft) {
        store[userId] = draft
    }

    override suspend fun clear(userId: String) {
        store.remove(userId)
    }
}

expect fun createPlatformTriageDraftRepository(): TriageDraftRepository
