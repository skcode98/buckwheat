# Emulator test report — 2026-12-07

Scope: everything implemented "last day": M1–M5 + roadmap (`4457d323`..`fb3727c4`), Items 1–4 (`538340c9`..`e4b1798c`), close-out `123cb530`.
Device: AVD `buckwheat_test` (pixel_6, API 36 google_apis_playstore x86_64, headless, 4 GB/4 cores after restart), clock 2026-12-07 IST. APK: debug `app-debug.apk` of HEAD `123cb530`, fresh data, budget ₹50,000 Dec 7–31 set in-test.
Method: MCP android-emulator tools + adb (`uiautomator dump`, DB pulls via run-as). Automation artifacts (adb `input text` char drops, `%`→`%25`, tap races vs snackbar timeouts) were cross-checked against DB/logcat before logging as app issues.

## Results

### Core regression — PASS
- Cold launch → onboarding → Set up a budget (₹50,000, range Dec 7–31 via date picker, ₹2,000/day) → home renders.
- Add spend ₹250 via editor keyboard: History row + day total correct; "For today" ₹1,750.
- Tap row opens edit (amount/comment/category prefilled); edit ₹450→₹460 persisted (DB uid).
- Swipe-delete spend → row removed + snackbar "Expenditure returned to budget" with Undo (undo tap raced timeout/FAB — see Issue 2; delete itself verified in DB).

### M1 Local AI settings — PASS (UI level)
- Sheet opens; emulator shows correct unsupported-device warning (needs 6 GB RAM; AVD has 4 GB).
- Qwen3.5 0.8B (464 MB, Apache-2.0) + Gemma 3 1B (557 MB) listed "Not downloaded"; backend Auto/CPU/GPU; Wi-Fi-only, Larger-context (4096) and Weekly-insights toggles present; storage "0 B".
- Enable toggle persists (`localAiEnabled` in DataStore, switch checked after reopen).
- Model download NOT exercised (464 MB + unsupported device) — BLOCKED by design gate.

### M2/M3 Chat + data tools — PASS with issues (see Issues 3, 4, 5)
- FAB opens chat; templated answers without any model work and persist to Room (`agent_messages` with tool traces verified in DB):
  - "How much did I spend today" → 250.00 INR, 1 transaction ✓
  - Chart question → answer + Chart button ✓
  - What-if "-20%" → saves 50.00/mo, savings 49750→49800 ✓ (math correct)
  - Budget question → **wrong spent 0.00** (Issue 5)
- Listen (TTS) button: tap = no crash, no visible effect on headless emulator (audio unverifiable).
- Voice input: BLOCKED on emulator — recognizer starts (`NetworkSpeechRecognizer`/`SodaSpeechRecognizer`) then `Failed to get language pack … error 13` + system freeze dialog; app itself survived. Needs real-device retest.
- Write-action: `add 500 groceries` → confirm card with editable amount/comment/date ✓ renders; **confirm buttons unreachable off-screen (Issue 4)**. `Add spend 500 …` phrasing does not match router regex (needs `add <amount> …`) → falls back to budget Q&A (also trips Issue 5).

### M4 Charts — PASS
- Chart sheet: Bar/Line/Pie/Table chips, "Daily spending" single-point line renders; Table shows 250.
- Export PNG → Android share sheet with image ✓.
- Year-in-review tab: 2026 monthly bar chart, Dec=710 matches current-period spends ✓.

### M5 Predictions/analytics + roadmap — PARTIAL
- Insights card in chat renders real insights (unusual spend, weekly summary vs pace) ✓.
- Budget answer's forecast fields absent on day 1 (elapsed=0 → null) — not exercised end-to-end (unit-tested).

### Item 1 Notification auto-capture — PASS
- Toggle defaults OFF; ON persists + POST_NOTIFICATIONS prompt works; status text flips to "Notification access granted" after `cmd notification allow_listener`.
- Simulated bank notification (`Rs. 499.00 debited at Coffee Shop`) → pending capture row (SPENT 499 INR) + `money_capture` notification posted (id 210 in dumpsys).
- Pending sheet: edit amount 499→450, "Add to history" → transaction created (450, Coffee Shop), row consumed. Discard path verified similarly (750 Metro Card discarded, no tx).
- OTP-style notification correctly creates **no** capture.
- Note: initial adb `settings put secure enabled_notification_listeners` did not stick (system reverted); proper grant is via Settings UI/`allow_listener` — test-harness issue, not app.

### Item 2 Multi-account — PASS with issue (Issue 7)
- Accounts sheet: create Test Bank (BANK, INR, initial 10000) → listed with balance.
- Editor account chip renders ("Test Bank"); spend commits resolve null→default account.
- Balance displayed 59750 INR — explained by Issue 7 (no seeded Cash on fresh install; first account inherits ₹50,000 budget INCOME − ₹250 spend).
- Second-account assignment + archive dialog NOT exercised (typing-heavy flow; archive logic covered by unit tests).

### Item 3 Statement import + reports — PARTIAL (Issue 6, 8)
- XLSX import ✓ e2e: SAF pick → preview (2 rows, debit −799 SPENT / credit +125.50 INCOME) → Import → archived into Dec month bucket with `account_id=1`, category auto-assigned (Shopping); re-import dedupes (archived stays 2 rows).
- CSV import ✗ BLOCKED by Issue 6 (picker greys out `text/comma-separated-values` files). Parser itself unit-tested (9 tests).
- PDF export ✓: `Spends (from 01-12 to 31-12-2026).pdf` (1312 B, `%PDF-1.4`, totals/category/account lines correct for spends).
- Excel export ✓: valid .xlsx zip (standard 5 parts), totals present — but **income transactions omitted in both reports (Issue 8)**.

### Item 4 Bulk History actions — PARTIAL (Issue 1)
- Long-press (proper hold) enters selection mode: checkbox, highlight, bar "1 selected · ₹250" ✓.
- Bar buttons (Select all/Category/Delete/X) are **under the status bar and untappable** — bulk category/delete could not be invoked (Issue 1). Selection state + toggle logic verified visually; bulk ops logic unit/Robolectric tested previously.

## Issues to fix (priority order)

1. **Bulk selection bar hidden under status bar** — History panel dragged to top renders bar at y≈49–99 px, overlapped by clock/icons; taps fall through to notification shade. Bulk delete/category unreachable. Fix: `statusBarsPadding()` (or WindowInsets top) on the selection bar / history container when fully expanded.
2. **Chat FAB drawn above bottom sheets** — FAB stays interactive over open sheets, covering Send button (chat), Export PNG button edge, and bottom-right switches (auto-capture switch center covered; only a sliver tappable). Fix: hide FAB while any sheet is open, or render sheets above FAB layer.
3. **No IME padding in sheets** — Chat input+Send and Accounts form fields below Name sit behind Gboard when keyboard opens (must dismiss IME with BACK to reach controls). Fix: `Modifier.imePadding()` on chat input row and AccountsSheet form (audit other sheets with text fields: pending captures, statement import).
4. **Write-action confirm card buttons off-screen** — `PendingDraftCard` (amount/comment/date/category + Add/Cancel) exceeds sheet height; buttons below fold, input row clipped at screen bottom; list scroll doesn't reveal them (card pinned after `LazyColumn`). "tap Add to confirm" is impossible → write-actions unusable. Fix: put card inside the LazyColumn as last item, make card column scrollable, or shrink list `heightIn(max)` when draft present.
5. **Chat budget answers report spent=0 on same day** — `AgentTools.budgetStatusFacts` uses `SpendsRepository.getSpent()` (DataStore `spent` counter), which excludes today's spends until day-rollover merges `spentFromDailyBudget` (observed: "spent 0.00 INR (0% of budget)" with ₹250 spent today). Fix: spent = getSpent() + getSpentFromDailyBudget(), or compute from transactions for the period (also affects forecast facts).
6. **CSV statement import unselectable in picker** — launch filter lacks `text/comma-separated-values` (the MIME stock Android reports for .csv; verified via MediaStore); CSV tiles are greyed out in SAF picker. XLSX works. Fix: add `text/comma-separated-values` to `OpenDocument` mime array in `rememberImportStatement.kt`.
7. **No default account on fresh installs** — v20 seed ("Cash") only runs in the 19→20 upgrade migration; fresh DBs created at v20 start with empty `accounts`. First user-created account becomes default and inherits all null-account history (observed balance 59,750 vs entered 10,000). Fix: seed default account on DB create (Room callback) or ensure-default in repository before first use.
8. **Period reports omit INCOME** — PDF/XLSX exports from PeriodDetail show Total income 0 and drop income rows (archived Interest Credited 125.50 missing), though builders support signed rows; caller passes SPENT-only spends. Fix: pass all archived transactions (all types) to `buildPeriodReportData`.
9. Minor: chat header "AI assistant" wraps mid-word ("assist/ant") in the Row with Chats/Year/New chat chips — constrain width / single-line ellipsis.
10. Minor: template grammar "across 1 transactions" (no singular handling).
11. Verify intent: unusual-spend insight "daily average of 8.33" for a ₹250 single-day spend (=250/30-day window) — confirm intended window semantics.

## Environment-only noise (not app bugs)
- Emulator SystemUI/inputmethod ANR dialogs under load (2.5 GB default → 4 GB after restart; slow swiftshader + snapshot).
- `uiautomator dump` intermittent timeouts (their own FATAL traces in logcat); adb `input text` char drops / `%`→`%25` artifacts — all cross-checked vs DB before logging.
- Speech: Soda language pack missing on this image (error 13).
- No `FATAL EXCEPTION` for `com.danilkinkin.buckwheat` in logcat during the whole pass.

## Fixes verification — 2026-12-07 (same emulator, snapshot boot)

All 8 issues fixed, each re-verified on emulator with the new APK (fresh data where needed):

| # | Fix | Commit | Verified |
|---|---|---|---|
| 1 | Bulk bar `statusBarsPadding()` | `7bebc9ff` | Bar at y≈202 (was 74); Delete tap opens confirm dialog; bulk delete removes row (DB-confirmed) |
| 2 | Hide FAB while sheet open | `cef06451` | Screenshot: no FAB over Settings sheet |
| 3 | `imePadding()` (chat/accounts/pending) + weighted chat list | `295a18bc`, `ca74450f` | Screenshots: input+Send fully above Gboard, incl. long conversation |
| 4 | Confirm card inside LazyColumn + auto-scroll | `295a18bc` | Card + Add/Cancel reachable; Add writes tx (500 groceries, DB uid 4) + Undo row |
| 5 | Budget spent = spent + spentFromDailyBudget | `2d39c3b4` | Chat budget answer: "spent 250.00 INR" (was 0.00); forecast line correct |
| 6 | Add `text/comma-separated-values` MIME | `854771a2` | CSV tile selectable → 4-row preview → import archived |
| 7 | Seed Cash on DB create (Room callback) + Robolectric test | `0e23849c` | Fresh-install DB has Cash id=1; UI default account = Cash |
| 8 | Reports use all archived tx types | `713ebe76` | PDF: Total income 50125.50, Salary/Interest rows present |

Minor fixes included: chat title single-line ellipsis (`295a18bc`), "1 transaction" singular (`2d39c3b4`).
Issue 11 (insight daily-average window) left as-is — 30-day window average appears intentional.
Targeted tests green pre-push (AccountSeedCallback, statementimport, agent.tools, accounts); full suite via CI on final HEAD.
