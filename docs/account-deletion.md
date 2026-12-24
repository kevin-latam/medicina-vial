# Account deletion

Users can delete their account and associated data from the drawer: menu →
**Eliminar mis datos** → confirm with **Eliminar cuenta y datos**.

## Server-side

`UserDataErasureRepository.deleteAccount(userId, accessToken)` calls the Supabase RPC
`POST /rest/v1/rpc/delete_my_account` with `Authorization: Bearer <session token>`, the
`apikey` header and body `{"p_confirm_user_id": "<confirmed user id>"}`. The RPC must return
literal `true`.

**Apply the new `delete_my_account` Supabase migration BEFORE rolling out the web or client
builds** — older servers reject the call and deletion fails with a re-login suggestion.

## What is removed

- The auth account and server-side records owned by the confirmed user.
- Certificates, evaluations, home-exam deliveries and drafts stored for that user.
- Local device data: session, cached certificates, encrypted drafts and saved accounts for
  the deleted user only — other signed-in accounts are preserved.

External provider accounts (Google) are never deleted. Copies on other devices/browsers must
be cleared there. Already-sent emails cannot be recalled; provider logs/backups may persist
until rotation. Public instructions: `/delete-account.html` (linked from
`/privacy.html` footer and body).

## Smoke test

Use a disposable test account only — never a real one:

1. Sign in, open the menu, tap **Eliminar mis datos**.
2. Verify the dialog shows the account email, then confirm with **Eliminar cuenta y datos**.
3. Expect the «Cuenta y datos eliminados» feedback, signed-out state, and the account absent
   on a following sign-in attempt.
4. Repeat with the backend unreachable/denying: the account must remain usable and the local
   data must be preserved.
