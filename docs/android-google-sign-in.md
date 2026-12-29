# Native Google sign-in on Android

Android release builds use the Credential Manager `GetSignInWithGoogleOption` flow instead of opening the
browser. The Supabase session is still established server-side: the app sends the Google ID
token plus a nonce to GoTrue's `/auth/v1/token?grant_type=id_token` endpoint.

## Configuration

`BuildConfig.GOOGLE_WEB_CLIENT_ID` is resolved at build time from, in order:

1. The `GOOGLE_ID` Gradle property (`-PGOOGLE_ID=...` or `gradle.properties`).
2. The `GOOGLE_ID` environment variable.
3. A `GOOGLE_ID=...` line in the repo-root `.env` (with or without `export`, optional quotes).

The value must be the **public Web OAuth client ID**
(`<number>-<hash>.apps.googleusercontent.com`), the same Web client configured in Supabase
Authentication → Providers → Google. Anything that does not match that pattern is dropped,
and the app falls back to the browser PKCE flow. No client secret is ever bundled; secrets
stay server-side only.

## Google Cloud setup

In the same Google Cloud project that owns the Web client used by Supabase:

- Register an **Android OAuth client** for each package name and signing-certificate SHA-1.
  Register the release/upload key SHA-1 and, once enrolled in Play App Signing, the Play
  signing-certificate SHA-1 as well. The debug keystore SHA-1 is only needed for native
  debug builds; `BuildConfig.DEBUG` builds skip the native sheet and use browser OAuth, so
  a registered debug SHA-1 is optional.
- Keep the Web client as the audience Supabase verifies; the Android clients authorize the
  native sheet for each app signature.
- Leave nonce checking enabled in Supabase — the app sends a hashed nonce with every request.
- Allow the app callback `lat.medicina://auth/callback` in Supabase
  Authentication → Redirect URLs; the browser PKCE path returns through that redirect.

## Behavior

- Debug builds (`BuildConfig.DEBUG`) skip the native sheet entirely and always use the
  browser PKCE flow, so unregistered debug signing keys cannot fail sign-in.
- Token received → exchanged for a Supabase session directly; the browser is never opened.
- User cancels the sheet → the form returns to signed-out without any browser launch.
- Native flow unavailable (missing Play services, unconfigured client ID) → the existing
  browser PKCE fallback runs unchanged.

Cancellation of the in-flight request propagates normally and never launches the browser.
