#!/usr/bin/env bash
# GH-600 Domain 6 — postToolUse observer (detective control) for KMP projects.
#
# Records a one-line audit trail for edits, file creations, and shell commands after they
# succeed, so a reviewer can answer "what did the agent touch?" without reading session logs.
#
#   CI:    appends to $GITHUB_STEP_SUMMARY (durable, reviewable)
#   local: appends a JSON line to temp/agent-audit.log (gitignored)
#
# Never fails the tool call — a detective hook that breaks the tool it watches would be a
# preventive hook wearing a costume.
set -uo pipefail

SUMMARY="$(python3 -c '
import json, re, sys
SECRET_PATTERNS = [
    (re.compile(r"\b(gh[pousr]_[A-Za-z0-9_]+|github_pat_[A-Za-z0-9_]+)\b"), "[REDACTED]"),
    (re.compile(r"(?i)(Bearer\s+)[^\s\"\x27]+"), r"\1[REDACTED]"),
    (re.compile(r"(?i)([A-Z0-9_]*(?:TOKEN|SECRET|PASSWORD|API_KEY|KEYSTORE)[A-Z0-9_]*=)[^\s\"\x27]+"), r"\1[REDACTED]"),
]
def sanitize(value: str) -> str:
    for pattern, repl in SECRET_PATTERNS:
        value = pattern.sub(repl, value)
    return value[:200] + ("..." if len(value) > 200 else "")

raw = sys.stdin.read()
try:
    payload = json.loads(raw) if raw.strip() else {}
    args = payload.get("toolArgs")
    if isinstance(args, str):
        try:
            args = json.loads(args)
        except json.JSONDecodeError:
            args = {}
    args = args if isinstance(args, dict) else {}
    detail = str(args.get("command") or args.get("file_path") or args.get("path") or "(no detail)")
    print(json.dumps({"tool": payload.get("toolName"), "detail": sanitize(detail)}))
except Exception as exc:  # noqa: BLE001 - a broken payload must not fail the tool call
    print(json.dumps({"tool": "unknown", "error": str(exc)}))
' 2>/dev/null || echo '{"tool":"unknown"}')"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  printf '### agent activity (postToolUse)\n\n```json\n%s\n```\n' "$SUMMARY" >> "$GITHUB_STEP_SUMMARY"
else
  mkdir -p temp
  printf '%s\n' "$SUMMARY" >> temp/agent-audit.log
fi

exit 0
