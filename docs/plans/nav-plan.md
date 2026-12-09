# Navigation Plan

## Goal

Replace the mixed UI-state routing in `App.kt` with explicit app destinations while preserving the existing Visually established UX.

## Current Problem

The app currently uses `DebtQuizViewModel.step` for both screen identity and quiz progress:

- `Intro`
- `QuestionStep(index)`
- `Calculating`
- `Result(invoice)`

This makes invoice presentation, quiz progress, browser Back, and card dismissal depend on the same state machine. The saved invoice card is also an overlay inside `IntroScreen`, while opening an invoice changes the quiz ViewModel state to `Result`.

## Target Routes

Use Compose Navigation routes as the primary destination hierarchy:

- `home`: Hero and saved-invoice card.
- `quiz`: Quiz questions and calculating state.
- `invoice/{invoiceId}`: Saved or newly generated invoice.
- `auth`: Optional route or existing modal; authentication should remain an app-level overlay for the first implementation.

`DebtQuizViewModel` remains responsible for quiz answers and invoice calculation. It should no longer own top-level destination identity, except for nested quiz progress where appropriate.

## Back Stack Rules

- Home → Quiz: pushes `quiz`.
- Home hero or 60-second CTA:
  - If a saved invoice exists, navigate to `invoice/{invoiceId}`.
  - Otherwise navigate to `quiz`.
- Disputar: from the saved-invoice card, navigate to `quiz`.
- New quiz result: navigate to `invoice/{invoiceId}` and avoid a separate `Result` screen in `DebtQuizViewModel`.
- Invoice Back: return to Home.
- Quiz question Back: move to the previous question.
- First quiz question Back: return to Home.
- Calculating: Back is ignored until the invoice is produced.

## Card and Invoice Separation

- `latestInvoice` remains the authoritative loaded/saved invoice.
- Saved-invoice card visibility is local presentation state and must not clear `latestInvoice`.
- Opening a saved invoice navigates explicitly to `invoice/{invoiceId}`.
- Closing/dismissing the card leaves the retained invoice available to hero and CTA actions.
- Anonymous quiz: invoice navigation is allowed for viewing, but no Supabase save occurs without an access token.

## Browser Behavior

- Introduce route-driven navigation for browser and native Back behavior.
- Replace ad hoc `when` logic in `addBrowserPopStateListener` with route-aware Back handling.
- Do not add browser history for card dismissal or card visibility changes.
- Push one history entry for true destinations: Home → Quiz/Invoice.
- Preserve account switching, logout, and authentication overlays without routing them through invoice state.

## Implementation Phases

1. Add small route definitions in `presentation/navigation`.
2. Add `NavHost` and `rememberNavController` to `App.kt`.
3. Move Intro, Quiz, and Invoice destinations into `composable` blocks.
4. Add wrapper callbacks for Home, Quiz, and Invoice navigation.
5. Update `DebtQuizViewModel` navigation-facing methods:
   - Remove top-level `Intro` and `Result` routing ownership.
   - Keep nested question/calculation state and emit a generated invoice.
6. Replace browser pop-state precedence logic with route-aware actions.
7. Add navigation tests for home, quiz, saved invoice, generated invoice, and Back behavior.

## Rollback Plan

- Keep the existing ViewModel methods until the route migration compiles.
- If navigation integration fails, restore `App.kt` from the pre-navigation change and retain route files unused.
- Do not revert invoice persistence or authentication edits during rollback.
- A single navigation commit should be isolated for easy revert.

## Verification

- `./gradlew :shared:jvmTest`
- `./gradlew :shared:compileKotlinWasmJs`
- `./gradlew :composeApp:wasmJsBrowserDevelopmentDistribution`
- Manual checks:
  - Persisted login restores latest invoice.
  - Dismissing card keeps invoice CTA available.
  - 60-second CTA opens invoice for registered user with invoice.
  - 60-second CTA starts quiz with no invoice or for anonymous user.
  - Disputar starts quiz.
  - Browser and native Back return to expected destination.

## Logout and Disputar Behavior

- Disputar must clear `latestInvoice` in the in-memory ViewModel and reset all quiz answers before starting a fresh quiz.
- Clearing the in-memory invoice is not a database deletion. Supabase must retain the user's existing persisted invoice unless a separate delete feature is intentionally implemented.

## Logout and Account Switching

- Keep persisted accounts in `medicina_saved_accounts` for multi-account switching.
- Remove the active account and clear `sb_access_token` when no fallback account remains.
- If another account remains, switch active account and reload that account's latest invoice.
- Never store invoice payloads in localStorage as authority; Supabase remains authoritative.
- Clear `latestInvoice` and quiz state whenever the active account changes or signs out.
