package lat.medicina.shared.domain.model

/**
 * GH-600 Domain 4 defines quality as **evidence-based**: an evaluation is only meaningful when it is
 * derived from signals a human or a later agent can inspect. These are the signal families the study
 * guide names as proof sources.
 */
enum class EvaluationSignal {
    TESTS,
    LINT_TYPECHECK,
    CODE_SCANNING,
    SECRET_SCANNING,
    DEPENDENCY_REVIEW,
    WORKFLOW_LOGS,
    WORKFLOW_ARTIFACTS,
    SESSION_LOGS,
    PR_REVIEW,
    AUDIT_LOGS,
}

/** A single observed signal with its outcome. [detail] carries the human-readable evidence. */
data class EvaluationEvidence(
    val signal: EvaluationSignal,
    val passed: Boolean,
    val detail: String = "",
)

/**
 * Where a fix belongs, in the precedence order Domain 4 prescribes.
 *
 * Lower [order] is tuned first. The order encodes the single most important tuning rule: do not reach
 * for the model choice until prompt, instructions, tools, environment, workflow, repo state, and
 * memory have been ruled out.
 */
enum class TuningLever(val order: Int) {
    PROMPT_TASK(1),
    INSTRUCTIONS(2),
    TOOL_SCOPE(3),
    SETUP_ENVIRONMENT(4),
    WORKFLOW(5),
    REPO_STATE(6),
    MEMORY_STATE(7),
    MODEL_CHOICE(8),
}

/** Known, diagnosable failure patterns — the rows of the Domain 4 root-cause table. */
enum class FailureSignature(val symptom: String) {
    WRONG_FILES_EDITED("Agent edits files outside the intended scope"),
    DEPENDENCY_INSTALL_FAILED("Agent cannot install dependencies"),
    EXTERNAL_SERVICE_UNREACHABLE("Agent cannot reach an external service"),
    REPEATED_WORK("Agent repeats work that was already done"),
    INTERACTIVE_PROMPT_IN_CI("Agent asks questions during a CI run"),
    STALE_STYLE("Agent produces stale style or conventions"),
    SHARED_BRANCH_CONFLICT("Multiple agents conflict over shared files"),
    WORKFLOW_BLOCKED_AFTER_PUSH("Workflow is blocked after an agent push"),
    ARTIFACT_MISSING("An expected workflow artifact is missing"),
}

/** Cause category attached to a symptom, independent of the concrete fix wording. */
enum class RootCause {
    SCOPE_TOO_BROAD,
    MISSING_SETUP,
    EXTERNAL_ACCESS,
    MISSING_DURABLE_STATE,
    INTERACTIVE_PROMPT,
    STALE_CONTEXT,
    SHARED_BRANCH_CONFLICT,
    APPROVAL_REQUIRED,
    ARTIFACT_MISSING,
    UNKNOWN,
}

/** A diagnosed symptom paired with the lever to tune and the concrete fix to apply. */
data class RootCauseFinding(
    val cause: RootCause,
    val symptom: String,
    val lever: TuningLever,
    val fix: String,
)

/**
 * The outcome of one evaluation pass: raw [signals] plus the [findings] that explain any failures.
 *
 * [recommendations] is the actionable view — de-duplicated per lever and ordered by tuning
 * precedence so the cheapest, highest-leverage fix is always first.
 */
data class EvaluationReport(
    val signals: List<EvaluationEvidence>,
    val findings: List<RootCauseFinding> = emptyList(),
) {
    val failedSignals: List<EvaluationEvidence> get() = signals.filterNot { it.passed }

    val isHealthy: Boolean get() = failedSignals.isEmpty() && findings.isEmpty()

    val recommendations: List<RootCauseFinding>
        get() = findings
            .distinctBy { it.lever }
            .sortedBy { it.lever.order }
}

/**
 * A durable, inspectable snapshot of one evaluation, keyed so a later run can find and compare it.
 *
 * Mirrors the Domain 3 convention: evidence belongs in an auditable artifact (or a store keyed like
 * `branch@shortSha`), never in hidden session context.
 */
data class EvaluationRecord(
    val key: String,
    val report: EvaluationReport,
    val recordedAtEpochMillis: Long,
)
