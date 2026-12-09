package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.GitPush
import lat.medicina.shared.domain.model.HookDecision

/** The outcome of a `preToolUse` evaluation, ready to print as the hook decision JSON. */
data class PreToolUseDecision(
    val decision: HookDecision,
    val reason: String,
    val rule: String? = null,
)

/**
 * The deterministic `preToolUse` guardrail (GH-600 Domain 6).
 *
 * Policy, in order:
 *  1. a push to a protected branch — `master`/`main`, including the `HEAD:refs/heads/master` form —
 *     is denied with an actionable reason (open a PR);
 *  2. a `git push` with no refspec cannot prove its target is safe, so it is denied too;
 *  3. a feature-branch push is allowed (the branch ruleset is still the hard control);
 *  4. anything else is allowed.
 *
 * Hooks **fail open**: an unrecognised payload or an unparseable command allows the tool. That is
 * deliberate — the branch ruleset, not this hook, is what actually enforces repository policy, so a
 * broken hook must never break the agent. This class also never returns `ASK`, because a cloud agent
 * treats `ask` as `deny`.
 */
class EvaluatePreToolUseUseCase(
    private val extractGitPush: ExtractGitPushUseCase = ExtractGitPushUseCase(),
    private val protectedRefs: Set<String> = DEFAULT_PROTECTED_REFS,
) {

    private val shellTools = setOf("bash", "powershell")

    operator fun invoke(toolName: String, command: String): PreToolUseDecision {
        val pushes = if (toolName.lowercase() in shellTools) extractGitPush.extractAll(command) else emptyList()
        val protectedTarget = pushes.flatMap { it.targets }.firstOrNull { it in protectedRefs }
        return when {
            pushes.isEmpty() -> ALLOW_NO_POLICY
            protectedTarget != null -> denyProtectedRef(protectedTarget)
            pushes.any { it.refspecs.isEmpty() } -> DENY_UNPROVABLE_TARGET
            else -> allowFeatureBranch(pushes)
        }
    }

    private fun denyProtectedRef(target: String): PreToolUseDecision = PreToolUseDecision(
        decision = HookDecision.DENY,
        reason = "Direct push to protected branch '$target' is blocked by policy. " +
            "Push a feature branch and open a pull request instead.",
        rule = DENY_PUSH_TO_PROTECTED_REF,
    )

    private fun allowFeatureBranch(pushes: List<GitPush>): PreToolUseDecision {
        val targets = pushes.flatMap { it.targets }.distinct().joinToString(", ")
        return PreToolUseDecision(
            decision = HookDecision.ALLOW,
            reason = "Feature-branch push to '$targets' allowed; " +
                "the branch ruleset still gates the default branch.",
            rule = null,
        )
    }

    companion object {
        const val DENY_PUSH_TO_PROTECTED_REF = "deny-push-to-protected-ref"
        const val DENY_PUSH_WITHOUT_REFSPEC = "deny-push-without-refspec"

        val DEFAULT_PROTECTED_REFS: Set<String> = setOf("master", "main")

        val ALLOW_NO_POLICY = PreToolUseDecision(
            HookDecision.ALLOW,
            "No shell push policy applies to this tool call.",
            null,
        )

        val DENY_UNPROVABLE_TARGET = PreToolUseDecision(
            HookDecision.DENY,
            "git push without a refspec cannot prove the target is not a protected branch. " +
                "Push explicitly: git push -u origin <branch>.",
            DENY_PUSH_WITHOUT_REFSPEC,
        )
    }
}
