package lat.medicina.shared.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import lat.medicina.shared.domain.model.EvaluationRecord
import lat.medicina.shared.domain.repository.EvaluationRecordRepository

/**
 * Thread-safe in-memory [EvaluationRecordRepository] used for single-process evaluation and tests.
 *
 * Durable evidence for humans and other agents belongs in GitHub artifacts (uploads, PR comments,
 * job summaries) — this keeps only the latest snapshot per key so a workflow step can compare the
 * current run against the previous one.
 */
class InMemoryEvaluationRecordRepository : EvaluationRecordRepository {

    private val mutex = Mutex()
    private val records = mutableMapOf<String, EvaluationRecord>()

    override suspend fun save(record: EvaluationRecord) {
        mutex.withLock {
            records[record.key] = record
        }
    }

    override suspend fun latest(key: String): EvaluationRecord? = mutex.withLock {
        records[key]
    }
}
