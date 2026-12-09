package lat.medicina.shared

import kotlinx.coroutines.test.runTest
import lat.medicina.shared.data.repository.InMemorySessionStateRepository
import lat.medicina.shared.domain.model.SessionCheckpoint
import lat.medicina.shared.domain.model.SessionState
import lat.medicina.shared.domain.usecase.DetectContextDriftUseCase
import lat.medicina.shared.domain.usecase.RecordSessionCheckpointUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionStateTest {

    private fun checkpoint(label: String, at: Long) =
        SessionCheckpoint(label = label, note = "note-$label", recordedAtEpochMillis = at)

    @Test
    fun checkpointIsAppendedAndResumable() = runTest {
        val repository = InMemorySessionStateRepository()
        val record = RecordSessionCheckpointUseCase(repository)

        record("run-101", branch = "feat/x", commitSha = "aaa111", checkpoint = checkpoint("plan", 1))
        val state = record(
            "run-101",
            branch = "feat/x",
            commitSha = "aaa111",
            checkpoint = checkpoint("validation", 2),
        )

        assertEquals(listOf("plan", "validation"), state.checkpoints.map { it.label })
        assertEquals("validation", state.latestCheckpoint?.label)
        assertEquals("plan", repository.load("run-101")?.checkpoints?.first()?.label)
    }

    @Test
    fun deleteRemovesPersistedState() = runTest {
        val repository = InMemorySessionStateRepository()
        RecordSessionCheckpointUseCase(repository)(
            "run-101", branch = "feat/x", commitSha = "aaa111", checkpoint = checkpoint("plan", 1)
        )

        repository.delete("run-101")

        assertNull(repository.load("run-101"))
    }

    @Test
    fun noDriftWhenSessionMatchesWorld() {
        val captured = SessionState(
            sessionId = "run-101",
            branch = "feat/x",
            commitSha = "aaa111",
            memoryRevision = 3,
        )

        val report = DetectContextDriftUseCase()(
            captured = captured,
            currentBranch = "feat/x",
            currentCommitSha = "aaa111",
            currentMemoryRevision = 3,
        )

        assertFalse(report.driftDetected)
        assertTrue(report.reasons.isEmpty())
    }

    @Test
    fun driftDetectedWhenBranchMovedAfterSnapshot() {
        val captured = SessionState(
            sessionId = "run-101",
            branch = "feat/x",
            commitSha = "aaa111",
            memoryRevision = 1,
        )

        val report = DetectContextDriftUseCase()(
            captured = captured,
            currentBranch = "main",
            currentCommitSha = "bbb222",
            currentMemoryRevision = 2,
        )

        assertTrue(report.driftDetected)
        assertEquals(3, report.reasons.size)
    }

    @Test
    fun aFreshRecordedSessionShowsNoDrift() = runTest {
        val repository = InMemorySessionStateRepository()
        val state = RecordSessionCheckpointUseCase(repository)(
            "run-101", branch = "feat/x", commitSha = "aaa111", checkpoint = checkpoint("plan", 1)
        )

        val report = DetectContextDriftUseCase()(
            captured = state,
            currentBranch = "feat/x",
            currentCommitSha = "aaa111",
            currentMemoryRevision = state.memoryRevision,
        )

        assertFalse(report.driftDetected)
    }
}
