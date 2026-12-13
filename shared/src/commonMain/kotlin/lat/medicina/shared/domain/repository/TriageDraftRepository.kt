package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.TriageDraft

/**
 * Persistence seam for the in-progress triage questionnaire.
 *
 * The draft holds the answers the holder has entered so far so the questionnaire can be resumed
 * after the app is closed or the device is reloaded. It lives on the device only: nothing here is
 * sent to the server until the holder submits the questionnaire, which is when the real triage
 * record is written.
 *
 * Implementations may back this with an in-memory map, DataStore, or browser local storage. The
 * domain layer only depends on this interface so it stays pure Kotlin and platform-portable.
 */
interface TriageDraftRepository {

    /** Returns the stored draft for [userId], or `null` when nothing has been persisted yet. */
    suspend fun load(userId: String): TriageDraft?

    /** Creates or replaces the stored draft for [draft]. */
    suspend fun save(userId: String, draft: TriageDraft)

    /** Permanently removes the stored draft for [userId]. */
    suspend fun clear(userId: String)
}
