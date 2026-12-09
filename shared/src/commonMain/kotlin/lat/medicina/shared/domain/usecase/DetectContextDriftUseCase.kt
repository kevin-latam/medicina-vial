package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.DriftReport
import lat.medicina.shared.domain.model.SessionState

/**
 * Detects context drift: the gap between what a session assumed and what is currently true.
 *
 * GH-600 Domain 3 lists the usual causes — stale memory, the branch moved after the task started,
 * another agent edited the same files, or the wrong session was resumed. Callers re-read files and
 * re-run validation when [DriftReport.driftDetected] is true.
 */
class DetectContextDriftUseCase {

    operator fun invoke(
        captured: SessionState,
        currentBranch: String,
        currentCommitSha: String,
        currentMemoryRevision: Int,
    ): DriftReport {
        val reasons = buildList {
            if (captured.branch != currentBranch) {
                add("Branch drift: captured '${captured.branch}', current '$currentBranch'")
            }
            if (captured.commitSha != currentCommitSha) {
                add("Commit drift: captured '${captured.commitSha}', current '$currentCommitSha'")
            }
            if (captured.memoryRevision != currentMemoryRevision) {
                add(
                    "Memory drift: captured revision ${captured.memoryRevision}, " +
                        "current revision $currentMemoryRevision"
                )
            }
        }
        return DriftReport(driftDetected = reasons.isNotEmpty(), reasons = reasons)
    }
}
