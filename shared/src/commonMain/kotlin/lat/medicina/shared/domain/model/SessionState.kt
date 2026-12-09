package lat.medicina.shared.domain.model

/**
 * Durable, resumable snapshot of an agent session.
 *
 * GH-600 Domain 3 separates volatile short-term context from persistable state. This type is the
 * persistable slice: it survives a process restart and can be replayed to resume work or to detect
 * that the world has moved on since the snapshot was taken.
 */
data class SessionState(
    val sessionId: String,
    val branch: String,
    val commitSha: String,
    val memoryRevision: Int = 0,
    val checkpoints: List<SessionCheckpoint> = emptyList(),
) {
    val latestCheckpoint: SessionCheckpoint? get() = checkpoints.lastOrNull()
}

/**
 * A single reviewable marker inside a session. Checkpoints are the human-readable breadcrumbs that
 * a later agent (or reviewer) reads to reconstruct intent without replaying the whole transcript.
 */
data class SessionCheckpoint(
    val label: String,
    val note: String,
    val recordedAtEpochMillis: Long,
)

/**
 * Result of comparing a captured [SessionState] against the current world.
 *
 * [driftDetected] true means assumptions baked into the session no longer hold and the agent must
 * re-read files, re-check the branch/ref, and re-run validation before continuing.
 */
data class DriftReport(
    val driftDetected: Boolean,
    val reasons: List<String>,
)
