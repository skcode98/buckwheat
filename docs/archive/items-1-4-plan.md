# Items 1–4 plan (tracked)

Status key: `[ ]` todo · `[~]` in progress · `[x]` done (tested + pushed)

Baseline: HEAD `fb3727c4` (M1–M5 + roadmap done, CI green). DB version 18.
Order: 1 → 2 → 3 → 4, one at a time. Each slice: implement → tests → `compileDebugKotlin` + `assembleDebug` + targeted/full `testDebugUnitTest` → commit → push → watch GitHub CI → tick here.
Excluded: cloud backup (no accounts/server/sync).

## Cross-cutting rules

- [x] New strings only in `app/src/main/res/values/strings.xml` (Crowdin source locale, per `fb3727c4` pattern)
- [x] No new dependencies unless a slice explicitly justifies one (prefer framework/minimal parsers) — none added, all four slices
- [x] Room: one version bump per slice that needs it, `exportSchema` JSON committed (`app/schemas/.../19.json`, `20.json`), migration must fail loudly not destructively (no `fallbackToDestructiveMigration`)
- [x] Reuse existing paths: `SpendsRepository.addSpent/editSpent/removeSpent/importTransactions`, sheet registry in `home/BottomSheets.kt`, settings rows in `settings/Settings.kt`, SAF launchers (`rememberLauncherForActivityResult`)
- [x] Verify working tree clean of unrelated files before each commit; stage only slice files

---

## Item 1 — Notification auto-capture (secure, opt-in, off by default)

Goal: bank/payment notifications become *pending* captures. Nothing is written to history without an explicit user tap.

- [x] Pure parser `MoneyNotificationParser` (no Android types): `(title, text, packageName) -> ParsedCapture?`
  - Amounts: `₹1,234.00`, `$12.30`, `€…`, `£…`, `Rs. 500`, `INR 500.00`; comma + Indian grouping; exactly 2dp or whole
  - SPENT cues: debited / spent / paid / withdrawn / `-`; INCOME cues: credited / received / deposited / `+`
  - Merchant: text after at/to/for, else title; currency code captured when present
  - Reject: OTP/verification, balance-only (`bal`/`available balance` with no debit/credit cue), zero/negative, no amount, low confidence
  - Dedup key: `package|amount|merchant|minuteBucket`
- [x] DB v19: `pending_captures` table (`id, package_name, amount TEXT(BigDecimal), type, merchant, currency_code, detected_at, dedup_key UNIQUE index`)
  - Manual migration `18→19` in `DatabaseModule.MANUAL_MIGRATIONS`; entities + DAO (`PendingCaptureDao`: insert-or-ignore, Flow list, delete, clear-older-than-30d prune on insert)
- [x] `MoneyNotificationListenerService : NotificationListenerService`
  - Declared in `AndroidManifest.xml` with `BIND_NOTIFICATION_LISTENER_SERVICE` permission + `NotificationListenerService` intent-filter
  - Reads `Notification.EXTRA_TITLE/TEXT/BIG_TEXT/SUB_TEXT`; gated by DataStore setting (off → return immediately)
  - Raw notification text is parsed in memory only — never persisted or logged; only parsed amount/merchant stored
  - Posts a confirmation notification (new `money_capture` channel in `Application.createNotificationChannel`, `NotificationCompat`, `FLAG_IMMUTABLE` PendingIntent → `MainActivity`)
- [x] Setting (default off): `notificationAutoCaptureEnabled` in `SettingsRepository` + toggle + "Open system settings" (`ACTION_NOTIFICATION_LISTENER_SETTINGS`) + enabled-status check (`NotificationManagerCompat.getEnabledListenerPackages`) in notifications/settings UI; privacy disclaimer text (on-device only, raw text discarded)
- [x] Pending sheet (`PENDING_CAPTURES_SHEET` in `BottomSheets.kt`, entry row in Settings Data section with pending count badge):
  - List captures; tap = edit amount/merchant inline; Confirm → `SpendsRepository` (SPENT via `addSpent`, INCOME path verified against repo); Discard → delete row
  - Badge/count also surfaced so the confirmation notification has an obvious destination
- [x] Tests: parser formats (₹/$/Rs, indian grouping), spend vs income cues, reject OTP + balance-only, dedup key stability
- [x] Verify: compile + assemble + targeted tests green; commit + push; CI green

Acceptance: with toggle OFF, listener ignores everything. With ON + system permission granted, a payment notification creates exactly one pending row and a confirmation notification; confirming writes exactly one transaction; discarding writes none.

## Item 2 — Multi-account support

Goal: cash/bank/card/wallet accounts with balances; every transaction optionally belongs to one. Legacy rows map to the default account.

- [x] DB v20: `accounts` table (`id, name, type(CASH/BANK/CARD/WALLET/OTHER), currency_code, initial_balance TEXT, archived INTEGER, created_at`)
  - Manual migration `19→20`: create table + seed one default "Cash" account; `ALTER transactions ADD account_id INTEGER` (nullable) + index; same column on `archived_transactions`
  - `Transaction.accountId: Long? = null` (`@ColumnInfo(name="account_id")`)
- [x] `AccountDao` (Flow all non-archived, insert/update/archive) + providers in `AppModule`
- [x] `SpendsRepository`: accounts Flow; balances via pure calculator (opening + INCOME − SPENT per account, `SET_DAILY_BUDGET` ignored, null account ⇒ default account); create/rename/update/archive (archive only — never hard-delete an account that has transactions)
- [x] Editor: `EditorViewModel.currentAccountId` (set in `startEditingSpent`, cleared in `startCreatingSpent/resetEditingSpent`); account chip selector row in `Editor.kt` under `CategorySelector` (visible when ≥1 account exists, default preselected); all 4 commit sites in `Keyboard.kt` pass `accountId` (apply-add, apply-edit copy, voice-add, voice-edit copy)
- [x] History: `DayCard`/`TimelineRowContent` shows account name chip when `accountId` set and accounts loaded
- [x] Accounts sheet (`ACCOUNTS_SHEET`, Settings entry): list with balances, add/edit (name, type, currency, initial balance), archive with confirm
- [x] Backup compatibility: check `BackupRepository` JSON — add accounts + `accountId` as optional fields if straightforward, else document exclusion in code comment
- [x] Pending-capture confirm + statement import (Item 3) default to default account (pending confirm writes null accountId, which resolves to the default account; Item 3 import defaults its picker to it)
- [x] Tests: balance calculator (income/spent/null→default/budget-ignored/archive keeps history), account dao CRUD round-trip if harness allows
- [x] Verify: compile + assemble + targeted tests green; commit `19.json`+`20.json` schemas; push; CI green

Acceptance: existing installs migrate with one Cash account and all history intact; balances sum to previous totals; new spends can be assigned per account in editor.

## Item 3 — Statement import (CSV/XLSX) + PDF/Excel reports

Goal: import real bank statements (not just Buckwheat's own CSV) and export period reports as PDF/XLSX. Builds on Item 2 account choice.

- [x] Pure `StatementParser`: header-mapping CSV (case-insensitive: date, description/narration/particulars, debit, credit, amount, balance, currency)
  - Debit → SPENT, credit → INCOME, signed amount fallback; dates: `dd/MM/yyyy`, `dd-MM-yyyy`, `yyyy-MM-dd`, `dd MMM yyyy`, with optional time (own signed-amount parser: `parseAmountToBigDecimal` strips signs; accounting `(x)`, Dr/Cr suffixes and decimal commas handled)
  - Skip balance-only/zero rows; amounts > 0 after sign routing
- [x] Minimal XLSX reader (no new dep): `java.util.zip.ZipInputStream` + DOM over `xl/sharedStrings.xml` + first sheet (DOM instead of XML pull parser so it runs identically on JVM unit tests); shared/inline strings + numeric cells; same header mapping as CSV; Excel serial dates converted in `StatementParser`
- [x] Import flow: SAF `OpenDocument` (csv + xlsx mimes) → parse → preview sheet (rows, parsed/skipped counts, account picker defaulting to default account, type per row) → confirm → `SpendsRepository.importTransactions` (existing exact + day-level dedupe, out-of-period archiving, merchant learning reused unchanged)
- [x] Entry: Settings → Data section "Import bank statement" row alongside existing Import CSV (`rememberImportCSV` left untouched)
- [x] PDF report generator (minimal pure-Kotlin PDF writer instead of `PdfDocument` — identical on every API level and JVM-testable): period title/dates, totals, per-category totals, transaction lines (date, comment, amount, account), multi-page; writes to SAF `CreateDocument("application/pdf")` output stream
- [x] XLSX report writer (minimal zip/XML: content-types, rels, workbook, one sheet, inline strings + numbers): same data model as PDF; SAF `CreateDocument` spreadsheet mime
- [x] Entry points: past-period detail actions "Export PDF" / "Export Excel" in `PeriodDetailSheet` (above Delete; `rememberExportCSV` patterns reused for SAF + filename)
- [x] Tests: CSV header mapping variants, debit/credit routing, date formats, XLSX read (fixture built in-test as zip bytes), XLSX write→read round-trip, PDF output starts with `%PDF` (15 tests in `statementimport`)
- [x] Verify: compile + assemble + targeted tests green; commit + push; CI green

Acceptance: a typical bank CSV/XLSX imports with correct spend/income split and no duplicates on re-import; period PDF/XLSX open in external viewers with correct totals.

## Item 4 — Bulk actions in History

Goal: multi-select spends in History and delete / re-categorize them in one operation. Single-item swipe/long-press behaviours unchanged outside selection mode.

- [x] Pure selection helper (`BulkSelection`): toggle, select-all-visible, prune ids that disappeared, count/total
- [x] `History` state: selection mode + `Set<Int>` selected uids (current-period transactions only; archived/readOnly rows excluded)
- [x] `DayCard` + `SpentItemActions`: thread `selectionMode/isSelected/onToggleSelect`; long-press enters selection mode (tap toggles while selecting); swipe actions disabled while selecting (plain `TimelineRowContent` + selection indicator)
- [x] Selection bar in `History`: count + selected total, Select all visible, Cancel, Delete (confirm dialog), Set category (existing category list)
- [x] Repo bulk ops in `SpendsViewModel`/`SpendsRepository`: bulk delete via sequential `removeSpent` (counters stay correct), bulk category via `TransactionDao.updateCategory` loop (+ cap-tracker resync/check per item, mirroring `editSpent`); bulk undo restores deleted batch via `addSpent` (extend single-item `lastRemovedTransaction` pattern to a batch)
- [x] Tests: selection helper logic; repository bulk delete/category against existing test harness (counters + category persisted)
- [x] Verify: compile + assemble + targeted tests green; commit + push; CI green

Acceptance: long-press → select N → bulk delete removes exactly those with correct budget counters and working undo; bulk category updates all selected rows; exiting selection mode restores normal swipe/edit behaviour.

---

## Final

- [x] Full `testDebugUnitTest` green locally (10m01s, BUILD SUCCESSFUL on `e4b1798c`)
- [x] Push all slices; GitHub Actions (Build APK + Tests) green on final HEAD
- [x] Update this file with commit SHAs per slice

| Slice | Commit | CI (Build APK / Tests) |
|---|---|---|
| 1. Notification auto-capture | `538340c9` | 47734601195 ✓ / 47734601291 ✓ |
| 2. Multi-account | `ed57a480` | 47736280970 ✓ / 47736280972 ✓ |
| 3. Statement import + PDF/Excel | `a58a2502` | 47738079631 ✓ / 47738079605 ✓ |
| 4. Bulk History actions | `e4b1798c` | 47739806730 ✓ / 47739806716 ✓ |
| Docs close-out (this change) | (next commit) | — |
