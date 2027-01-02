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

**Verification.** Code-verified (wrapper order present). Compile PASS 2027-01-01 job `20270101-090112-d9c821ad` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## Known deferred items (not bugs)

- SQLCipher encryption - needs dependency approval.
- F12 Stage 3 mandate matching - needs privacy sign-off.
- Savings budget / track-type budget behavior - meaning undefined.
- Optional budget category-limit table.
- F17 widget reorder and shared-element transitions.

## Reports pending details

## 2027-01-01 deep audit tracking

- **BILL-01 — Implemented; compile verified.** Bill load/image/empty-draft/missing-parent/OCR/save-fallback errors were hardcoded in `BillBreakdownViewModel.kt`. Added resource IDs to state and resolve them in both bill UI error surfaces; reset resource errors when retrying or entering manual mode. Existing provider/repository detail messages remain available. New messages live in `res/values/strings.xml`; existing read/save resources reused. This enables translation; it does not add translations. Compile PASS `20270101-081049-bdce8113`; runtime error-path checks pending.
- **MOOD-01 — Confirmed; pending fix.** `MoodEditorSlider.kt` documents tapping but only handles drag gestures; track also lacks adjustable accessibility semantics. Verify tap, drag and accessibility adjustment before closing.
- **Audit coverage — In progress.** Wealth/mood/prediction audit returned two findings after retry. Settings/wallet/accounts, editor/history/analytics and data/backup/import audits failed provider usage limits without findings. Do not treat these areas as reviewed or clean.
- **PRED-01 — Implemented; compile and engine tests verified.** Remaining-period selection was disabled on the last day and budget comparison checked tomorrow even though forecasts start today. `SpendingPredictionSheet.kt` now uses `resolvePredictionRange` for both eligibility and comparison, eliminating divergent date rules. `SpendingPredictionTest.resolvesForwardOnlyPeriodPresets` covers same-day and expired periods. Job `20270101-082209-53527366` PASS: 26 tests, 0 failures/errors/skips, including production Kotlin compilation. Device UI smoke remains pending.
- **MOOD-02 — Confirmed; fix pending.** `MoodAiRefinementWorker.kt:118` persists refined scores with source AUTO. `MoodEngine.kt:147` honors stored scores only for MANUAL, and `MoodTaggingScheduler.kt:56-57` replaces differing AUTO scores. Thus charts ignore refinement and subsequent tagging erases it. Need explicit refinement provenance plus DAO race protection; regression must cover analytics and preservation across unrelated saves.
- **Verification — Partial.** Bill localization compile PASS: job `20270101-081049-bdce8113`, `:app:compileDebugKotlin`, exit 0. Subsequent prediction run `20270101-082209-53527366` compiled current production/test code and passed all 26 `SpendingPredictionTest` tests. No device smoke yet. Wealth/mood audit returned two findings; other three delegated audits remain quota-blocked. Prior entries below retain their original verification status.

The user mentioned additional issues found in the build. Add them here with the same
structure (symptom, root cause, fix, verification) as they are reported.

## 2. Analytics page crash (fixed, verification pending)
- Symptom: `IllegalStateException: Asking for intrinsic measurements of SubcomposeLayout layouts is not supported...`
- Cause: `analytics/Analytics.kt:195` wrapped the whole vertically scrollable analytics page in `Surface(Modifier.height(IntrinsicSize.Min))`; intrinsic measurement reached a lazy/subcompose child.
- Fix: `Surface(Modifier.fillMaxSize())`.
- Verification: Code-verified (top-level analytics Surface uses `fillMaxSize()`). Compile PASS 2027-01-01 job `20270101-090112-d9c821ad`. Runtime device check still recommended.

## 3. Notification page crash (fixed, verification pending)
- Symptom: `IllegalStateException: Vertically scrollable component was measured with an infinity maximum height constraints...`
- Cause: nested vertical scrolls. `NotificationsSheet` already has `verticalScroll`; `SpendDigestSetting`'s notification toggle extra content added another `Column(verticalScroll)` around a single `TextRow`.
- Fix: removed the inner `verticalScroll` in `settings/SpendDigestSetting.kt`. The frequency `AlertDialog` keeps its scroll because dialogs get bounded constraints.
- Note: the crash stack had no app frames; this is the identified nested-scroll path and is being verified with the full suite.
- Verification: Code-verified (no extra nested verticalScroll in toggle content; AlertDialog keeps bounded scroll). Compile PASS 2027-01-01 job `20270101-090112-d9c821ad`. Runtime device check still recommended.

## 4. Normalization/Rules settings UI+validation hardening (implemented, compile+targeted tests verified)
- Symptom: Normalization group target picker used a non-wrapping `Row`; multiple variant chips could clip/overflow on narrow screens. Normalization and Rules audit rows showed garbled arrow glyphs instead of direction arrows. Rules editor allowed saving blank condition values and blank non-BLOCK action values, creating invalid rules.
- Cause: `NormalizationSheet.kt` rendered choice chips in a plain `Row` and used a corrupted arrow character. `RulesManagementSheet.kt` audit summary used a corrupted arrow character; `RuleEditorDialog` enabled Save when lists were non-empty but did not validate field values.
- Fix: `NormalizationSheet.kt` switched choice chips to `FlowRow` and replaced garbled arrow with `→`. `RulesManagementSheet.kt` replaced garbled audit arrow with `→`; added save-time validation (trim name, require non-blank condition values, require non-blank non-BLOCK action values, clear BLOCK action value) so invalid rules cannot be saved.
- Verification: Targeted tests PASS job `20270101-193215-d4dfce48` (`com.danilkinkin.buckwheat.settings.NormalizationSheetTest`, `com.danilkinkin.buckwheat.rules.RuleEngineTest`, 22 tests, 0 failures/errors/skips, exit 0). Fresh compile PASS job `20270101-193554-8a1ebee9` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 5. App lock settings dialog hardening (implemented, compile+targeted tests verified)
- Symptom: Remove-PIN confirmation used a normal TextButton for a destructive action. PIN setup/change dialogs used "Save" for intermediate steps and had no in-flight guard, so async verify/save actions could be double-submitted. Change-PIN current-step did not explicitly handle a missing stored PIN hash.
- Cause: `AppLockSetting.kt` used default dialog button colors for destructive confirmation, reused the save label across intermediate/final steps, and launched async repository operations without a busy guard/state.
- Fix: `AppLockSetting.kt` styles Remove-PIN confirmation with error color, adds `busy` guards for setup/change flows (disables confirm/cancel/dismiss while busy), uses `Next` for intermediate steps and `Save` for final step, and handles missing stored hash safely during current-PIN verification. `res/values/strings.xml` adds `app_lock_next`.
- Verification: Targeted tests PASS job `20270101-194818-a9f6dd08` (`com.danilkinkin.buckwheat.data.AppLockRepositoryTest`, `com.danilkinkin.buckwheat.data.AppLockViewModelTest`, `com.danilkinkin.buckwheat.util.AppLockPolicyTest`, 28 tests, 0 failures/errors/skips, exit 0). Fresh compile PASS job `20270101-195430-0a99ce3c` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 6. Tools screen UI consistency hardening (implemented, compile verified)
- Symptom: Tools screen had garbled separator glyphs in associated-title/template/automation text, hardcoded "Even split"/"Multiplier"/"Suggestions" labels, and toggle rows that only reacted on the Switch control (not the full row).
- Cause: `ToolsScreen.kt` contained corrupted separator characters and literal UI strings; `ToggleRow` used `Switch(onCheckedChange=...)` without row-level toggle semantics.
- Fix: `ToolsScreen.kt` replaces garbled separators with readable `→`/`·`/`—`/`×` characters, moves "Even split"/"Multiplier"/"Suggestions" to string resources, and makes `ToggleRow` whole-row toggleable (`Role.Switch`) while keeping Switch visual state. `strings.xml` adds `tools_even_split`, `tools_multiplier`, `tools_suggestions`.
- Verification: No dedicated ToolsScreen UI/unit tests found; no logic-path tests applicable to this UI-only slice. Fresh compile PASS job `20270101-200952-71bb7e9f` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 7. Screenshot import sheet compose-state hardening (implemented, compile+targeted test verified)
- Symptom: Screenshot import REVIEW state corrected empty-draft/index state during composition.
- Cause: `ScreenshotImportSheet.kt` mutated `stage`/`currentIndex` inside the composable REVIEW branch (composition-time side effect).
- Fix: moved empty-drafts transition to `LaunchedEffect` and removed composition-time `currentIndex` mutation; callbacks still manage index.
- Verification: Targeted test PASS job `20270101-201827-67007d47` (`com.danilkinkin.buckwheat.screenshotimport.ScreenshotSpendImportTest`, 31 tests, 0 failures/errors/skips, exit 0). Fresh compile PASS job `20270101-202237-08db6f2d` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 8. Bill review discard/save conflict hardening (implemented, compile verified)
- Symptom: Bill review "Discard" actions remained enabled while save was in progress.
- Cause: `BillReviewScreen.kt` disabled Save/Save & Verify on `state.saving` but left discard actions enabled.
- Fix: disable both discard actions when `state.saving` is true.
- Verification: No dedicated BillReviewScreen UI test found; no applicable targeted logic test for this UI-state guard. Fresh compile PASS job `20270101-202900-b6023297` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 9. Notification toggle row accessibility/UX hardening (implemented, compile verified)
- Symptom: Notification settings toggle rows (shared component used by SpendDigest/BudgetAlerts/RecurringReminder/Autocapture and similar) toggled only via the Switch control, not the full row.
- Cause: `NotificationToggleSetting.kt` used `Switch(onCheckedChange = { onToggle() })` without row-level toggle semantics.
- Fix: made the row whole-row `toggleable(Role.Switch)` and set Switch to visual-only (`onCheckedChange = null`) to avoid double-toggle.
- Verification: No dedicated UI test for this shared settings row. Fresh compile PASS job `20270101-203618-182a9346` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 10. Past periods delete dialog layout hardening (implemented, compile verified)
- Symptom: Past periods delete dialog placed two actions (delete budget+transactions, cancel) in dismiss row, risking cramped/overflowed controls and unclear destructive styling.
- Cause: `PastPeriodsSheet.kt` used a horizontal dismiss row for two actions while confirm held the third.
- Fix: stacked destructive actions vertically in confirm slot with explicit error color; kept Cancel as sole dismiss action.
- Verification: No dedicated PastPeriodsSheet UI test found. Fresh compile PASS job `20270101-204453-98cc52f2` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 11. Period detail export/delete UX hardening (implemented, compile verified)
- Symptom: Period detail export/print actions silently no-op when amounts are hidden; delete confirmation used default (non-destructive) action color.
- Cause: `PeriodDetailSheet.kt` returned early on masked amounts in launchers/handlers without user feedback and used default TextButton color for delete confirm.
- Fix: show `amounts_hidden` snackbar when masked export/print is attempted; style delete confirmation as destructive.
- Verification: No dedicated PeriodDetailSheet UI test found. Fresh compile PASS job `20270101-205231-bd9de504` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 12. Goals allocate/payment dialog validation (implemented, compile verified)
- Symptom: Goal allocate and loan-payment dialogs accepted taps when amount was invalid/missing; action silently no-op.
- Cause: `GoalsSheet.kt` parsed amount on click and returned early without disabling confirm.
- Fix: disable confirm buttons until a valid positive amount is present.
- Verification: No dedicated GoalsSheet UI test found. Fresh compile PASS job `20270101-205956-27c28f48` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 13. Backup/restore action overlap guard (implemented, compile verified)
- Symptom: Restore action remained clickable while backup export was in progress.
- Cause: `BackupRestoreSetting.kt` disabled only export row during `isExporting`.
- Fix: disable restore row while export is in progress.
- Verification: No dedicated BackupRestoreSetting UI test found. Fresh compile PASS job `20270101-210708-64fe0a9b` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 14. Statement import cancel-during-import guard (implemented, compile verified)
- Symptom: Statement import Cancel remained enabled while import was running.
- Cause: `StatementImportSheet.kt` disabled confirm during import but left Cancel enabled.
- Fix: disable Cancel while `isImporting` is true.
- Verification: No dedicated StatementImportSheet UI test found. Fresh compile PASS job `20270101-211456-32844345` (`:app:compileDebugKotlin`, exit 0). Runtime device check still recommended.

## 15. Accounts archive dialog destructive action styling (implemented, compile verified)
- Symptom: Archive account confirmation used default action color for destructive archive action.
- Cause: AccountsSheet.kt archive AlertDialog confirm TextButton used default colors.
- Fix: styled archive confirm action with error color (ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)).
- Verification: No dedicated AccountsSheet UI test found. Fresh compile PASS job 20270101-212352-6fa2be84 (:app:compileDebugKotlin, exit 0). Runtime device check still recommended.

## 16. Keypad bill button + add-spend attach action (implemented, compile verified)
- Symptom: Keypad shortcut labeled as bill used blur-amount toggle behavior; no direct bill/receipt photo entry from keypad or add-spend form.
- Cause: Keyboard.kt mapped HomeCard.BILL to blur toggle (ic_money/switchBlurRecentsAmounts); SpendForm.kt had no attach/import action.
- Fix: remapped HomeCard.BILL shortcut to open screenshot/bill import sheet (SCREENSHOT_IMPORT_SHEET) with receipt icon/content desc; added "Attach bill/photo" (screenshot_import_title) action in SpendForm and tightened M3 form layout (toned amount surface, consistent shapes/spacing, anchored cancel/save row).
- Verification: No dedicated UI test found. Fresh compile PASS job 20270101-225120-5c0a6531 (:app:compileDebugKotlin, exit 0). Runtime device check still recommended.

## 17. History loading skeleton + budget pace row clarity (implemented, compile verified)
- Symptom: Search/history empty/loading behavior could show skeleton inconsistently; budget forecast/pace row lacked explicit on-track/over-pace label (user reported forecast/pace estimate missing/confusing).
- Cause: HistorySkeletonSlot used one-shot 900ms window keyed only to initial composition; BudgetSummary forecast row showed projection text without explicit status label.
- Fix: made skeleton deterministic (loading && historyRows.isEmpty()); clarified BudgetSummary forecast row with "Spending forecast" label and explicit On track / Over pace status; added udget_on_track/udget_over_pace strings.
- Verification: No dedicated UI test found. Fresh compile PASS job 20270101-231650-8fe0cd97 (:app:compileDebugKotlin, exit 0). Runtime device check still recommended.

## 18. Currency chooser compactness (implemented, compile verified)
- Symptom: Select-currency dialog used full remaining height, leaving large dead space and oversized cards.
- Cause: WorldCurrencyChooser.kt used weighted/full-size grid container and roomy card padding.
- Fix: bounded grid/empty-state heights (heightIn), tightened card spacing/typography, kept search/actions anchored.
- Verification: Fresh compile PASS job 20270101-232847-e6657baf (:app:compileDebugKotlin, exit 0) after fixing missing heightIn import (prior FAIL 20270101-232532-f5a76b96). Runtime device check still recommended.

## 19. Category caps UI declutter (implemented, compile verified)
- Symptom: Category caps sheet showed stacked duplicate helper banners/hints (auto-assign card + description + swipe hint + duplicate info callout), making composer cluttered.
- Cause: redundant explanatory blocks in CategoryCapsSheet.kt.
- Fix: removed duplicate swipe hint and duplicate info callout; kept one concise description and existing editor/list behavior.
- Verification: Fresh compile PASS job 20270102-061242-6e0af1bd (:app:compileDebugKotlin, exit 0). Runtime device check still recommended.

## 20. UI/UX nine-item polish pass (implemented, compile verified)
- Keypad toolbar (item 1): added width-aware horizontal scroll + compact assistant fallback so 5 shortcuts never clip; bill shortcut opens receipt/screenshot import; Home customization label is now `cards_home_bill` ("Bills & receipts") instead of "Bill breakdown".
- Drawer alignment (item 2): unified drawer/section insets, 48dp min rows, vertically centered icons, trailing metadata, and inset dividers in agent ChatDrawerSheet.
- Add Spend form (item 3): tonal amount card, consistent rounded inputs, compact quick attach-bill row with icon/subtitle, pinned Cancel/Save footer with explicit readable disabled colors.
- Spending dashboard (item 4): card rows now have compact up/down icon buttons, title + one-line status, right visibility switch + overflow menu (Full-screen, Cycle, Reset) with tonal surfaces; added `DashboardConfig.resetKey`.
- Currency chooser (item 5): capped grid height 340dp, compact cards/circles, single-line ellipsis names, rounded tonal search field, pinned footer.
- Category caps (item 6): consolidated auto-assign/help into collapsible info chip, grouped composer into one tonal card, added one-line swipe cue, tabular figures for spent/cap amounts.
- Search history (item 7): atomic loading->populated|empty state via HistoryRowsState to prevent skeleton flash; read-only search empty state replaced NoSpends with icon/message and category quick-search chips.
- Budget forecast (item 8): verified existing forecast row with projected spend vs budget and On track / Over pace indicator (already landed in 4b2684f3).
- Nested sheet layering (item 9): only topmost sheet wrapper paints (alpha 0 for stacked parent wrappers, kept composed), preventing parent headers/strips peeking around child sheets during Settings -> Budget -> Leftover days budget navigation.
- Verification: Fresh compile PASS job 20270102-072906-14a65942 (:app:compileDebugKotlin, exit 0) after fixing Keyboard.kt maxWidth scope error from FAIL job 20270102-072436-bf9bb868. Runtime device/theme screenshot check still recommended; all new colors use existing MaterialTheme tokens so dark/brown OLED and light sage/cream palettes are untouched.
