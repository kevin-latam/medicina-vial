# Plan: Multi-Account Menu

## Goal
Add multiple saved accounts in Spanish, with a compact header avatar and account-switching menu.

## Implementation
1. Add serializable saved-account models and account-store state.
2. Extend browser/platform auth services with account load/save/switch/sign-out operations.
3. Update `AuthViewModel` to persist sessions and restore or switch accounts.
4. Add a Material 3 avatar dropdown in the app header with Spanish labels:
   - "Sesión iniciada como"
   - "Cambiar de cuenta"
   - "Añadir otra cuenta"
   - "Cerrar sesión"
5. Keep the auth card as the add-account/sign-in flow and allow backdrop dismissal.

## Validation
- Shared Wasm compile
- Compose Wasm browser development distribution
- Header/menu UI diagnostics
