#!/usr/bin/env python3
"""GH-600 Domain 5 consolidation for medicina-vial.

Merges the specialist handoff artifacts a matrix job produced into one verdict,
mirroring `ConsolidateHandoffsUseCase` in the Kotlin domain slice.

The Kotlin tests cover the pure policy deterministically with `kotlin("test")`. This
script is the CI-side IO seam — the equivalent of a JVM entry point that Gradle does
not need. It is not covered by the unit tests (correctly: it is IO), and is exercised
by the "Hook & handoff self-test" step in `.github/workflows/orchestration.yml`.

Usage:
  python3 scripts/consolidate_handoffs.py --dir handoff --out orchestration/report.md \
      --roles reviewer,auditor,verifier --task "review PR #42"

Exit code: 0 when every configured role reported `passed`, 1 otherwise — a missing
handoff is a failure, not a silent pass.
"""

from __future__ import annotations

import argparse
import json
import os
import pathlib
import sys

ROLE_ORDER = ["reviewer", "auditor", "verifier"]


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Consolidate specialist handoffs.")
    parser.add_argument("--dir", default="handoff", help="Directory of handoff JSON files.")
    parser.add_argument("--out", default="orchestration/report.md", help="Report path.")
    parser.add_argument("--roles", default=",".join(ROLE_ORDER), help="Comma-separated role list.")
    parser.add_argument("--task", default="unspecified task", help="Task label for the report.")
    return parser.parse_args()


def load_handoffs(directory: pathlib.Path) -> tuple[list[dict], list[str]]:
    errors: list[str] = []
    handoffs: list[dict] = []
    if not directory.is_dir():
        return handoffs, errors
    for path in sorted(directory.glob("*.json")):
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as exc:
            errors.append(f"{path.name}: {exc}")
            continue
        if not isinstance(payload, dict):
            errors.append(f"{path.name}: handoff must be a JSON object")
            continue
        handoffs.append(payload)
    return handoffs, errors


def validate(handoff: dict) -> list[str]:
    problems: list[str] = []
    role = handoff.get("role")
    if not role:
        problems.append("handoff has no role")
    if not handoff.get("task"):
        problems.append(f"handoff for '{role}' has no task")
    if handoff.get("status") not in {"passed", "blocked"}:
        problems.append(f"handoff for '{role}' has unknown status '{handoff.get('status')}'")
    if not handoff.get("summary"):
        problems.append(f"handoff for '{role}' has no summary")
    return problems


def consolidate(
    handoffs: list[dict],
    roles: list[str],
    task: str,
    load_errors: list[str] | None = None,
) -> dict:
    by_role: dict[str, dict] = {}
    errors: list[str] = list(load_errors or [])
    for handoff in handoffs:
        problems = validate(handoff)
        if problems:
            errors.extend(problems)
            continue
        by_role[handoff["role"]] = handoff

    ordered = [by_role[role] for role in roles if role in by_role]
    missing = [role for role in roles if role not in by_role]
    failed = [handoff for handoff in ordered if handoff["status"] == "blocked"]
    unexpected = [role for role in by_role if role not in roles]

    return {
        "task": task,
        "handoffs": ordered,
        "missing": missing,
        "failed": failed,
        "unexpected": unexpected,
        "errors": errors,
        "ok": not missing and not failed and not errors,
    }


def render(result: dict) -> str:
    lines = ["# Domain 5 coordination report", "", f"**Task:** {result['task']}", ""]
    lines += ["| Role | Status | Summary |", "|---|---|---|"]
    for handoff in result["handoffs"]:
        mark = "✅ passed" if handoff["status"] == "passed" else "❌ blocked"
        lines.append(f"| `{handoff['role']}` | {mark} | {handoff['summary']} |")
    for role in result["missing"]:
        lines.append(f"| `{role}` | ⚠️ missing | no handoff artifact was produced |")

    if result["failed"]:
        lines += ["", "## Blockers", ""]
        for handoff in result["failed"]:
            for finding in handoff.get("findings", []):
                lines.append(f"- **{handoff['role']}:** {finding}")
    if result["errors"]:
        lines += ["", "## Malformed handoffs", ""]
        lines += [f"- {error}" for error in result["errors"]]
    if result["unexpected"]:
        joined = ", ".join(f"`{role}`" for role in result["unexpected"])
        lines += ["", f"Unexpected roles ignored: {joined}"]

    verdict = (
        "**Result: all coordinated roles passed.**"
        if result["ok"]
        else "**Result: coordination blocked** — missing or failing handoff evidence."
    )
    lines += ["", verdict, ""]
    return "\n".join(lines)


def main() -> int:
    args = parse_args()
    roles = [role.strip() for role in args.roles.split(",") if role.strip()]
    handoffs, load_errors = load_handoffs(pathlib.Path(args.dir))
    result = consolidate(handoffs, roles, args.task, load_errors=load_errors)

    report = render(result)
    out_path = pathlib.Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(report, encoding="utf-8")
    print(report)

    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as handle:
            handle.write(report + "\n")

    return 0 if result["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
