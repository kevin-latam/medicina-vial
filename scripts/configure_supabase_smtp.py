#!/usr/bin/env python3
"""Point Supabase Auth (GoTrue) mail delivery at Resend over SMTP.

Registration confirmation mail is sent by GoTrue, not by the Edge Function, and GoTrue has
its own mailer. Left on Supabase's built-in provider it allows only 2 emails per hour and
only delivers to project team members, so a confirmation sent to a real user is silently
dropped. This configures GoTrue to use Resend -- the same provider the Edge Function already
uses for certificate mail -- so there is one key, one domain and one provider.

Usage:
    python3 scripts/configure_supabase_smtp.py --check     # print the current config
    python3 scripts/configure_supabase_smtp.py --apply     # write the config
    python3 scripts/configure_supabase_smtp.py --apply --verify
    python3 scripts/configure_supabase_smtp.py --env path   # use a different env file

Env file keys (KEY=value or KEY="value"):
    SUPABASE_PROJECT_REF, SUPABASE_ACCESS_TOKEN, RESEND_API_KEY

Sending domain:
    The RESEND_API_KEY must belong to the account that owns the verified sending domain
    `mail.medicina.lat`. The apex `medicina.lat` is deliberately NOT in Resend: its MX points
    at privateemail.com for receiving mail, and adding it to Resend would create a second SPF
    record and degrade deliverability.

Two traps this script exists to avoid:
  * smtp_admin_email must sit on a verified Resend domain. Using soporte@medicina.lat fails
    with "550 The medicina.lat domain is not verified", which GoTrue reports as an opaque
    "500 Error sending confirmation email".
  * The API types differ per field: smtp_port is a string, smtp_max_frequency is a number.
"""

from __future__ import annotations

import argparse
import json
import os
import ssl
import sys
import urllib.error
import urllib.request

SMTP_HOST = "smtp.resend.com"
SMTP_PORT = "587"
SMTP_USER = "resend"
SMTP_SENDER_NAME = "Medicina Vial"
SMTP_ADMIN_EMAIL = "no-reply@mail.medicina.lat"
EMAIL_SEND_RATE_LIMIT = 30


def load_env(path: str) -> dict[str, str]:
    """Read KEY=value pairs from an env file, ignoring comments and blank lines."""
    values: dict[str, str] = {}
    with open(path, encoding="utf-8") as handle:
        for raw in handle:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip().strip('"').strip("'")
    return values


def management_request(token: str, method: str, url: str, body: dict | None = None) -> dict:
    request = urllib.request.Request(
        url,
        data=json.dumps(body).encode() if body is not None else None,
        method=method,
    )
    request.add_header("Authorization", f"Bearer {token}")
    request.add_header("Accept", "application/json")
    request.add_header("Content-Type", "application/json")
    request.add_header("User-Agent", "medicina-vial-scripts")
    try:
        with urllib.request.urlopen(request) as response:
            payload = response.read().decode()
            return json.loads(payload) if payload.strip() else {}
    except urllib.error.HTTPError as error:
        raise SystemExit(f"error {error.code}: {error.read().decode()[:400]}")
    except urllib.error.URLError as error:
        raise SystemExit(f"network error: {error.reason}")


def verify_resend_smtp(api_key: str) -> None:
    """Open an SMTP session to Resend and authenticate, to fail fast on a bad key."""
    import base64
    import socket

    context = ssl.create_default_context()
    with socket.create_connection((SMTP_HOST, int(SMTP_PORT)), timeout=20) as raw:
        raw.recv(1024)
        raw.sendall(b"EHLO medicina\r\n")
        raw.recv(4096)
        raw.sendall(b"STARTTLS\r\n")
        raw.recv(1024)
        with context.wrap_socket(raw, server_hostname=SMTP_HOST) as tls:
            tls.sendall(b"EHLO medicina\r\n")
            tls.recv(4096)
            credential = base64.b64encode(b"\0" + SMTP_USER.encode() + b"\0" + api_key.encode())
            tls.sendall(b"AUTH PLAIN " + credential + b"\r\n")
            reply = tls.recv(1024).decode(errors="ignore").strip()
    if not reply.startswith("235"):
        raise SystemExit(f"Resend SMTP authentication failed: {reply}")
    print("  Resend SMTP authentication: ok")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env", default=".env", help="env file (default: .env)")
    parser.add_argument("--check", action="store_true", help="print the current mailer config")
    parser.add_argument("--apply", action="store_true", help="write the mailer config")
    parser.add_argument("--verify", action="store_true", help="authenticate against Resend SMTP")
    args = parser.parse_args()

    if not (args.check or args.apply):
        args.check = True

    if not os.path.isfile(args.env):
        raise SystemExit(f"env file not found: {args.env}")
    env = load_env(args.env)

    project_ref = env.get("SUPABASE_PROJECT_REF", "")
    token = env.get("SUPABASE_ACCESS_TOKEN", "")
    resend_key = env.get("RESEND_API_KEY", "")
    if not project_ref:
        raise SystemExit("SUPABASE_PROJECT_REF missing from the env file")
    if not token:
        raise SystemExit("SUPABASE_ACCESS_TOKEN missing from the env file")

    url = f"https://api.supabase.com/v1/projects/{project_ref}/config/auth"

    if args.check or not args.apply:
        current = management_request(token, "GET", url)
        print("current mailer config:")
        for field in (
            "smtp_host",
            "smtp_port",
            "smtp_user",
            "smtp_admin_email",
            "smtp_sender_name",
            "mailer_autoconfirm",
            "rate_limit_email_sent",
        ):
            print(f"  {field:24} = {json.dumps(current.get(field))}")

    if args.verify:
        if not resend_key:
            raise SystemExit("RESEND_API_KEY missing from the env file")
        verify_resend_smtp(resend_key)

    if args.apply:
        if not resend_key:
            raise SystemExit("RESEND_API_KEY missing from the env file")
        payload = {
            "smtp_host": SMTP_HOST,
            "smtp_port": SMTP_PORT,
            "smtp_user": SMTP_USER,
            "smtp_pass": resend_key,
            "smtp_admin_email": SMTP_ADMIN_EMAIL,
            "smtp_sender_name": SMTP_SENDER_NAME,
            "mailer_autoconfirm": False,
            "rate_limit_email_sent": EMAIL_SEND_RATE_LIMIT,
        }
        updated = management_request(token, "PATCH", url, payload)
        print("applied:")
        for field in (
            "smtp_host",
            "smtp_port",
            "smtp_user",
            "smtp_admin_email",
            "smtp_sender_name",
            "mailer_autoconfirm",
            "rate_limit_email_sent",
        ):
            print(f"  {field:24} = {json.dumps(updated.get(field))}")

    return 0


if __name__ == "__main__":
    sys.exit(main())
