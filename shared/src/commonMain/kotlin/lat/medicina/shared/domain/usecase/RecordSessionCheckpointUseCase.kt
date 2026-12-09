package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.SessionCheckpoint
import lat.medicina.shared.domain.model.SessionState
import lat.medicina.shared.domain.repository.SessionStateRepository

/**
 * Records a checkpoint into durable session state and returns the merged snapshot.
 *
 * This is the write side of resume: a stable [sessionId] plus an appended checkpoint is exactly what
 * allows a later run to pick up where the previous one stopped without replaying the transcript.
 */
class RecordSessionCheckpointUseCase(
    private val repository: SessionStateRepository,
) {
    suspend operator fun invoke(
        sessionId: String,
        branch: String,
        commitSha: String,
        checkpoint: SessionCheckpoint,
    ): SessionState {
        val previous = repository.load(sessionId)
        val state = SessionState(
            sessionId = sessionId,
            branch = branch,
            commitSha = commitSha,
            memoryRevision = previous?.memoryRevision ?: 0,
            checkpoints = (previous?.checkpoints ?: emptyList()) + checkpoint,
        )
        repository.save(state)
        return state
    }
}
