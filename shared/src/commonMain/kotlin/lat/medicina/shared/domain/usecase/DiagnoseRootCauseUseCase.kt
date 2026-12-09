package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.FailureSignature
import lat.medicina.shared.domain.model.RootCause
import lat.medicina.shared.domain.model.RootCauseFinding
import lat.medicina.shared.domain.model.TuningLever

/**
 * Maps an observed failure to its most likely cause, the lever to tune, and the concrete fix.
 *
 * This is the code form of the Domain 4 root-cause table: a deterministic, reviewable mapping so the
 * response to a failure is a documented fix rather than an improvised one. Each fix targets the
 * earliest lever that can plausibly resolve the symptom, so the model choice stays a last resort.
 */
class DiagnoseRootCauseUseCase {

    operator fun invoke(signature: FailureSignature): RootCauseFinding = when (signature) {
        FailureSignature.WRONG_FILES_EDITED -> RootCauseFinding(
            cause = RootCause.SCOPE_TOO_BROAD,
            symptom = signature.symptom,
            lever = TuningLever.TOOL_SCOPE,
            fix = "Narrow the agent's tool set and add path-scoped instructions for the intended area.",
        )

        FailureSignature.DEPENDENCY_INSTALL_FAILED -> RootCauseFinding(
            cause = RootCause.MISSING_SETUP,
            symptom = signature.symptom,
            lever = TuningLever.SETUP_ENVIRONMENT,
            fix = "Add the missing setup steps and package authentication to the runner environment.",
        )

        FailureSignature.EXTERNAL_SERVICE_UNREACHABLE -> RootCauseFinding(
            cause = RootCause.EXTERNAL_ACCESS,
            symptom = signature.symptom,
            lever = TuningLever.SETUP_ENVIRONMENT,
            fix = "Verify the MCP configuration, required secret, and firewall allowlist for the service.",
        )

        FailureSignature.REPEATED_WORK -> RootCauseFinding(
            cause = RootCause.MISSING_DURABLE_STATE,
            symptom = signature.symptom,
            lever = TuningLever.MEMORY_STATE,
            fix = "Persist progress in a durable artifact or session state so later runs can resume.",
        )

        FailureSignature.INTERACTIVE_PROMPT_IN_CI -> RootCauseFinding(
            cause = RootCause.INTERACTIVE_PROMPT,
            symptom = signature.symptom,
            lever = TuningLever.WORKFLOW,
            fix = "Run the agent non-interactively in CI (for example with --no-ask-user).",
        )

        FailureSignature.STALE_STYLE -> RootCauseFinding(
            cause = RootCause.STALE_CONTEXT,
            symptom = signature.symptom,
            lever = TuningLever.INSTRUCTIONS,
            fix = "Update instructions/memory to the current conventions and re-verify against the branch.",
        )

        FailureSignature.SHARED_BRANCH_CONFLICT -> RootCauseFinding(
            cause = RootCause.SHARED_BRANCH_CONFLICT,
            symptom = signature.symptom,
            lever = TuningLever.WORKFLOW,
            fix = "Give agents disjoint file ownership and add concurrency control for the shared branch.",
        )

        FailureSignature.WORKFLOW_BLOCKED_AFTER_PUSH -> RootCauseFinding(
            cause = RootCause.APPROVAL_REQUIRED,
            symptom = signature.symptom,
            lever = TuningLever.WORKFLOW,
            fix = "Use the 'Approve and run workflows' gate; this is an accountability step, not a build error.",
        )

        FailureSignature.ARTIFACT_MISSING -> RootCauseFinding(
            cause = RootCause.ARTIFACT_MISSING,
            symptom = signature.symptom,
            lever = TuningLever.WORKFLOW,
            fix = "Check the artifact path and retention, and fail loudly with if-no-files-found: error.",
        )
    }
}
