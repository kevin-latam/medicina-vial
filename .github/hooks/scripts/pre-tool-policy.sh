#!/usr/bin/env bash
# GH-600 Domain 6 — preToolUse guardrail for KMP projects.
#
# Reads the hook payload on stdin and prints the decision from the same policy the Kotlin
# EvaluatePreToolUseUseCase encodes (kept in sync by scripts/pre_tool_policy.py):
#
#   {"permissionDecision":"deny","permissionDecisionReason":"..."}
#
# Policy: deny `git push` to master/main, deny a refspec-less push (unprovable target),
# allow feature-branch pushes and everything else. Hooks fail open on purpose — the branch
# ruleset is the hard control, this narrows the blast radius.
#
# Cloud agent: Linux, cwd /workspace, non-interactive — never prompts, always exits 0.
set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../../" && pwd)"

python3 "${REPO_ROOT}/scripts/pre_tool_policy.py" || true
exit 0
