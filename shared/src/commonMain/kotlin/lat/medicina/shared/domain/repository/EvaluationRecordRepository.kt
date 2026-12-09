package lat.medicina.shared.domain.repository

import lat.medicina.shared.domain.model.EvaluationRecord

/**
 * Persistence seam for durable evaluation evidence (GH-600 Domain 4).
 *
 * Implementations may back this with an in-memory map, a file, or a GitHub artifact. The domain layer
 * depends only on this interface so it stays pure Kotlin and platform-portable.
 */
interface EvaluationRecordRepository {

    /** Creates or replaces the record identified by [record.key]. */
    suspend fun save(record: EvaluationRecord)

    /** Returns the most recent record for [key], or `null` when nothing was recorded yet. */
    suspend fun latest(key: String): EvaluationRecord?
}
