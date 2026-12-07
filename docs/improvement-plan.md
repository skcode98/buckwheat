# Improvement plan — all remaining fixes/features (tracked)

Baseline: `f6fc58c8` (Items 1–4 + 8 emulator fixes + UI polish A–C done, CI green).
Order: correctness pack → DB-backed features → intelligence → polish → bigger swings. Each slice: implement → compile → targeted tests (+ emulator spot-check for UI) → commit. Push + CI watch at milestones (after S2, S5, final).

## S1 Correctness pack
- [x] Central `SpendsRepository.getPeriodSpent()` (spent + spentFromDailyBudget); replace ad-hoc sums / raw `getSpent()` call sites (`AgentTools` first)
- [x] Insights daily average: active-days denominator instead of 30-day window (less twitchy unusual-spend alerts); update tests
- [x] Hide chat FAB while snackbar visible (derived currentSnackbarData) — snackbar Undo reachable
- [x] Editor: auto-store effective account (selector sets default account into `currentAccountId` on load; commits no longer rely on null→default resolution)

## S2 Account transfers (DB v21)
- [x] `transactions.to_account_id` + `archived_transactions.to_account_id` (manual migration 20→21, schema 21.json); `Transaction.toAccountId`
- [x] `AccountBalances`: TRANSFER moves from→to, excluded from spent/income totals; backup codec `toAccountId` (tolerant)
- [x] `SpendsRepository.transfer(fromId, toId, amount, date, comment)` — direct insert, no budget counters
- [x] `AccountsSheet`: Transfer action (≥2 accounts): from/to chips + amount → creates transfer; History row shows destination account

## S3 Pending capture intelligence
- [x] Parser: extract account hint (last-4 digits from `a/c XX1234` / card ending) — unit tests
- [x] `accounts.last4_digits` (same v21 migration, default ''); Accounts form field for it
- [x] `pending_captures.account_id` (v21): matched on insert (hint ↔ last4), editable in sheet
- [x] Pending sheet: account chips + category chips; confirm writes tx with account+category

## S4 Recurring auto-suggest
- [x] Pure detector: merchant-key groups, ≥3 occurrences ~monthly (median gap 27–33d), amount within ±15% of median → suggestion
- [x] `RecurringPaymentsSheet`: "Suggested recurring" section, one-tap create template; unit tests

## S5 Budget intelligence: safe-to-spend + forecast alerts
- [x] Pure `SafeToSpend` calculator: (budget − period spent − recurring due ≤7d) / days remaining, minus today's spend so far
- [x] Home surface for safe-to-spend (under "For today" pill area) + chat answer support
- [x] InsightsEngine: end-of-period projection > budget (elapsed ≥30%) → proactive insight via existing worker; tests

## S6 Polish pack
- [x] Settings search field filtering rows
- [x] History search: amount min/max filter (SearchHistorySheet)
- [x] Accessibility: custom editor keyboard icon keys get contentDescriptions; audit new-sheet icon buttons

## S7 Chat actions v2
- [x] `delete last spend` intent → delete most recent SPENT + undo row (reuse undo machinery, restore via addSpent)
- [x] Verify `add income …` confirm-card path e2e (regex already supports)
- [x] "Why is X higher?" delta intent: category vs previous period (existing compare aggregator), templated answer + tests

## S8 Encrypted backup
- [x] AES-GCM + PBKDF2 export (magic header), import prompts password when encrypted; wrong-password error path; crypto round-trip tests

## S9 PDF statement import
- [x] PdfRenderer page render → ML Kit OCR (existing dep) → line parser (date + description + amount[s]) → reuse import preview/dedupe
- [x] Pure line-parser unit tests with sample OCR text (accuracy best-effort, documented)
- [x] Emulator fix: pre-fill bitmap white (PdfRenderer DISPLAY mode doesn't clear; transparent page OCRs to 0 lines) + income-word routing for unsigned credit lines

## S10 Scheduled PDF/XLSX auto-export
- [x] Period-finish auto-export writes PDF + XLSX alongside CSV into the stored SAF folder

## S11 Baseline profiles
- [x] Add `profileinstaller`; attempt profile generation on emulator; if generator unavailable, document deferral (needs device calibration)
  - Added androidx.profileinstaller 1.4.1 (libs.versions.toml + app dep). Generation deferred: needs a `:baselineprofile` macrobenchmark module run against a physical/calibrated device (emulator startup traces here are dominated by swiftshader/snapshot noise and would produce a misleading profile). Drop a generated `baselineProfiles/*.prof` + `.txt` into `app/src/main/` later — the installer transcodes automatically, no code change needed.

## Final
- [ ] Full test suite via CI green on final HEAD
- [ ] Emulator spot-checks per UI slice (S2 transfer, S3 pending, S5 home, S6 search, S9 import)
- [ ] Record slice SHAs
