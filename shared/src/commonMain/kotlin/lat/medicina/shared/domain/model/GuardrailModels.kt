package lat.medicina.shared.domain.model

/**
 * GH-600 Domain 6 is about guardrails and accountability: what stops an agent from doing something
 * unacceptable, and what proves afterwards who did what. These models are the pure-Kotlin half of the
 * control stack; the repository hook scripts call into this same policy so nothing is enforced by a
 * rule that only exists in prose.
 */

/** The three control families from the study guide. */
enum class ControlType { PREVENTIVE, DETECTIVE, CORRECTIVE }

/** Valid `preToolUse` decisions. `ASK` is CLI-only UX and is intentionally never emitted. */
enum class HookDecision { ALLOW, DENY }

/** Events a hook configuration file may register. */
enum class HookEvent {
    SESSION_START,
    SESSION_END,
    USER_PROMPT_SUBMITTED,
    PRE_TOOL_USE,
    POST_TOOL_USE,
    POST_TOOL_USE_FAILURE,
    AGENT_STOP,
    PERMISSION_REQUEST,
    NOTIFICATION,
    SUBAGENT_START,
    SUBAGENT_STOP,
    ERROR_OCCURRED,
}

/** Events that exist only in the interactive CLI; the cloud agent (Linux) never fires them. */
val CLI_ONLY_EVENTS: Set<HookEvent> = setOf(HookEvent.PERMISSION_REQUEST, HookEvent.NOTIFICATION)

/**
 * Hook tool name (low-level) mapped to the rough agent capability, per the study guide's tool-semantics
 * table. `null` means the name is not a known tool.
 */
fun capabilityForToolName(toolName: String): String? = when (toolName.lowercase()) {
    "view" -> "read"
    "grep", "glob" -> "search"
    "edit", "create" -> "edit"
    "bash", "powershell" -> "execute"
    "task" -> "agent"
    "web_fetch" -> "web"
    "ask_user" -> "user interaction"
    else -> null
}

/** A parsed `git push` command line. */
data class GitPush(
    val targets: List<String>,
    val refspecs: List<String>,
    val forced: Boolean,
)

/**
 * Evaluates a `matcher` with anchored full-match semantics: `"bash"` matches exactly `bash`, never
 * `bash2`. An invalid regex never matches (fail closed to "no match") so a bad matcher cannot crash
 * the tool call it was meant to police.
 */
fun matchesMatcher(matcher: String, value: String): Boolean = try {
    Regex("^(?:$matcher)$").matches(value)
} catch (_: IllegalArgumentException) {
    false
}

/** The proof source that answers a Domain 6 scenario. */
data class GuardrailControl(
    val scenario: String,
    val control: String,
    val type: ControlType,
)

/**
 * The Domain 6 control-selection table: which control actually enforces the outcome. Kept as data so
 * the answer is reviewable and testable rather than remembered.
 */
val GUARDRAIL_CONTROL_SELECTION: List<GuardrailControl> = listOf(
    GuardrailControl("prevent direct merge", "branch protection or ruleset", ControlType.PREVENTIVE),
    GuardrailControl("require human deploy approval", "environment required reviewer", ControlType.PREVENTIVE),
    GuardrailControl(
        "prevent direct shell push",
        "deny tool or pre-tool hook plus branch protection",
        ControlType.PREVENTIVE,
    ),
    GuardrailControl("restrict mcp servers", "mcp registry/allowlist", ControlType.PREVENTIVE),
    GuardrailControl("restrict network egress", "firewall allowlist", ControlType.PREVENTIVE),
    GuardrailControl("detect hardcoded secret", "secret scanning/push protection", ControlType.DETECTIVE),
    GuardrailControl("detect vulnerable code", "codeql/code scanning", ControlType.DETECTIVE),
    GuardrailControl("review dependency changes", "dependency review", ControlType.DETECTIVE),
    GuardrailControl("know who deleted artifact", "audit log event artifact.destroy", ControlType.DETECTIVE),
    GuardrailControl("know what agent did", "session logs and pr timeline", ControlType.DETECTIVE),
    GuardrailControl(
        "recover a stalled agent",
        "reassign the issue or re-run the copilot session",
        ControlType.CORRECTIVE,
    ),
    GuardrailControl("compromised credential", "rotate the secret and revoke the session", ControlType.CORRECTIVE),
)
