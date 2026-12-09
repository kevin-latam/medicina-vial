package lat.medicina.shared.domain.model

/**
 * GH-600 Domain 5 asks how several agents work on one task without stepping on each other, and how
 * their combined output is audited. These models make the coordination rules executable instead of
 * leaving them as prose in a workflow file.
 */
enum class AgentRole(
    val agentName: String,
    val description: String,
    val tools: List<String>,
    val ownedPaths: List<String>,
) {
    REVIEWER(
        agentName = "kmp-reviewer",
        description = "Reviews shared/ and composeApp/ for Clean Architecture purity.",
        tools = listOf("read", "search"),
        ownedPaths = listOf("shared/src/commonMain", "shared/src/commonTest"),
    ),
    AUDITOR(
        agentName = "kmp-auditor",
        description = "Audits workflow permissions, required checks and least privilege.",
        tools = listOf("read", "search"),
        ownedPaths = listOf(".github", "docs"),
    ),
    VERIFIER(
        agentName = "kmp-implementer",
        description = "Runs the deterministic Gradle verification gate and reports evidence.",
        tools = listOf("read", "search", "edit", "execute"),
        ownedPaths = listOf("androidApp", "composeApp", "gradle", "config"),
    ),
}

/** Consolidation waits for every specialist, so it is a group rather than a peer [AgentRole]. */
const val CONSOLIDATION_ROLE: String = "consolidate"

/**
 * Two ownership globs that can claim the same path are a coordination bug: parallel agents with an
 * overlap will race on the same file.
 */
data class OwnershipConflict(
    val paths: List<String>,
    val roles: List<AgentRole>,
)

/** One specialist's slot in the plan; [needs] is empty because specialists run in parallel. */
data class SpecialistPlan(
    val role: AgentRole,
    val needs: List<AgentRole> = emptyList(),
)

/**
 * The consolidation stage. [needs] is the Domain 5 `needs:` semantics in code: consolidation cannot
 * start until every listed specialist has finished.
 */
data class ConsolidationPlan(
    val needs: List<AgentRole>,
    val artifact: String,
)

/**
 * The coordination graph for one task. The same shape is encoded in
 * `.github/workflows/orchestration.yml`; keeping it here means the repository can assert the
 * workflow matches the intended design instead of hoping it does.
 */
data class OrchestrationPlan(
    val task: String,
    val specialists: List<SpecialistPlan>,
    val consolidation: ConsolidationPlan,
    val concurrencyGroup: String,
    val cancelInProgress: Boolean,
)

/** A specialist's durable handoff. `BLOCKED` is what makes consolidation fail. */
enum class HandoffStatus { PASSED, BLOCKED }

/**
 * The durable artifact a specialist leaves for consolidation. A handoff that only existed in an
 * agent's chat is not a handoff: it cannot be reviewed, replayed, or audited.
 */
data class Handoff(
    val role: AgentRole,
    val task: String,
    val status: HandoffStatus,
    val summary: String,
    val findings: List<String> = emptyList(),
    val evidence: List<String> = emptyList(),
)

/**
 * The single verdict produced from every specialist handoff.
 *
 * [missing] is deliberately part of the result rather than an exception: a role that produced no
 * handoff is a failure, and consolidation must report it loudly.
 */
data class ConsolidationResult(
    val task: String,
    val handoffs: List<Handoff>,
    val missing: List<AgentRole>,
    val failed: List<Handoff>,
) {
    val ok: Boolean get() = missing.isEmpty() && failed.isEmpty()
}

/**
 * True when two ownership globs can claim the same file. A directory glob owns everything under
 * `dir`; a bare path owns only itself. This is the primitive behind
 * [lat.medicina.shared.domain.usecase.DetectOwnershipConflictsUseCase].
 */
fun pathsOverlap(first: String, second: String): Boolean {
    val left = first.removeSuffix("/**").trimEnd('/')
    val right = second.removeSuffix("/**").trimEnd('/')
    return isPathPrefix(left, right) || isPathPrefix(right, left)
}

private fun isPathPrefix(prefix: String, path: String): Boolean =
    prefix == path || path.startsWith("$prefix/")
