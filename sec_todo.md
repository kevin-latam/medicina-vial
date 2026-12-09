# Supabase Authentication Troubleshooting

## 1. Verify Supabase Project

- [ ] Confirm project URL: `https://jdoemiefndhijmonsypn.supabase.co`
- [ ] Confirm publishable/anon key is public-only
- [ ] Remove database passwords, JWT secrets, service-role keys, and secret keys from app source
- [ ] Add environment variables through secure build configuration, never in tracked files

## 2. Verify Redirect URLs

- [ ] Site URL set to the production domain
- [ ] Production redirect URL allowlisted
- [ ] Local redirect URL allowlisted:
  - `http://localhost:8080`
  - `http://localhost:8080/**`
- [ ] No trailing slash mismatch between app origin and Supabase redirect

## 3. Verify OAuth Providers

### Google

- [ ] Google provider enabled in Supabase
- [ ] Google OAuth callback configured in Supabase
- [ ] Google Client ID configured in Supabase
- [ ] Google Client Secret configured in Supabase
- [ ] Google Cloud authorized redirect URI points to Supabase callback, not localhost

### GitHub

- [ ] GitHub provider enabled in Supabase
- [ ] GitHub OAuth callback configured in Supabase
- [ ] GitHub Client ID configured in Supabase
- [ ] GitHub Client Secret configured in Supabase

## 4. Verify Email Authentication

- [ ] Email/password provider enabled
- [ ] Email confirmation behavior chosen for development or production
- [ ] Signup response handled
- [ ] Signin response handled
- [ ] Invalid credentials produce a visible error

## 5. Verify Wasm Callback Handling

- [ ] `window.location.origin` is used as `redirect_to`
- [ ] OAuth URL starts with the real Supabase project URL
- [ ] Provider is sent as `google` or `github`
- [ ] `access_token` is read from URL hash
- [ ] Token is saved in browser storage
- [ ] Token is removed from the browser URL bar
- [ ] Existing stored token is restored on app startup
- [ ] `/auth/v1/user` is called with Bearer token to verify session
- [ ] Sign-out removes the stored token

## 6. Verify Headers and Hosting

- [ ] Vercel redirect rules load the app for SPA routes
- [ ] `COOP` and `COEP` headers are deployed
- [ ] Production callback origin matches Supabase URL Configuration
- [ ] No stale preview Vercel origin is used

## 7. Verification Commands

- [ ] `./gradlew :shared:compileKotlinWasmJs :composeApp:wasmJsBrowserDevelopmentDistribution --no-daemon`
- [ ] Test Email signup/signin locally
- [ ] Test Google login locally
- [ ] Test GitHub login locally
- [ ] Test production callback after domain configuration
- [ ] Test sign-out and stored-session restore
