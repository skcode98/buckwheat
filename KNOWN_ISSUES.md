# Known issues (build testing, 2026-12-21)

Issues found while testing the current build. Keep this file current: every entry has
symptom, root cause, fix, and verification status.

## 1. Rest option does not open from Settings

**Symptom.** Settings > Rest is visible but tapping it shows nothing.

**Root cause.** Settings itself is a bottom sheet (`SETTINGS_SHEET`). The wrapper uses
Material2 `ModalBottomSheetLayout`, which is an inline layout, so sibling composition
order decides z-order. The `DEFAULT_RECALC_BUDGET_CHOOSER` wrapper was declared before
`SETTINGS_SHEET`, so the chooser opened underneath the Settings sheet - invisible and
input-blocked.

**Fix.** In `app/src/main/java/com/danilkinkin/buckwheat/home/BottomSheets.kt`, moved the
`DEFAULT_RECALC_BUDGET_CHOOSER` wrapper to immediately after `SETTINGS_SHEET`, with a
comment explaining the stacking rule.

**Verification.** Pending the next compile + full test run.

## Known deferred items (not bugs)

- SQLCipher encryption - needs dependency approval.
- F12 Stage 3 mandate matching - needs privacy sign-off.
- Savings budget / track-type budget behavior - meaning undefined.
- Optional budget category-limit table.
- F17 widget reorder and shared-element transitions.

## Reports pending details

The user mentioned additional issues found in the build. Add them here with the same
structure (symptom, root cause, fix, verification) as they are reported.

## 2. Analytics page crash (fixed, verification pending)
- Symptom: `IllegalStateException: Asking for intrinsic measurements of SubcomposeLayout layouts is not supported...`
- Cause: `analytics/Analytics.kt:195` wrapped the whole vertically scrollable analytics page in `Surface(Modifier.height(IntrinsicSize.Min))`; intrinsic measurement reached a lazy/subcompose child.
- Fix: `Surface(Modifier.fillMaxSize())`.

## 3. Notification page crash (fixed, verification pending)
- Symptom: `IllegalStateException: Vertically scrollable component was measured with an infinity maximum height constraints...`
- Cause: nested vertical scrolls. `NotificationsSheet` already has `verticalScroll`; `SpendDigestSetting`'s notification toggle extra content added another `Column(verticalScroll)` around a single `TextRow`.
- Fix: removed the inner `verticalScroll` in `settings/SpendDigestSetting.kt`. The frequency `AlertDialog` keeps its scroll because dialogs get bounded constraints.
- Note: the crash stack had no app frames; this is the identified nested-scroll path and is being verified with the full suite.
