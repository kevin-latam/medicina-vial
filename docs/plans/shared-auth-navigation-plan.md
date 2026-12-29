# Shared authentication and navigation

- Route Android debug Google sign-in through the existing browser PKCE path. Preserve native release sign-in, explicit cancellation and unavailable-provider fallback.
- Surface interrupted requests, invalid Google responses, connectivity issues and rejected or throttled exchanges without disclosing provider details. Clear test ViewModels before resetting Main.
- Keep Home reachable from a direct verification link, protect the navigation root, and avoid duplicate certificate history entries. Do not change QR contents or certificate storage.
- Validate shared assembly, JVM and Android tests, Android debug and release compilation, Wasm distribution and Detekt. Manually check browser Back and device sign-in separately.
