#!/usr/bin/env python3
"""GH-600 Domain 6 preToolUse guardrail for KMP projects.

Reads a hook payload (`toolName`, `toolArgs`, `cwd`, `sessionId`) on stdin, evaluates it
with the same policy the Kotlin `EvaluatePreToolUseUseCase` encodes, and prints the
permission-decision JSON the hook runner expects:

  {"permissionDecision":"deny","permissionDecisionReason":"..."}

The Kotlin use case is the source of truth and is unit-tested; this script is the hook
entry point that CI self-tests (".github/workflows/orchestration.yml"). Keeping the policy
in Kotlin and the IO here mirrors the Domain 4/5 split (pure slice + thin seam).

Override protected branches per project via `GH600_PROTECTED_REFS` (comma-separated,
defaults to `master,main`).

Cloud-agent notes: Linux only, cwd is /workspace when the repo is cloned, non-interactive —
this script never prompts and always exits 0 so a broken hook fails open.
"""

from __future__ import annotations

import json
import os
import re
import sys

SHELL_TOOLS = {"bash", "powershell"}
DEFAULT_PROTECTED_REFS = {"master", "main"}
SEGMENT_SEPARATOR_RE = re.compile(r"&&|\|\||[;|\n]")
GLOBAL_VALUE_FLAGS = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env"}
PUSH_VALUE_FLAGS = {"-o", "--push-option", "--repo", "--receive-pack", "--exec"}


def protected_refs() -> set[str]:
    override = os.environ.get("GH600_PROTECTED_REFS", "").strip()
    if not override:
        return DEFAULT_PROTECTED_REFS
    parsed = {ref.strip() for ref in override.split(",") if ref.strip()}
    return parsed or DEFAULT_PROTECTED_REFS


def _parse_segment(segment: str) -> dict | None:
    tokens = [tok for tok in re.split(r"\s+", segment.strip()) if tok]
    git_index = next((i for i, tok in enumerate(tokens) if tok == "git" or tok.endswith("/git")), -1)
    if git_index == -1:
        return None

    idx = git_index + 1
    while idx < len(tokens) and tokens[idx].startswith("-"):
        idx += 2 if tokens[idx] in GLOBAL_VALUE_FLAGS else 1
    if idx >= len(tokens) or tokens[idx] != "push":
        return None

    start = idx + 1
    stop = next((i for i in range(start, len(tokens)) if tokens[i].startswith((">", "<"))), len(tokens))
    args = [tok.strip("'\"") for tok in tokens[start:stop]]

    positional: list[str] = []
    i = 0
    while i < len(args):
        arg = args[i]
        if arg in PUSH_VALUE_FLAGS:
            i += 2
        elif arg.startswith("-"):
            i += 1
        else:
            positional.append(arg)
            i += 1

    refspecs = positional[1:]  # positional[0] is the remote
    forced = any(
        a == "--force"
        or a == "--force-with-lease"
        or a.startswith("--force-with-lease=")
        or (a.startswith("-") and not a.startswith("--") and "f" in a)
        for a in args
    ) or any(spec.startswith("+") for spec in refspecs)

    targets = [
        spec.split(":")[-1].removeprefix("+").removeprefix("refs/heads/")
        for spec in refspecs
    ]
    return {"targets": targets, "refspecs": refspecs, "forced": forced}


def extract_pushes(command: str) -> list[dict]:
    """Return every `git push` invocation in a (possibly chained) shell command."""
    pushes = []
    for segment in SEGMENT_SEPARATOR_RE.split(command):
        parsed = _parse_segment(segment)
        if parsed is not None:
            pushes.append(parsed)
    return pushes


def evaluate(payload: dict) -> dict:
    """Deterministic push policy; allows everything it cannot classify (fails open)."""
    tool_name = str(payload.get("toolName", ""))
    if tool_name.lower() not in SHELL_TOOLS:
        return allow("No shell push policy applies to this tool call.")

    args = payload.get("toolArgs")
    if isinstance(args, str):
        try:
            args = json.loads(args)
        except json.JSONDecodeError:
            args = {}
    command = args.get("command", "") if isinstance(args, dict) else ""

    if not command:
        return allow("No git push in command.")

    pushes = extract_pushes(command)
    if not pushes:
        return allow("No git push in command.")

    refs = protected_refs()
    protected = next((t for push in pushes for t in push["targets"] if t in refs), None)
    if protected:
        return deny(
            f"Direct push to protected branch '{protected}' is blocked by policy. "
            "Push a feature branch and open a pull request instead."
        )
    if any(not push["refspecs"] for push in pushes):
        return deny(
            "git push without a refspec cannot prove the target is not a protected branch. "
            "Push explicitly: git push -u origin <branch>."
        )
    all_targets = list(dict.fromkeys(t for push in pushes for t in push["targets"]))
    return allow(
        f"Feature-branch push to '{', '.join(all_targets)}' allowed; "
        "the branch ruleset still gates the default branch."
    )


def allow(reason: str) -> dict:
    return {"permissionDecision": "allow", "permissionDecisionReason": reason}


def deny(reason: str) -> dict:
    return {"permissionDecision": "deny", "permissionDecisionReason": reason}


def main() -> int:
    raw = sys.stdin.read()
    try:
        payload = json.loads(raw) if raw.strip() else {}
    except json.JSONDecodeError as exc:
        print(f"guardrail hook received non-JSON payload: {exc}", file=sys.stderr)
        return 0  # fail open
    if not isinstance(payload, dict):
        payload = {}
    print(json.dumps(evaluate(payload)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
