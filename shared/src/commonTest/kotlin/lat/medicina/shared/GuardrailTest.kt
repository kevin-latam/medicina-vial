package lat.medicina.shared

import lat.medicina.shared.domain.model.ControlType
import lat.medicina.shared.domain.model.GUARDRAIL_CONTROL_SELECTION
import lat.medicina.shared.domain.model.HookDecision
import lat.medicina.shared.domain.model.capabilityForToolName
import lat.medicina.shared.domain.model.matchesMatcher
import lat.medicina.shared.domain.usecase.EvaluatePreToolUseUseCase
import lat.medicina.shared.domain.usecase.ExtractGitPushUseCase
import lat.medicina.shared.domain.usecase.SelectGuardrailControlUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuardrailTest {

    private val guardrail = EvaluatePreToolUseUseCase()
    private val extractPush = ExtractGitPushUseCase()

    @Test
    fun matcherUsesAnchoredFullMatchSemantics() {
        assertTrue(matchesMatcher("bash", "bash"))
        assertFalse(matchesMatcher("bash", "bash2"))
        assertTrue(matchesMatcher("bash|powershell", "powershell"))
        assertFalse(matchesMatcher("bash|powershell", "git"))
    }

    @Test
    fun anInvalidMatcherNeverMatchesAndNeverThrows() {
        assertFalse(matchesMatcher("([", "bash"))
        assertFalse(matchesMatcher("*", "anything"))
    }

    @Test
    fun hookToolNamesMapToAgentCapabilities() {
        assertEquals("read", capabilityForToolName("view"))
        assertEquals("search", capabilityForToolName("grep"))
        assertEquals("search", capabilityForToolName("glob"))
        assertEquals("edit", capabilityForToolName("edit"))
        assertEquals("edit", capabilityForToolName("create"))
        assertEquals("execute", capabilityForToolName("bash"))
        assertEquals("execute", capabilityForToolName("powershell"))
        assertEquals("agent", capabilityForToolName("task"))
        assertEquals("web", capabilityForToolName("web_fetch"))
        assertNull(capabilityForToolName("not_a_tool"))
    }

    @Test
    fun extractsPushRefspecsAndIgnoresNonPushCommands() {
        assertNull(extractPush("npm test"))
        assertNull(extractPush("./gradlew build && git status"))

        val plain = extractPush("git push origin master")
        assertEquals(listOf("master"), plain?.targets)
        assertFalse(plain?.forced ?: true)

        val explicit = extractPush("git push origin HEAD:refs/heads/master")
        assertEquals(listOf("master"), explicit?.targets)

        val chained = extractPush("./gradlew build && git push origin feat/x")
        assertEquals(listOf("feat/x"), chained?.targets)

        val forced = extractPush("git push --force origin feat/x")
        assertEquals(true, forced?.forced)

        val bare = extractPush("git push")
        assertTrue(bare?.targets.isNullOrEmpty())
        assertTrue(bare?.refspecs.isNullOrEmpty())
    }

    @Test
    fun deniesPushesToProtectedBranches() {
        for (ref in listOf("master", "main")) {
            val decision = guardrail("bash", "git push origin $ref")
            assertEquals(HookDecision.DENY, decision.decision, "must deny $ref")
            assertEquals(EvaluatePreToolUseUseCase.DENY_PUSH_TO_PROTECTED_REF, decision.rule)
            assertTrue(decision.reason.contains("pull request"))
        }

        val explicit = guardrail("bash", "git push origin HEAD:refs/heads/master")
        assertEquals(HookDecision.DENY, explicit.decision)

        // Guardrail bypass patterns that must all be denied:
        val chainedAfterGit = guardrail("bash", "git status && git push origin master")
        assertEquals(HookDecision.DENY, chainedAfterGit.decision)

        val chainedSecondPush = guardrail("bash", "git push origin feat/x && git push origin main")
        assertEquals(HookDecision.DENY, chainedSecondPush.decision)

        val forceRefspec = guardrail("bash", "git push origin +master")
        assertEquals(HookDecision.DENY, forceRefspec.decision)

        val attachedOperator = guardrail("bash", "git push origin master; echo done")
        assertEquals(HookDecision.DENY, attachedOperator.decision)

        val globalFlag = guardrail("bash", "git -C /workspace --no-pager push origin main")
        assertEquals(HookDecision.DENY, globalFlag.decision)

        // Custom protected branches work generically for any KMP project.
        val customGuardrail = EvaluatePreToolUseUseCase(protectedRefs = setOf("master", "main", "release"))
        assertEquals(HookDecision.DENY, customGuardrail("bash", "git push origin release").decision)
    }

    @Test
    fun deniesPushesWhoseTargetCannotBeProvenSafe() {
        val decision = guardrail("bash", "git push")

        assertEquals(HookDecision.DENY, decision.decision)
        assertEquals(EvaluatePreToolUseUseCase.DENY_PUSH_WITHOUT_REFSPEC, decision.rule)
        assertTrue(decision.reason.contains("refspec"))
    }

    @Test
    fun allowsFeatureBranchPushesAndNonPushCommands() {
        val feature = guardrail("bash", "git push -u origin feat/domain-5-6")
        assertEquals(HookDecision.ALLOW, feature.decision)
        assertNull(feature.rule)
        assertTrue(feature.reason.contains("ruleset"))

        val build = guardrail("bash", "./gradlew :shared:jvmTest")
        assertEquals(HookDecision.ALLOW, build.decision)
        assertNull(build.rule)
    }

    @Test
    fun ignoresNonShellToolsAndNeverEmitsAsk() {
        val read = guardrail("view", "git push origin master")
        assertEquals(HookDecision.ALLOW, read.decision, "a non-shell tool is not policed by push rules")

        // HookDecision has no ASK member by construction; assert the allow path stays an allow.
        assertTrue(HookDecision.entries.none { it.name == "ASK" })
    }

    @Test
    fun blankCommandFailsOpen() {
        assertEquals(HookDecision.ALLOW, guardrail("bash", "").decision)
        assertEquals(HookDecision.ALLOW, guardrail("bash", "   ").decision)
    }

    @Test
    fun controlSelectionCoversEveryScenarioWithATypedControl() {
        assertEquals(12, GUARDRAIL_CONTROL_SELECTION.size)

        for (control in GUARDRAIL_CONTROL_SELECTION) {
            val found = SelectGuardrailControlUseCase()(control.scenario)
            assertEquals(control.control, found?.control, "no control for '${control.scenario}'")
        }

        assertEquals(
            ControlType.PREVENTIVE,
            SelectGuardrailControlUseCase()("PREVENT DIRECT MERGE")?.type,
        )
        assertEquals(
            ControlType.DETECTIVE,
            SelectGuardrailControlUseCase()("detect hardcoded secret")?.type,
        )
        assertEquals(
            ControlType.CORRECTIVE,
            SelectGuardrailControlUseCase()("  compromised credential  ")?.type,
        )
    }

    @Test
    fun anUnknownScenarioReturnsNullRatherThanTheNearestControl() {
        // "There is no control for this" is a real answer and must not be guessed at.
        assertNull(SelectGuardrailControlUseCase()("stop the agent from deleting prod"))
    }

    @Test
    fun controlSelectionSpansAllThreeFamilies() {
        assertEquals(
            ControlType.entries.toSet(),
            GUARDRAIL_CONTROL_SELECTION.map { it.type }.toSet(),
        )
    }
}
