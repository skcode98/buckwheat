# Repository Borrow Analysis: pckt + Cashiro

> **Date:** 2026-12-19
> **Target app:** Buckwheat (`D:\Just-try\buckwheat`) — Android/Kotlin offline expense tracker (GPL-3.0)
> **Sources analyzed:** [pritam-ravani/pckt](https://github.com/pritam-ravani/pckt) (Flutter/Dart, GPL-3.0) and [ritesh-kanwar/Cashiro](https://github.com/ritesh-kanwar/Cashiro) (Android/Kotlin, AGPL-3.0)
> **Method:** read-only shallow clones in `%TEMP%\opencode\repo-analysis`, full source-tree inspection by two parallel deep-analysis agents; no builds, no tests, no repo modifications.
> **Contents:** this synthesis + the two complete deep-dive reports embedded at the end (Part A = pckt, Part B = Cashiro).

---

## 1. TL;DR

- **Cashiro's `parser-core` is the single most valuable structural idea:** a pure-JVM Kotlin parsing module with a `BankParser` template-method pipeline, an ordered registry of bank parsers, a shared regex catalogue, and a JUnit 5 harness. Buckwheat's `MoneyNotificationParser` / `StatementParser` live in `:app` today; extracting an Android-free parser module would make parser work testable in CI without an emulator.
- **Dedup should be hybrid:** Cashiro's stable transaction hash (sender + normalized amount + truncated body hash, **timestamp deliberately excluded**), unique index + soft-delete tombstone, and 3-minute UPI-reference window; plus pckt's explainable fuzzy scoring bands (`autoMerge 0.75` / `review 0.5`) for cross-channel duplicates (notification vs manual vs statement).
- **Adopt an evidence lifecycle, not raw-text hoarding:** pckt keeps every raw message with parse status/reason/linked txn/merge score and lets the user inspect and reparse; Cashiro persists each captured notification with `PENDING/PROCESSED/SKIPPED/FAILED` status and retries failures. Buckwheat's privacy rules (no raw notification text stored/logged) stay in force: store a redacted fingerprint/metadata by default, raw text only opt-in and encrypted.
- **Harden notification filtering with both taxonomies:** pckt's exclusion classes (OTP/future/request/failed/statement/promo/balance-only/mandate) and verb-based debit/credit with refund override; Cashiro's text extraction order (`android.text` → `title` → `subText` → `infoText` → `bigText`), package→alias allowlist, and unrecognized-message inbox.
- **Balance, rules, budgets, subscriptions:** Cashiro has the strongest balance ledger (append-only, bank-reported anchor wins, forward recalculation on backdated inserts, reversal rows on delete) and a typed rule engine with audit rows; pckt has the cleanest budget pace math (80%/100% once-per-month alerts, per-day allowance) and recurring detector (median ±20%, cadence windows).
- **AI discipline:** pckt validates every model number against the source text, caps implausible amounts, validates category names against the DB, and never lets AI lock a merchant rule. Cashiro builds grounded prompts from DB context and resets the KV cache each turn. Both map directly to `agent/` and `ai/`.
- **Licensing:** pckt is GPL-3.0 (same family as Buckwheat, but Dart → reimplement in Kotlin anyway); Cashiro is **AGPL-3.0** — do not copy its code into a GPL app, borrow ideas/architecture only.

---

## 2. Buckwheat baseline (what we already have)

Verified from the working tree on 2026-12-19:

- **License:** GNU GPL v3 (`LICENSE`).
- **Stack:** Kotlin, Jetpack Compose (Material 3), Room, Hilt + KSP, DataStore, WorkManager, Glance widgets, Coil, Commons CSV, biometric, splashscreen; JDK 17+, compile/target SDK 36, min SDK 29.
- **Modules:** `:app`, `:ocr`, `:llm` (`settings.gradle.kts`).
- **Feature packages under `app/src/main/java/com/danilkinkin/buckwheat/`:** `accounts`, `agent` (16 files), `ai` (5), `analytics` (37), `backup` (2), `base` (34), `billbreakdown` (34), `capture` (7), `data` (37), `di` (9), `editor` (26), `effects` (3), `export` (2), `history` (10), `home` (2), `keyboard` (6), `notifications` (23), `onboarding` (2), `overlay` (7), `patterns` (6), `recalcBudget` (5), `screenshotimport` (4), `settings` (55), `statementimport` (8), `ui` (7), `util` (17), `wallet` (16), `widget` (21).
- **Directly relevant existing pieces:**
  - Notification capture: `capture/MoneyNotificationListenerService.kt`, `MoneyNotificationParser.kt`, `CaptureSourcePolicy.kt`, `CaptureIngestor.kt`, `PendingCapturesSheet.kt`.
  - Statement import: `statementimport/StatementParser.kt`, `PeriodPdfReport.kt`, `XlsxReader.kt`, `XlsxWriter.kt`.
  - Rules/patterns: `patterns/PatternEngine.kt`, `PatternData.kt`, `PatternsSheet.kt`.
  - Recurring payments: `RecurringDao.kt`, `RecurringTemplate.kt`, `RecurringDueDedup.kt`, `RecurringSuggestions.kt`, alert scheduler/receiver.
  - Backup/export: `backup/BackupCrypto.kt`, `BackupData.kt`, `export/PeriodCsv.kt`, `MediaStoreDownloadsWriter.kt`.
  - Accounts/balances: `accounts/AccountBalances.kt`.
  - AI/agent: `agent/` (16 files), `ai/` (5 files).
  - Custom keyboard: `keyboard/` (6 files).
- **Working tree note:** other-session changes were present (4 modified files, several untracked paths) and were left untouched; they do not affect this analysis.

---

## 3. License guardrails

| Repo | License | Copy code into Buckwheat? | What to borrow |
|---|---|---|---|
| **pckt** | GPL-3.0 | Same license family, but it is Flutter/Dart — direct reuse is impossible. Porting GPL logic to Kotlin keeps GPL obligations; attribution required. | Parser rule design, dedup rubric, data-model and UX ideas; reimplement and keep provenance notes. |
| **Cashiro** | **AGPL-3.0** | **No** (unless the whole app were relicensed AGPL, including its network-use clause). | Architecture, algorithms, data-model shapes, parser-format checklist, test standards as ideas. Never copy source. |
| **Buckwheat** | GPL-3.0 | — | Our own code stays GPL-3.0. |

Practical rule for both: **write our own Kotlin, cite the inspiration, never paste code or assets.**

---

## 4. Cross-repo borrow matrix (mapped to Buckwheat)

Priority: **P0** = next slice, **P1** = high value soon, **P2** = later, **P3** = polish.

| # | Theme | pckt contribution | Cashiro contribution | Buckwheat target | Priority |
|---|---|---|---|---|---|
| 1 | Parser module architecture + JVM tests | Dart parser files with per-bank tests and regression fixtures | `parser-core/`: pure-JVM module, `BankParser` template method, ordered 128-bank factory, shared `CompiledPatterns`, JUnit 5 `ParserTestUtils.runTestSuite` | `capture/` + `statementimport/`; extract an Android-free parser module alongside `:ocr`/`:llm` | **P0** |
| 2 | Dedup | Explainable scoring rubric: ref equal/different, last-4, time ladder, merchant-token overlap, cross-source bonus, same-source penalty; bands 0.75/0.5 | Stable hash from sender + normalized amount + truncated body hash (no timestamp), unique index, soft-delete tombstone; 3-min UPI-reference window with "keep the better copy" | `capture/CaptureIngestor.kt` and its `dedup_key`; add hash/tombstone/window + fuzzy review | **P0** |
| 3 | Evidence lifecycle | `RawMessages` ledger: status, reason, linked txn, merge score, inspect UI, reparse after upgrades | `BankNotificationEntity` statuses `PENDING/PROCESSED/SKIPPED/FAILED` + retry worker + unrecognized-message inbox | `PendingCapturesSheet` / `capture/`; privacy-adapted: redacted fingerprint by default, raw text only opt-in encrypted | **P0** |
| 4 | Notification filtering/extraction | Exclusion taxonomy (OTP/future/request/failed/statement/promo/balance-only/mandate), verb-based direction with refund override, 28-char balance look-back, reference order, VPA/merchant cleanup, confidence → review | `SmsFilter` pre-scan; extraction order `android.text` → `title` → `subText` → `infoText` → `bigText`; package→alias allowlist; DLT sender conventions | `MoneyNotificationListenerService`, `MoneyNotificationParser`, `CaptureSourcePolicy` | **P0** |
| 5 | Balance ledger | Money discipline (minor units + ISO, foreign excluded until converted) | Append-only per-account entries; bank-reported balance is authoritative anchor; forward recalculation on backdated insert; reversal rows on delete/undo; credit-limit/available-credit model | `accounts/AccountBalances.kt` + wallet accounts | **P1** |
| 6 | Rules automation | Merchant rules with `categoryLocked`; user edits beat AI | Typed condition/action rule engine (JSON in Room), priority, `BLOCK`, audit rows, rule templates | `patterns/PatternEngine.kt` | **P1** |
| 7 | Category learning | Learned merchant rule on edit + backfill unlocked rows + rename-all keeps seed names | `MerchantMappingEntity` + ordered include/exclude keyword rules with word-boundary matching | `editor/` category learning | **P1** |
| 8 | Budgets | Monthly overall/category budgets, 80%/100% once-per-month alerts recorded before send, per-day allowance, prune old months, pause on currency switch | Budget scoping by period (daily/weekly/monthly/yearly/custom), track (expense/savings), type, account filter, per-category limits, `recommendedDailySpending` | `recalcBudget/` + budget/goal screens | **P1** |
| 9 | Recurring / subscriptions | Recurring detector: merchant grouping, median amount ±20%, weekly/monthly/quarterly cadence windows, ≥60% gap fit, stale cutoff, normalized monthly cost, overdue flag | Mandate/subscription pipeline via common `MandateInfo`, per-bank mandate parsing, identity by mandate number else merchant+amount, ±5% tolerance, reactivate only when next date moves forward | `RecurringDao`/`RecurringTemplate`/`RecurringSuggestions` | **P1** |
|10| Money & multi-currency | Integer minor units + ISO code, per-currency decimals, home currency for totals, never guess conversions, Indian lakh/crore grouping | Net worth = assets − liabilities; available credit = limit − outstanding; per-account currency conversion for display | `wallet/`, `accounts/`, editor amount fields | **P1** |
|11| AI grounding | Validate every model number literally appears in source; implausible cap; category/direction validation; AI never locks rules; pending on provider error; idempotent batches | Grounded prompt assembled from DB context, "answer only from data, never invent numbers", KV-cache reset per turn, GPU→CPU fallback | `agent/`, `ai/` | **P1** |
|12| AI tooling | Confirm-before-write agent tools; tool-result budgeting for small contexts (`*_formatted` twins, cap rows, never drop totals) | Reset-per-turn conversation strategy | `agent/` tool layer | **P2** |
|13| Keyboard / amount input | Regroup-as-you-type formatter, currency digit limits, single decimal point, leading-zero strip, selection at end | Expression-capable keypad (`+ - * / % ()`), live result line, spring-animated amount counter with dynamic font size | `keyboard/` | **P2** |
|14| Backup / restore | Raw table dump with format/schema version, validate-not-newer, required tables/rows, summary dialog, single-transaction replace with deferred FKs, old backups still restore | ZIP+JSON backup with SHA-256 checksum, FULL/MASKED/ANONYMOUS privacy modes, REPLACE/MERGE/SELECTIVE restore, foreign-key ID remapping | `backup/BackupCrypto.kt`, `BackupData.kt`, `export/` | **P2** |
|15| Security failure handling | SQLCipher + keystore key, verify key persisted, safe plaintext→encrypted migration with rollback, never delete unreadable DB (rename aside), disable cloud backup, `FLAG_SECURE`, re-lock policy | (See report; app-level security practices) | `data/`, `di/`, `MainActivity` | **P2** |
|16| Review UX | Needs-review banner/badge/filter, explainable merge panel with "Keep both"/"Merge", source-evidence cards, inspect log with status chips and reason pills | Unrecognized-message inbox, soft delete + undo snackbar, sample data purge, settings inventory | `history/`, `home/`, `settings/`, `PendingCapturesSheet` | **P2** |
|17| Design system | Validated categorical palette, semantic income/expense aliases, tabular figures, gradient empty states, dashboard composition | `docs/design.md` inventory, transaction-row design, shared-element transitions, home-widget reorder/hide | `ui/`, `base/`, `analytics/` | **P3** |
|18| Test corpus & standards | Masked real messages, one test per bank template, explicit ignored group, regression file per mis-parse, in-memory DB pipeline tests, fake LLM assertions, backup rejection asserts no mutation | `docs/parser-test-standards.md`, factory smoke suite, 130+ format checklist in `docs/BANK_SUPPORT.md` | `app/src/test/` and a future parser module | **P0/P1** |

---

## 5. Top 10 prioritized actions

1. **Create a pure-JVM parser module** (mirroring `:ocr`/`:llm`) with a `BankParser`-style template method, `ParsedTransaction` model, ordered source registry, shared pattern catalogue, and a JUnit 5 corpus harness. Move/adapt `MoneyNotificationParser` and statement parsing behind it. This unlocks fast CI parser tests without an emulator. *(Cashiro #1)*
2. **Redesign dedup around a stable key + tombstones + fuzzy review.** Hash sender + normalized amount + truncated body hash, excluding timestamp; unique index; soft-delete tombstones; 3-minute UPI-reference window that keeps the copy with bank-reported balance; pckt-style scoring for ambiguous cross-channel matches with user-visible merge/keep-both. *(Cashiro #2/#3, pckt #3)*
3. **Add a privacy-safe evidence lifecycle.** Persist redacted metadata + fingerprint per captured notification with `PENDING/PROCESSED/SKIPPED/FAILED`, retry failures, expose an inspect/reparse screen and an unrecognized-message inbox. Raw text only as an explicit opt-in encrypted field with retention policy. *(pckt #1, Cashiro #7/#12)*
4. **Harden the capture filter/extractor.** Port the exclusion taxonomy, refund override, reference/VPA extraction order, merchant cleanup, balance-context look-back, text extraction order, and allowlist behavior; add confidence-based review routing. *(pckt #2, Cashiro #5/#12/#15)*
5. **Upgrade balances to an append-only ledger with anchors and forward recalculation** for multi-account: explicit bank balance wins, otherwise derive; cascade on backdated inserts; reversal rows on delete/undo; credit-card limit/available-credit math. *(Cashiro #4/#20)*
6. **Unify merchant/category learning:** `MerchantRule(pattern → category, lockedByUser)` backfilling unlocked rows; ordered include/exclude keyword rules with word-boundary matching; AI may suggest but never lock. *(pckt #4, Cashiro #8)*
7. **Extend the rule engine to typed conditions/actions with priority, BLOCK, and audit rows** so automation is explainable and undoable. *(Cashiro #6/#22)*
8. **Extend budgets:** period/track/type/account scoping, per-category limits, recommended daily spend, 80%/100% alerts recorded before sending, month pruning, currency-switch pause. *(pckt #9, Cashiro #9)*
9. **Merge recurring detection and mandates:** median ±20% cadence detector for subscriptions + mandate-number identity and forward-date reactivation from notification text, with ±5% amount tolerance. *(pckt #10, Cashiro #10)*
10. **Harden AI helpers:** source-literal number validation, implausible caps, category/direction checks, confirm-before-write tools, tool-result budgeting, per-turn KV reset. *(pckt #6/#7/#8, Cashiro #19)*

Runner-ups: amount-keyboard formatter/math evaluator (#13), backup validation/checksum/privacy modes/ID remap (#14), security failure handling (#15), review UX (#16), parser corpus expansion (#18).

---

## 6. What NOT to borrow

- **SMS permissions / SMS inbox scanning** (both repos). Buckwheat is notification-only by product rule; keep it that way.
- **Storing raw SMS/notification text by default** (Cashiro stores `smsBody`; pckt stores raw messages). Buckwheat's privacy rules prohibit raw text storage/logging; adapt to redacted fingerprints + opt-in encrypted retention.
- **Flutter/Riverpod/drift/go_router stack specifics** (pckt) and **the sprawling 100k-line app module / 1133-line database class with ad-hoc manual migrations** (Cashiro).
- **Branding, assets, screenshots** from either repo.
- **Any AGPL-3.0 code from Cashiro** in a GPL-3.0 app.

---

## 7. Caveats

- Findings come from read-only source inspection of shallow clones; no code was executed and no builds were run.
- File paths, class names and regexes quoted in the embedded reports were taken from the repos at clone time (2026-12-19); re-verify before implementing.
- Buckwheat already has implementations for most themes above; treat the matrix as gap-assessment input, not a greenfield plan.

---
---

# Pckt (pritam-ravani) — Deep Repository Analysis

**Repo:** `C:\Users\suraj\AppData\Local\Temp\opencode\repo-analysis\pckt`
**Analyzed:** read-only, no builds/tests run.
**Snapshot facts:** Flutter/Dart app, package name `pckt`, version `1.0.1+3` (`pubspec.yaml`), branch `main`, latest commit `38984f7 README: badges, download button, screenshots; developer docs move to ARCHITECTURE.md`. 93 hand-written Dart files under `lib/` (~15,842 lines excluding generated code) plus a generated `lib/data/db/database.g.dart` (~5,882 lines, drift codegen). Android + iOS shells; the product is Android 11+ per the README. License **GPL-3.0**.

---

## 1. Project overview

### What it does
Pckt is a free, open-source personal finance tracker that "fills itself in": it reads bank/card/UPI alert **SMS and email** already on the phone, turns them into transactions, merges duplicate reports of the same payment, categorises them, and offers budgets, recurring detection, insights and an optional AI assistant. Everything stays in an encrypted on-device database; no server, no account. Built India-first (Indian bank SMS templates, UPI references and VPAs, NACH/IMPS/NEFT/RTGS, lakh/crore grouping) but works with 30+ currencies.

### Feature list (from `README.md` + code)
- Automatic import from SMS inbox (history + real-time alerts) and email (IMAP app passwords, optional Gmail OAuth with `gmail.readonly`).
- Share-sheet / deep-link ingestion (`pckt://ingest?text=…&sender=…`) for any text, including an iOS Shortcuts path.
- Rule-based SMS/email parser with LLM fallback for unreadable messages.
- Scoring dedup engine merging SMS + email + merchant receipts, with explainable and reversible merges; self-transfer detection.
- Learned merchant→category rules; AI categorisation; user edits always win (`categoryLocked`).
- Dashboard, activity feed with search/filters, insights charts, budgets (overall + per category), recurring payment detection.
- Multi-currency: home currency, per-transaction and per-account currency, converted amount stored only when stated/entered (never guessed).
- Accounts auto-created from account last-4 seen in messages; categories fully user-manageable.
- Optional AI: bring your own OpenAI-compatible / Anthropic / Gemini key, or on-device Gemma/Qwen via LiteRT-LM.
- SQLCipher-encrypted DB, optional biometric app lock, FLAG_SECURE "hide in recents", CSV export, full JSON backup/restore.
- "Inspect" log of every raw message and why it was parsed/merged/ignored.

### Target platforms / maturity
- Android 11+ is the real target (README badge; `minSdk 30` for on-device AI). iOS exists but is described as untested; iOS can only feed data via Shortcuts because iOS blocks SMS access.
- Maturity: shipped v1.0.1, roadmap phases 1–5 all checked in README, plus v1.0.1 multi-currency. Single-developer, clean single-branch repo. Not a toy: schema migrations, encrypted DB migration, backup/restore, LLM provider abstraction and an on-device runtime scheduler are all implemented.

### Star-worthy ideas
1. **Raw-message evidence ledger**: every SMS/email is stored forever with a parse status and a link to the transaction it produced or merged into. Merges are explainable and re-parsable after parser upgrades.
2. **Amount-anchored LLM grounding**: the model may only report an amount that literally appears in the message text.
3. **Dedup as an explicit scoring rubric** with auto-merge / possible-duplicate / no-match bands.
4. **Learned merchant rules that never override the user** (`categoryLocked`).
5. **Currency discipline**: integer minor units + ISO code on every row; foreign amounts excluded from totals rather than guessed.
6. **Parser versioning**: bump a constant, next sync re-parses all existing messages non-destructively.

---

## 2. Architecture

### Stack
- **Flutter/Dart** (SDK `^3.13.5`), Material 3.
- **State management:** `flutter_riverpod` 3 (`Notifier`, `NotifierProvider`, `StreamProvider`, `Provider`, `FutureProvider`, `.family`). No bloc, no get_it.
- **Navigation:** `go_router` with `StatefulShellRoute.indexedStack` for 5 persistent tabs (`lib/app.dart`), plus pushed routes for detail screens.
- **Persistence:** `drift` over SQLite, compiled as **SQLCipher** (`hooks: user_defines: sqlite3: source: sqlcipher` in `pubspec.yaml`).
- **Charts:** `fl_chart`. Icons: `phosphor_flutter`. Fonts: `google_fonts`.
- **LLM transports:** hand-written `http` clients for OpenAI-compatible, Anthropic and Gemini; on-device via `flutter_edge_ai` + `flutter_edge_ai_litertlm`.

### Layering / folder conventions (`ARCHITECTURE.md`, verified in tree)
```
lib/
  ingestion/     source-agnostic pipeline: RawInput → parse → dedup → categorise → store
    parser/      sms_parser, email_parser, senders, email_senders, currency_text, text_utils, parsed_txn
    dedup/       dedup_engine.dart
    sms/         sms_source.dart (MethodChannel pckt/sms)
    email/       imap_source, gmail_api_source, email_text, email_sync, email_source
    share/       share_intake.dart (share sheet + pckt:// links)
  data/
    db/          drift schema (tables.dart, database.dart, database.g.dart), db_encryption.dart
    backup/      data_export.dart (CSV + JSON backup/restore)
    seed/        default_categories.dart
  llm/           llm_client (vendor-neutral types), llm_config, llm_providers (jobs),
                 fallback_parser, ai_categorizer, llm_json, providers/*, on_device/*, agent/*
  features/      dashboard, activity, insights, budgets, recurring, assistant, settings,
                 onboarding, lock, shell
  core/          currency, format, notifications, secrets, security/app_lock, theme/*
  ui/            shared widgets (AppCard, TransactionTile, EmptyState, InfoPill), amount_field,
                 currency_picker, brand_mark
```

### Dependency injection
Riverpod providers in `lib/providers.dart` act as the DI container: `prefsProvider` (overridden with a real instance in `main.dart`), `databaseProvider`, `ingestionProvider`, `smsSourceProvider`, `secretStoreProvider`, plus settings notifiers (`homeCurrencyProvider`, `themeModeProvider`, `onboardedProvider`), sync controllers (`smsSyncProvider`, `smsAlertsProvider`) and DB-derived streams (`monthTxnsProvider`, `trendTxnsProvider`, `categoriesProvider`, `reviewCountProvider`, …). Tests override providers/constructors with fakes.

### Data flow
1. **Native → Dart:** `MainActivity.kt` and `SmsAlertReceiver.kt` handle Android concerns (SMS inbox query, share intents, FLAG_SECURE, device profile). Dart talks to them over `MethodChannel`s: `pckt/sms`, `pckt/device`, `pckt/share`, `pckt/security`.
2. **Source adapter** produces `RawInput` objects (`lib/ingestion/parser/parsed_txn.dart`): `{source, externalId, sender, body, receivedAt}`.
3. **`IngestionService.ingest`** (`lib/ingestion/ingestion_service.dart`) filters already-known `(source, externalId)` pairs, sorts by time, chunks 200 per DB transaction, and for each message: parse → `Parsed` / `Ignored` / `Unparsed`; store the raw message with a `ParseStatus`; for parsed ones run dedup against candidate transactions then merge/enrich or insert.
4. **UI** watches drift streams through Riverpod; writes go through `AppDatabase` methods (e.g. `setCategory`, `mergeInto`, `addManual`, `resetSource`).
5. **Background jobs** (`lib/llm/llm_providers.dart`, `AiJobsController`) run after syncs: LLM fallback reading and AI categorisation, with an on-device priority scheduler.

### Notable architecture decisions
- **Raw evidence is never deleted** except on explicit source reset; re-parsing is a supported operation (`AppDatabase.resetSource`, `IngestionService.reparseSkipped`, `smsParserVersion` in `providers.dart`).
- **Parser version constants** (`smsParserVersion = 4`, `emailParserVersion = 1`) trigger a one-time re-import when the parser changes.
- **One pipeline for all sources**: SMS, email, manual and share all create `RawInput`s and share dedup/categorisation.
- **Home currency is a global** (`Currencies.home` in `lib/core/currency.dart`) kept in sync by a Riverpod notifier so formatting helpers need no context.

---

## 3. Data model and persistence

### Drift tables (`lib/data/db/tables.dart`)
Enums: `SourceKind {sms, email, manual, shortcut}`, `TxnDirection {debit, credit}`, `PaymentMode {upi, card, netbanking, neft, imps, rtgs, atm, wallet, cash, other}`, `TxnStatus {confirmed, needsReview}`, `ParseStatus {parsed, merged, ignored, failed, pendingLlm}`, `AccountKind {bank, creditCard, wallet, cash}`.

**Accounts** — `id`, `name`, `kind` (intEnum), `institution?`, `last4?` ("Last 3–4 digits of account / card number, used to match messages"), `color`, `archived`, `currency` (default `'INR'`).

**Categories** — `id`, `name`, `icon` (text key into a map, so icon sets can change), `color`, `isIncome`, `sortOrder`, `seedName?` (name of the built-in seed it came from; keeps keyword rules working after a user rename).

**Transactions** — `id`, `amountMinor` (integer minor units, explicitly to avoid floating-point drift), `currency`, `convertedMinor?`, `convertedCurrency?` (same payment in another currency, normally home), `direction`, `occurredAt`, `merchant?`, `counterparty?` (VPA/raw string), `note?`, `categoryId?` FK, `accountId?` FK, `accountHint?`, `mode`, `reference?` (UPI ref/RRN/bank ref, "strongest dedup signal"), `status`, `isTransfer`, `categoryLocked`, `duplicateOfId?`, `createdAt`.

**RawMessages** — `id`, `source`, `externalId`, `sender`, `body`, `receivedAt`, `parseStatus`, `ignoreReason?`, `transactionId?` FK `onDelete: setNull`, `mergeScore?`; `uniqueKeys = [{source, externalId}]`. Doc comment: *"Every SMS / email we have looked at, parsed or not. Keeping the raw evidence lets us re-parse after parser upgrades and explain merges."*

**Budgets** — `id`, `categoryId?` (null = overall monthly budget, at most one; categories cascade), `amountMinor`, `currency` (applies only while it equals home), `active`, `createdAt`. Budgets repeat monthly until removed/paused.

**MerchantRules** — `id`, `pattern` unique, `categoryId` FK cascade.

### Database (`lib/data/db/database.dart`)
- `AppDatabase extends _$AppDatabase`, `schemaVersion = 4`.
- `onCreate` creates indexes: `idx_txn_time ON transactions(occurred_at)`, `idx_txn_amount ON transactions(amount_minor, direction)`, `idx_txn_ref ON transactions(reference)`; seeds categories.
- `onUpgrade` is versioned and ordered (`v3` first because later steps read the new column; `_addColumnIfMissing` checks `PRAGMA table_info` for robustness against pre-v3 databases), `beforeOpen` sets `PRAGMA foreign_keys = ON`.
- Projection: `TxnView(Transaction, Category?, Account?)` joined in `watchTxns` / `watchTxn`.
- Money extension: `amountIn(home)` returns the amount itself for home-currency rows, the recorded conversion for foreign ones, or null (excluded from totals rather than guessed); `homeMinor`, `isForeign`.
- Interesting queries: `candidatesFor` (same amount+currency+direction within ±48 h, also matching converted amount in both directions), `watchParseStats`, `knownExternalIds`, `watchReviewCount`.
- Interesting writes: `setCategory(txnId, categoryId, learnPattern)` (writes rule, back-fills other unlocked rows of the same merchant), `deleteTxn` (keeps raw message as `ignored` "Deleted by user"), `mergeInto(from, into)` (relinks raw messages, deletes duplicate, confirms survivor), `renameMerchant` (renames all and carries rules), `resetSource` (drops raw rows of a source then transactions no longer backed by any raw message), `deleteCategory` (re-homes transactions/rules, drops budget, protects Transfers/Other).

### Encryption (`lib/data/db/db_encryption.dart`)
- SQLCipher 4 / AES-256. Random 256-bit key in the Android keystore via `flutter_secure_storage` (`SecretStore`), used as a raw key (`PRAGMA key = "x'…'"`) to skip PBKDF2.
- One-time plaintext→encrypted migration: `sqlcipher_export`, compare per-table counts + `user_version` + `quick_check` + `cipher_integrity_check`, swap by rename, re-verify, only then delete the plaintext backup. Failure rolls back and retries next start. Interrupted swaps are recovered (`recoverInterruptedSwap`).
- If the keystore key is lost, the unreadable file is renamed aside (`pckt.sqlite.unreadable-<time>`), never deleted, and a fresh DB starts.
- Android cloud backup and device transfer disabled (`allowBackup="false"`, `dataExtractionRules`).

### Backup/export (`lib/data/backup/data_export.dart`)
- CSV: documented header, oldest first, UTF-8 **with BOM** and CRLF for Excel; hand-written `encodeCsv`/`decodeCsv` (RFC 4180, quotes, embedded newlines).
- JSON backup: raw dump of every table using SQL column names, wrapped in `{format: 'pckt-backup', formatVersion: 1, schemaVersion, exportedAt, tables}`; blob values encoded as `{"$b64": …}`.
- Restore: validate format/version/schema (not newer than app), required tables, row shapes and ids; show a summary dialog; then **replace everything in one transaction** with `PRAGMA defer_foreign_keys = ON`, inserting parent-first and dropping unknown columns / defaulting missing ones. Tests prove rejection changes nothing.

---

## 4. Transaction / expense parsing (the most valuable part)

### 4.1 SMS parser (`lib/ingestion/parser/sms_parser.dart`)

Class `SmsParser implements MessageParser`, constructed with `home` currency. Philosophy in the doc comment: *"be strict about what is a transaction (ignore OTPs, reminders, failures, promos) and lenient about how it is phrased. Anything that looks financial but cannot be parsed is returned as Unparsed so the LLM fallback can take a look later."*

#### Exclusion rules (checked in order in `parse()`)
```dart
static final _otp = RegExp(r'\b(otp|one[- ]time password|verification code|passcode)\b');
static final _future = RegExp(
  r'(will be debited|to be debited|will be auto[- ]?debited|is scheduled|scheduled for|'
  r'due on|is due|due date|payment due|reminder|upcoming|would be debited|shall be debited)',
);
static final _request = RegExp(
  r'(has requested|requested money|collect request|payment request|requesting|request of rs|'
  r'sent you a request)',
);
static final _failed = RegExp(
  r'\b(failed|declined|unsuccessful|could not be (processed|completed)|insufficient (funds|balance)|'
  r'not been processed|rejected)\b',
);
static final _statement = RegExp(
  r'(total (amount )?due|min(imum)?\.? (amount )?due|statement (is )?(generated|ready)|'
  r'e-?statement|bill (is )?generated|outstanding of)',
);
static final _promo = RegExp(
  r"(offer|cashback (of )?up ?to|get up ?to|win |pre-?approved|apply now|click here|limited period|"
  r"loan of up ?to|lowest emi|congratulations|eligible for|t&c|hurry|discount)",
);
static final _balanceOnly = RegExp(r'(available balance|avl\.? bal|balance (in|of|is)|bal(ance)? enquiry)');
static final _mandateSetup = RegExp(
  r'(mandate (is )?(created|registered|set ?up|successfully)|autopay (is )?(set ?up|registered|activated|enabled)|'
  r'e-?mandate (has been )?registered|si (has been )?registered)',
);
```
Order in `parse()`: personal phone-number sender → OTP → compute debit/credit verbs and amount presence → failed → future → request → mandate setup → statement (unless a strong verb) → promotional sender (DLT `-P`) → promo words (unless strong verb) → no amount → not financial (balance alert vs not a transaction).

#### Amount extraction
```dart
typedef ... // Group 1 is the currency marker, group 2 the amount.
static final _currencyAmount = RegExp('$currencyTokenPattern\\s*$amountPattern');
static final _verbAmount = RegExp(
  r'(?:debited|credited|deducted|withdrawn|spent|paid|sent|received)\s+(?:by|for|with|of)?\s*'
  '$currencyTokenPattern?\s*$amountPattern',
);
/// "12.50 USD": a bare number followed by an ISO code. Group 1 is the amount.
static final _amountCode = RegExp('(?<![0-9.,])$amountPattern(?=${currencySuffix.pattern.substring(1)})');
```
`_extractAmount` tries verb+amount first, then every currency+amount occurrence, then bare-number+ISO-code, skipping any match in a "balance context". Crucially, a foreign amount also looks for the **home-currency equivalent elsewhere in the message** (`_amountIn`, skipping the matched span), so `USD 12.50 (INR 1,045.30)` stores both.

Balance/limit avoidance (`_isBalanceContext`) is a neat, portable trick:
```dart
static bool _isBalanceContext(String l, int at) {
  final before = l.substring((at - 28).clamp(0, at), at);
  return RegExp(r'(bal(ance)?|limit|avl|available|outstanding|due)[\s:.\-]*(is\s*)?$').hasMatch(before) ||
      RegExp(r'(bal(ance)?|limit)\b').hasMatch(before.split(RegExp(r'[.;]')).last);
}
```

#### Direction detection
```dart
static final _debitWords = RegExp(
  r'\b(debited|debit|spent|paid|sent|withdrawn|withdrawal|purchase|purchased|charged|deducted|'
  r'transferred to|txn of|transaction of|was used for|dr\b)',
);
static final _creditWords = RegExp(
  r'\b(credited|credit(?! card)|received|deposited|refund(ed)?|reversed|reversal|cashback|cr\b)',
);
```
`_direction` first strips phrases that contain direction words but are not directions (`credit card`, `debit card`, `credit limit`, `cr card`, `card ending`, `if not done...`), then: refund/reversal always credit; otherwise the earliest verb wins (`"debited from A and credited to B"`).

#### Reference, account, VPA, party
```dart
static final _acct = RegExp(
  r'(?:a/?c|acct|account|card|ac)\s*(?:no\.?|number)?\s*(?:ending(?:\s*(?:with|in))?)?\s*[:\-]?\s*'
  r'(?:[x*.#]+\s*)?(\d{3,6})\b',
);
static final _acctXX = RegExp(r'\b[x*]{2,}(\d{3,6})\b');
static final _refKeyed = RegExp(
  r'(?:upi\s*(?:ref(?:erence)?|txn|transaction)?\s*(?:no\.?|id|#)?|ref(?:erence)?\s*(?:no\.?|number|id|#)?|'
  r'rrn|utr\s*(?:no\.?)?|txn\s*(?:id|no\.?)|imps\s*(?:ref)?\s*(?:no\.?)?)\s*[:\-.]?\s*([a-z0-9]{10,22})\b',
);
static final _upiPath = RegExp(r'upi/(?:p2[ma]|cr|dr)/(\d{9,16})/([^/\n]+)', caseSensitive: false);
static final _bare12 = RegExp(r'(?<![\d*x])(\d{12})(?!\d)');
static final _vpa = RegExp(r'\b([a-z0-9][a-z0-9.\-_]{1,63}@[a-z][a-z0-9]{1,30})\b', caseSensitive: false);
```
`_reference` order: UPI path digits → keyed ref with ≥6 digits → a lone 12-digit number if the message mentions UPI (almost always the RRN). `_accountHint` takes `_acct`/`_acctXX` and keeps the last 4 digits.

Ordered counterparty patterns (most specific first):
```dart
static final _debitParty = <RegExp>[
  RegExp(r';\s*([^.;\n]{2,40}?)\s+credited', caseSensitive: false), // ICICI: "...; SWIGGY credited."
  RegExp(r'\btrf to\s+(.{2,40}?)\s+(?:ref|refno|upi)', caseSensitive: false), // SBI
  RegExp(r'\bto\b\s*:?\s*(?:vpa\s+)?(.{2,50}?)(?=\s+(?:on|via|ref|upi|using|from|for|dt|date|avl|txn|at|umrn)\b|[,(\n]|\.(?=\s|$)|$)', caseSensitive: false),
  RegExp(r'\bat\s+(.{2,40}?)(?=\s+(?:on|via|ref|using|txn|avl|for)\b|[,(\n]|\.(?=\s|$)|$)', caseSensitive: false),
  RegExp(r'\d{2}[-/ ]?\w{3}[-/ ]?\d{2,4}\s+on\s+(.{2,40}?)(?=[.\n]|\s+avl|$)', caseSensitive: false), // ICICI card
  RegExp(r'\btowards\s+(.{2,40}?)(?=[.,\n]|\s+(?:on|ref|upi|umrn)\b|$)', caseSensitive: false),
];
```
`_creditParty` mirrors it (IMPS `For IMPS -NAME-`, `from VPA`, `by NAME` excluding rails, refund `at MERCHANT`). `_partyNoise` rejects captures starting with your/account/card/bank/self/xx/₹ or that are all digits/stars. `_party` also handles the UPI path name, and classifies person-vs-merchant with `_looksLikePerson` (10-digit VPA local part = person; every word alphabetic; business-word list vetoes; 2–4 words = person; on IMPS/NEFT/RTGS/P2A a single concatenated word ≥4 chars is a person).

#### Confidence
```dart
var confidence = 0.45;
if (sender.isKnownFinancial) confidence += 0.25;
if (reference != null) confidence += 0.15;
if (accountHint != null) confidence += 0.1;
if (merchant != null) confidence += 0.05;
if (!sender.isKnownFinancial && accountHint == null && reference == null) confidence -= 0.15;
```
Ingestion flags `< 0.7` for review. So unknown overseas senders still parse but land in "needs review".

#### Mode & transfer hints
`_mode` order: atm/cash-withdrawal → upi (word or VPA) → imps → neft → rtgs → card/pos → netbanking → wallet → other. `_transferHint` catches "to self", "self transfer", "own account", "between your accounts", credit-card bill payments.

### 4.2 Sender directory (`lib/ingestion/parser/senders.dart`)
DLT headers: ``final _dlt = RegExp(r'^[A-Z]{2}-([A-Z0-9]{3,9})(?:-([SPTG]))?$');`` with the comment that the 2-letter prefix is operator/circle and the suffix is TRAI category (S service, T transactional, P promotional, G govt). A ~55-entry institution map is matched by `contains` so `HDFCBK`, `HDFCBN`, `HDFCCC` all resolve. `headerInText` guesses the bank from body text for shared messages. This map (HDFC, ICICI, SBI, Axis, Kotak, IDFC, Yes, IndusInd, PNB, BoB, Canara, Union, Federal, AU, RBL, IOB, Indian Bank, Central, IDBI, DBS, StanChart, Citi, HSBC, Amex, Paytm, PhonePe, Amazon Pay, MobiKwik, OneCard, Jupiter, Fi, slice, Airtel, Jio, Equitas, Ujjivan, Bandhan, Karur Vysya, South Indian, CSB, DCB, IME India …) is a ready-made seed for an Indian bank-identifier table.

### 4.3 Currency text (`lib/ingestion/parser/currency_text.dart`)
```dart
const currencyTokenPattern =
    r'(rs\.?|inr|₹|₨|(?<![a-z])(?:us|nz|s|a|c|r)\$|\$|€|£|¥|₩|₱|₫|฿|₦|₺|৳|'
    r'(?<![a-z])(?:usd|eur|gbp|aed|sar|qar|kwd|omr|bhd|sgd|myr|cad|aud|nzd|bdt|pkr|lkr|npr|idr|php|vnd|thb|ngn|'
    r'kes|zar|brl|mxn|jpy|krw)(?![a-z])|(?<![a-z])(?:rm|rp\.?)(?=\s?\d)|(?<![a-z])ksh\.?)';

const amountPattern = r'([0-9][0-9,]*(?:\.[0-9]{1,3})?)';
```
The lookarounds are the valuable part: `cadbury 200` and `thanks 2 u` must not read as CAD/THB; `TRY` is only a currency in capitals (`normalizeCurrencyText` rewrites `TRY 250` to `₺` because "try" is an English word). `currencyOfToken` resolves shared markers: `Rs`/`₨` = home currency if home is INR/PKR/LKR/NPR else INR; bare `$` = home if home is a dollar currency else USD.

### 4.4 Merchant/text utilities (`lib/ingestion/parser/text_utils.dart`)
- `parseMinor(s, digits)` strips commas and rounds to the currency's minor unit.
- `isDateLike` strips a rich date/time regex ("Sep 06", "06-Sep-26", "6th Sept, 2026", "12Oct26", "06/09/26", "2026-10-12", "20:11:07", "08:01 PM") and checks the remainder is only calendar/filler words.
- `cleanMerchant(raw)` → title-cased short name; returns null for dates, ids, numbers; strips legal suffixes (`pvt`, `ltd`, `limited`, `llp`, `inc`, `india` unless preceded by "of", `technologies`, `services`, `payments`, `online`, `vpa`, `upi`, …) and caps at 32 chars.
- `merchantFromVpa(vpa)`: `swiggy.stores@axb` → `Swiggy Stores`; `9876543210@ybl` → null (local part must have ≥3 letters after removing digits and payment-app noise like paytmqr/bharatpe/gpay/phonepe/qr/merchant/upi).
- `merchantTokens(s)` for fuzzy comparison, with **brand aliases**:
```dart
const _brandAliases = <String, String>{
  'bundl': 'swiggy', 'instamart': 'swiggy', 'eternal': 'zomato',
  'grofers': 'blinkit', 'kiranakart': 'zepto', 'one97': 'paytm',
  'roppen': 'rapido', 'bigtree': 'bookmyshow', 'olacabs': 'ola', 'amzn': 'amazon',
};
```
These aliases directly feed dedup, so a bank's legal-name alert matches the brand receipt.

### 4.5 Email parsing (`lib/ingestion/parser/email_parser.dart`, `lib/ingestion/email/email_text.dart`)
- Email is first reduced to text: minimal HTML→text (drop head/script/style, block tags to newlines, table cells to spaces, entity decoding incl. `&rupee;`/`&inr;`), collapse lines, remove "never share your OTP" safety lines, strip footer/boilerplate only after 35% of the message, cap 4000 chars; subject is the first line (`composeEmailBody`).
- Bank/card/wallet alerts are re-fed to the SMS rules with a synthetic DLT-style header derived from the sender domain (`EM-HDFCBK`), plus a rewrite of "Thank you for using your Credit Card" → "spent using …" because card emails lack a debit verb.
- Merchant receipts have their own gate: shipping/cart/cancellation/COD/pending/statement rejections, `_paidSignal` required, labelled totals in priority order (`amount paid`, `total paid`, `grand total`, `order total`, `total charged`, bare `total` with negative lookbehinds for item/sub), refund detection, RRN only as reference (never order ids, which would break dedup against the bank alert).
- `_dateTimes` parses a transaction timestamp from the prose and accepts it only if plausible relative to the email's arrival (`-5 min … +3 days`), otherwise falls back to received time. This materially improves dedup.
- Sender directory `lib/ingestion/parser/email_senders.dart` maps domains to institution/brand + a DLT-style SMS header, and provides `searchDomains`/`searchSubjects` to narrow IMAP queries.

### 4.6 Dedup engine (`lib/ingestion/dedup/dedup_engine.dart`)
Explicit rubric, documented in `ARCHITECTURE.md` and implemented in `score()`:
| Signal | Effect |
|---|---|
| Same UPI ref/RRN | certain match (returns 1.0) |
| Different refs | certain non-match (returns 0.0) |
| Same account last-4 | +0.25 (different: −0.5) |
| Time ≤5 min | +0.45; ≤30 min +0.35; ≤3 h +0.2; ≤24 h +0.1 |
| Merchant token overlap ≥0.5 | +0.2 (none: −0.1 and conflict flag) |
| SMS↔email cross-channel, no merchant/account conflict | +0.3 (≤30 min), +0.15 (≤3 h) |
| Same sender already reported it | −0.35 ("banks don't duplicate their own alerts", two ₹20 chais) |

Base score 0.15 (amount+direction already equal), clamped 0..1. Thresholds: `autoMerge = 0.75`, `review = 0.5`. `_sameRef` allows one ref to contain the other when ≥10 chars (emails show a longer id embedding the RRN). `sourceKey` normalises `VM-HDFCBK-S` to `sms:HDFCBK`:
```dart
static String sourceKey(SourceKind source, String sender) =>
    '${source.name}:${sender.trim().toUpperCase().replaceAll(RegExp(r'^[A-Z]{2}-|-[SPTG]$'), '')}';
```

### 4.7 Ingestion pipeline (`lib/ingestion/ingestion_service.dart`)
- Skip known `(source, externalId)`; sort oldest first; insert raw row for ignored (`reason`) and unparsed (`pendingLlm`, reason); chunk 200 rows per transaction.
- For parsed: candidates via `db.candidatesFor` (amount+currency+direction ±48 h, also converted amounts both ways), score, then:
  - `score >= 0.75` → **merge/enrich**: fill missing reference/counterparty/account, improve merchant from a merchant receipt email (and re-derive category unless locked/transfer), record conversion when the second source reveals it, confirm status if it was a possible duplicate. Raw row becomes `merged` with the score.
  - `0.5 <= score < 0.75` → insert as `needsReview` with `duplicateOfId` set (user confirms "keep both" or "merge").
  - confidence `< 0.7` → `needsReview`.
- Account resolution by last-4 (and institution when both known), auto-creating a `bank`/`creditCard` account with a rotating palette color.
- Self-transfer detection: equal opposite-direction legs within 1 hour on different own accounts → both marked `isTransfer`, category Transfers, excluded from spend/income.
- `reparseSkipped()` re-reads raw rows previously skipped for "No amount", "Not a transaction", "Could not read amount", "Could not tell debit from credit" after a parser upgrade.
- `applyParsed()` lets the LLM fallback apply a transaction to an existing raw row and run the same dedup/categorise/store tail.

### 4.8 Categorization (`lib/ingestion/categorizer.dart`)
Precedence: user-learned merchant rule → `transferHint` → ATM → seed keyword lists (word-boundary regex built from `defaultCategories`, matched against merchant+counterparty first, whole body for credits) → income fallback → person-to-person "People" → "Other". Seed names win over renamed display names so built-ins survive renames. `lib/data/seed/default_categories.dart` is a large India-oriented merchant keyword corpus (Swiggy/Zomato/Blinkit/Zepto/Uber/Ola/IRCTC/fastag/Jio/Airtel/BESCOM/Netflix/Spotify/Zerodha/Groww/ICCL SIP/LIC/HDFC Life…), plus structural categories People, Cash Withdrawal, Transfers, Other, and income categories Salary, Refunds & Cashback, Interest & Dividends, Other Income.

### 4.9 LLM fallback parser (`lib/llm/fallback_parser.dart`)
Only `pendingLlm` rows, batches of 8, max 80, 800 ms pause, 1800 chars clipped. System prompt defines exactly what is/ isn't a completed transaction and demands strict JSON per id. Every answer is defensively validated:
```dart
final amount = asNumber(r['amount']);
if (amount == null || amount <= 0) return const _Failed('no amount');
...
if (minor > maxAmountMinor) return const _Failed('implausible amount'); // ₹5 crore cap
if (!amountAppearsIn(minor, m.body, currency: currency)) return const _Failed('amount not in message');
...
confidence: 0.6, // below review threshold: AI-read rows ask the user to glance
```
```dart
static bool amountAppearsIn(int minor, String body, {String currency = 'INR'}) {
  final digits = body.replaceAll(',', '');
  final whole = minor ~/ minorPerUnit(currency);
  return RegExp('(?<![0-9])$whole(?![0-9])').hasMatch(digits);
}
```
Non-transactions are marked `ignored` with an `AI: <reason>`; provider errors leave rows pending for retry; it is idempotent by construction.

---

## 5. UI/UX

### Navigation (`lib/app.dart`, `lib/features/shell/home_shell.dart`)
- `GoRouter` with onboarding redirect and `StatefulShellRoute.indexedStack` → 5 branches: Home `/`, Activity `/activity?filter=…`, Insights `/insights`, Ask `/ask`, Settings `/settings`. Detail routes are pushed (`/messages`, `/email/connect`, `/llm`, `/budgets`, `/recurring`, `/settings/accounts`, `/settings/categories`).
- Material 3 `NavigationBar`; Activity tab has a `Badge` with the needs-review count; FAB (add transaction) only on Home/Activity; app lock wraps every route via `MaterialApp.router.builder`.
- On resume, `HomeShell` syncs SMS + email and announces "N new transactions · M duplicates merged"; it also listens to share intake and budget alerts.

### Screens (as implemented)
- **Dashboard** (`lib/features/dashboard/dashboard_screen.dart`): greeting, month switcher (can't go past current), sync button with spinning icon; `HeroCard`; `BudgetCard`; needs-review banner; foreign-currency banner; connect-SMS card; category donut; recent 8; pull-to-refresh triggers sync.
- **Hero card** (`hero_card.dart`): violet gradient, "Spent in Oct" hero number, pills for income / per-day / spend count, and a daily-spend bar strip with today highlighted mint and future days dimmed.
- **Category donut** (`category_donut.dart`): top 5 slices + neutral "Everything else" ("so we never invent extra hues"), centre shows the touched slice's label/amount/percent, full legend with share bars. Good example of honest category-colour reuse.
- **Activity** (`activity_screen.dart`): search across merchant/counterparty/note/category/account/amount; filter chips All/Spent/Received/Needs review/Transfers/Other currencies (foreign chip only when relevant); day-group headers with that day's spend; flattened lazy list; "All clear" empty state for review filter.
- **Transaction detail sheet** (`transaction_sheet.dart`): big signed amount with tabular figures, converted amount, title, datetime, info pills (mode, account/`••last4`, reference, counterparty), note card, edit, foreign-currency conversion prompt, duplicate panel (side-by-side other transaction, Keep both / Merge), low-confidence confirm, category picker with "Future X transactions will use the category you pick", transfer toggle, source evidence cards (sender, full raw body selectable, merged pill, timestamp), delete with confirmation.
- **Add/Edit sheets** (`add_transaction_sheet.dart`, `edit_transaction_sheet.dart`): expense/income segmented control, big centred amount field with currency button, optional home-currency equivalent, merchant, date/time, account dropdown with badges, note, category picker. Editing a merchant used elsewhere offers "Just this one / All N", which renames all and carries the learned rule.
- **Insights** (`insights_screen.dart`): 2×2 tiles (vs last month, net saved, top category, biggest spend), Budgets/Recurring link tiles with live subtitles, 6-month spent-vs-income bar chart, top merchants.
- **Budgets** (`budgets_screen.dart`, `budget_widgets.dart`, `budget_math.dart`): overall + category budgets, bars colour-coded (normal → amber at 80% → coral over), pace label ("₹X/day left for N days"), alerts toggle.
- **Recurring** (`recurring_screen.dart`): detected subscriptions grouped with cadence, monthly equivalent.
- **Ask/assistant** (`assistant_screen.dart`, `assistant_controller.dart`, `chat_markdown.dart`): chat with markdown, tool-activity chips, streaming partial answer, proposal card requiring explicit approval before recategorising.
- **Settings** (`settings_screen.dart` and siblings): sources cards with parse-stat pills (parsed/merged/ignored/unreadable), inspect log, Connect/Sync now/Disconnect, instant alerts toggle; Money section (home currency, budgets+alerts, accounts, categories); appearance segmented control; security card; Data section (privacy statement, CSV export, JSON backup, restore, reset imported data).
- **Messages log** (`messages_screen.dart`): chips Ignored/Unreadable/Parsed/Merged, cards with sender, reason pill, body and timestamp; tapping copies sender+body (great for bug reports).
- **Onboarding** (`onboarding_screen.dart`): layered category-badge hero over a gradient orb, headline, three privacy/value points, home-currency row, import-range chips (1/3/6/12 months), Connect SMS with busy state, Skip.
- **Lock gate** (`features/lock/app_lock_gate.dart`, `core/security/app_lock.dart`): lock on cold start and after >2 min background; turning it on requires one successful unlock; if the phone loses its screen lock the app lock disables itself instead of locking the user out.

### Design system
`lib/core/theme/palette.dart`: mint `#3DDC97`, violet `#8B7CF6`, coral `#FF6B6B`, amber `#FFB547`; dark/light surface pairs; income/expense semantic aliases; **8 categorical colours validated for CVD and contrast on both surfaces** with fixed order ("colors follow the category, never its rank"); neutral for catch-all buckets; hero gradient. `lib/ui/widgets.dart` has `CategoryBadge` (rounded-square tinted icon), `AppCard`, `SectionHeader`, `TransactionTile`, `ForeignAmountNote`, `EmptyState`, `InfoPill`, plus `ThemeX` extensions. `AmountField` uses tabular figures everywhere money is displayed. Default theme is dark.

---

## 6. Budgets, goals, recurring and "smart" features

### Budgets
- Data: one overall budget (`categoryId == null`) + per-category budgets, repeating monthly, each tied to the home currency at creation; if the user switches currency the budget "pauses" (is skipped) until re-set.
- `lib/features/budgets/budget_math.dart`:
  - `BudgetProgress.ratio`, `level`: over if `> 1`, warning at `>= 0.8`, else ok.
  - `perDayLeftMinor = remaining ~/ daysLeft` (0 when over or month over).
  - `daysLeftIn(month, now)` uses **UTC** dates so DST can't shave a day.
  - `budgetProgress` counts only debits in the month, excludes transfers via `MonthStats`, sorts overall first then by ratio descending.
  - Alerts: thresholds `[80, 100]`, ids like `cat3:80` / `overall:100`; if a budget jumps straight past 100 only the 100 alert is sent but both ids are marked sent (`alertIdsToMark`).
- `budget_providers.dart`: `BudgetAlertsController` watches this month's transactions + budgets, debounces 2 s, checks thresholds, **records sent ids before showing notifications** so a crash can't spam, prunes other months' keys, asks POST_NOTIFICATIONS permission.

### Recurring detection (`lib/features/recurring/recurring_detector.dart`)
Heuristic, explainable:
- Consider home-currency debits, non-transfer, grouped by lowercase merchant/counterparty; need ≥3 payments.
- Median amount; keep payments within ±20% of median (so a gift-card purchase doesn't join the Spotify plan).
- Compute day gaps; cadence table `weekly (7, 5–9)`, `monthly (30, 25–36)`, `quarterly (91, 80–100)`; accept when ≥2 gaps fit and ≥60% of gaps fit.
- Drop stale ones ("missed more than two cycles").
- Output `RecurringPayment {name, cadence, periodDays, typicalMinor, count, last, category, payments, next, monthlyCostMinor = typical * 30.4 / periodDays, isOverdue}`; sorted by monthly cost.

### AI features
- `AiCategorizer` (`lib/llm/ai_categorizer.dart`): only unlocked, non-transfer, uncategorised-or-fallback rows; sends only merchant/counterparty/amount/direction/mode/date (never the raw body); validates category names against the real list, rejects reserved `Transfers` and direction mismatches; updates without locking; learns a `MerchantRule` only when `merchantLevel && confidence >= 0.8` and never overwrites a user-taught rule; resumes from a persisted max-id cursor.
- `FinanceAgent` (`lib/llm/agent/finance_agent.dart`): tool loop capped at 8 steps (4 on small-context/on-device), with one extra "answer now" turn when out of steps. System prompt forbids invented numbers ("Every amount, count or date you state must come from a tool result in this conversation"), explains home currency and foreign rows, and defines month semantics.
- `FinanceTools` (`finance_tools.dart`): `query_transactions`, `spending_summary` (group by category/merchant/month/day/account), `list_categories`, `list_accounts`, `find_recurring`, `recategorize`. Every result includes both raw numbers and `*_formatted` strings, `not_in_totals` counts, and `in_totals` flags for foreign rows. Writes go through `ConfirmRecategorize` callback: the model's proposal is shown to the user and applied only on approval.
- `compactToolJson` (`tool_result_budget.dart`): for small contexts, drop raw numbers that have a `_formatted` twin, drop nulls, cap list rows (6/10/25 by context window), add `<key>_omitted`, then halve the longest list until the char budget fits. Totals survive.
- `LlmFallbackParser` and `AiCategorizer` are idempotent, resumable and capped; on-device background work yields to interactive requests (`OnDeviceScheduler`, `OnDeviceJobPolicy`), runs at most every 6 h (30 min charging), 3 batches per run, only in foreground.

### On-device model selection (`lib/llm/on_device/model_catalog.dart`, `device_profile.dart`, `on_device_scheduler.dart`)
- `recommendModel(DeviceProfile)` checks arm64 + Android 11, NPU bundle matches exact SoC and build opt-in, RAM floor (+1.5 GB on low-RAM devices), "tight" within 15%, storage need = size×1.1 + 400 MB; picks the most capable selectable model by `rank`, preferring ungated unless a Hugging Face token is present; chooses backend NPU → GPU (OpenCL) → CPU.
- `f32OnGpu` for Gemma 4 because half precision "copies digits wrongly from long prompts" — a very relevant choice for money.
- `OnDeviceScheduler`: single-slot priority queue; interactive requests preempt background generations via an `onPreempt` hook; idle unload after 3 min frees 2–3 GB; `whenQuiet(quiet)` for background start gating; `onDeviceTurnTimeout` scales with model size (60 s + 60 s/GB interactive, ×2 background).
- `OnDeviceRuntime` keeps the model warm and reuses the LiteRT conversation, feeding only new messages (usually tool results) so the phone doesn't re-prefill the whole transcript.

---

## 7. Testing

20 files under `test/`, all logic/unit tests (no widget golden tests found). They run with `flutter test`; DB tests use drift's `NativeDatabase.memory()` and `driftRuntimeOptions.dontWarnAboutMultipleDatabases = true`.

| File | What it covers |
|---|---|
| `sms_parser_test.dart` (9.8 KB) | Realistic masked bank SMS: HDFC UPI/card, ICICI UPI+card, SBI UPI, Axis P2M path, Kotak VPA, ATM, autopay, NACH SIP, IMPS credit, cash deposit, card never P2P, IME remittance; ignored OTP/reminder/failed/collect/statement/promo/personal/balance. Asserts amount, direction, last4, ref, merchant, institution, mode, P2P. |
| `parser_regressions_test.dart` (7.4 KB) | Regressions from real mis-parsed messages: dates must never become merchants (a list of 13 date formats), refund/reversal templates, person-vs-business on IMPS/P2A/IME, category mapping. |
| `currency_parser_test.dart` (10.7 KB) | Foreign card spends, stated INR equivalent, available-limit must not become equivalent, JPY/KWD decimals, symbols, suffix codes, UAE/US/UK/SG alerts, bare `$`/`Rs` home resolution, TRY only uppercase, OTP/declined/balance still ignored, token false positives (`cadbury`, `thanks`). |
| `currency_test.dart`, `currency_db_test.dart` | Formatting/grouping/decimals; DB currency columns and migration to v4. |
| `ingestion_test.dart` (5.6 KB) | End-to-end pipeline on in-memory DB: same UPI ref SMS+email merge; two identical chai payments stay separate; different refs never merge; ref-less cross-channel merge; no-merchant dedup doesn't crash; re-ingest no-op; self-transfer marks both legs; `resetSource` keeps manual; ignore + category/account. |
| `llm_features_test.dart` (14.9 KB) | `FakeLlm` scripted client records requests: LLM fallback applies to existing rows, dedups against SMS, flags AI rows, amount-not-in-message rejected, OTP ignored, idempotent second run; provider errors leave rows pending; AI categorisation validates/rejects/learns; agent tool loop and confirm-before-write; recurring via tool. |
| `data_export_test.dart` (6.6 KB) | CSV header/rows/quoting/newlines; encode/decode inverse; JSON backup exact round-trip into a fresh DB, restore replaces data, ids continue, summary counts; rejects non-JSON/other JSON/newer schema/missing table/broken FK with **no changes**. |
| `db_encryption_test.dart` (10 KB) | Key generation/persistence, plaintext→encrypted migration, failure rollback, unreadable-key path. |
| `app_lock_test.dart` (3.8 KB) | Lock lifecycle with a fake authenticator: relock after background, unavailable → disables itself. |
| `share_intake_test.dart` (4.9 KB) | `pckt://ingest` parsing, content-hash idempotency, sender guessing, outcome mapping. |
| `email_text_test.dart`, `email_parser_test.dart`, `email_ingestion_test.dart` | HTML→text, boilerplate removal, receipt vs bank alert parsing, IMAP fake source end-to-end. |
| `on_device_recommend_test.dart`, `on_device_client_test.dart`, `on_device_runtime_test.dart` | Model choice by RAM/chip/storage; client conversation reuse; scheduler priority/preemption/idle unload. |
| `llm_providers_test.dart` | Wire formats of OpenAI-compatible/Anthropic/Gemini clients against fake HTTP. |
| `money_features_test.dart` (15.5 KB) | Budget math (month boundaries, transfers, warning exactly at limit, pace, leap years), budget alerts, recurring detector, amount input formatter, DB operations (category deletion re-homing, protected categories, reorder, budget upsert, rename-all carries rules, accounts), and a real v2→v3 migration test by building a DB then stripping it back with SQL. |
| `chat_markdown_test.dart` | Markdown renderer unit test. |

Patterns worth copying: masked **real** messages as fixtures, one test per bank template, explicit "ignored" group, dedup pipeline tests on an in-memory DB, scripted fake LLM with request assertions, and backup rejection tests that assert nothing changed.

---

## 8. Dependencies (and why)

| Package | Role |
|---|---|
| `flutter_riverpod` | state management + DI |
| `go_router` | declarative routing, stateful shell tabs |
| `drift`, `drift_flutter` | typed SQLite ORM, reactive streams, migrations |
| `sqlite3` (+ `hooks.user_defines.sqlcipher`) | SQLCipher build for encryption at rest |
| `path_provider`, `path` | app directories, DB path |
| `phosphor_flutter` | icon set (regular/bold/fill) |
| `fl_chart` | donut, bar and daily-strip charts |
| `google_fonts`, `intl` | typography and CLDR currency/number/date formatting |
| `shared_preferences` | settings and sync cursors (also read natively by Android code with the `flutter.` prefix) |
| `flutter_secure_storage` | DB key, API keys, email passwords in the keystore |
| `http` | LLM and email REST calls |
| `enough_mail` | IMAP |
| `google_sign_in` | optional Gmail OAuth |
| `flutter_edge_ai`, `flutter_edge_ai_litertlm`, `background_downloader` | on-device LiteRT-LM models and their downloads |
| `share_plus`, `file_picker` | share sheet and file save/pick for export/backup |
| `flutter_local_notifications` | budget alerts and transaction-alert channel |
| `local_auth` | biometric/device-credential app lock |
| `crypto`, `collection` | SHA-1 content ids, grouping/median helpers |
| dev: `flutter_lints`, `drift_dev`, `build_runner` | lints and codegen |

No state-management framework beyond Riverpod, no chart library beyond fl_chart, no backend, no analytics/crash SDK. Minimal for what it does.

---

## 9. License

**GPL-3.0** (`LICENSE` is the full GNU GPL v3 text; README and CONTRIBUTING confirm). Implications for our closed/other-licensed Android app:
- **Copying code** (even a regex-heavy parser file or a widget) into our app and distributing it makes our distributed app subject to GPL-3.0: we would have to release our source under GPL-3.0. That is almost certainly not what we want.
- **Ideas, algorithms, UX patterns, data-model shapes and architecture are not restricted by copyright** in the same way. We can independently reimplement concepts (dedup scoring rubric, amount-anchored LLM validation, evidence ledger, budget pace math) in Kotlin.
- **Short functional expressions** (a regex for "debited", a bank sender list) are borderline. The safe route: read them for understanding, write our own Kotlin patterns against our own notification corpus, and do not copy the files or the comment text. Bank/merchant name lists are largely factual, but a curated *selection* could carry creativity; build our own list.
- Do not copy assets (icons, branding, screenshots) either.
- If we ever wanted to reuse actual GPL code, the only clean ways are (a) make the component GPL-compatible, or (b) contact the author for a different license. Recommend: **borrow ideas/UX only, reimplement everything**.

---

## 10. Ranked "what to borrow" list

Ranked by value for our Android/Kotlin offline expense tracker with notification capture, custom keyboard, editor/history, analytics, budgets/goals, multi-account and grounded AI.

### Tier A — borrow the idea/design, reimplement in Kotlin (highest value)

1. **Raw-evidence ledger + parse-status lifecycle** (`lib/data/db/tables.dart` `RawMessages`; `lib/ingestion/ingestion_service.dart` `_ingestOne`; `lib/features/settings/messages_screen.dart`; `lib/features/activity/transaction_sheet.dart` `_SourceCard`).
   - *Idea:* every captured notification is stored with `{source, externalId unique per source, sender, body, receivedAt, status, reason, linked txn id, merge score}`. Transactions never exist without provenance; deleting a transaction keeps the raw message hidden so it can't be re-imported.
   - *For us:* our notification listener already gets package/title/text; store a `RawNotification` row keyed by a content hash or notification id, with statuses `PARSED / MERGED / IGNORED / UNREADABLE / PENDING_AI`, and an "Inspect" screen + reparse after parser upgrades. This is the single most valuable idea in the repo. Privacy note: our rules say raw notification text must never be stored/logged; we would adapt it to keep only a redacted fingerprint or opt-in raw text, or keep the raw text in an encrypted DB with an explicit user-facing retention policy. (Idea only; our product rules override.)
2. **Bank-message parser rule set** (`lib/ingestion/parser/sms_parser.dart`, `currency_text.dart`, `text_utils.dart`).
   - *Borrow:* the exclusion taxonomy (OTP / future / request / failed / statement / promo / balance-only / mandate setup), the verb-based debit/credit detection with refund override, the 28-char look-back balance-context check, account-last4 extraction, reference-id extraction order (UPI path → keyed ref → bare RRN), VPA extraction, merchant cleanup and person-vs-merchant classification, and confidence scoring that sends unknown senders to review.
   - *For us:* reimplement as a Kotlin `NotificationParser` with our own regexes tuned on Indian bank/UPI notification texts (HDFC/ICICI/SBI/Axis/Kotak/Paytm/PhonePe/GPay). Our notification titles often contain the bank name, which replaces their DLT sender logic. Do not copy the Dart file (GPL).
3. **Dedup scoring engine with explicit bands** (`lib/ingestion/dedup/dedup_engine.dart`).
   - *Borrow:* amount+currency+direction prefilter; reference equal = 1.0 / different = 0.0; last-4 ±; time-proximity ladder; merchant-token overlap with brand aliases; cross-source bonus; same-source penalty; `autoMerge 0.75` / `review 0.5`; explainable `mergeScore`; user-confirmed merge/keep-both UI.
   - *For us:* notification + manual entry + share/intent capture + (later) statement import can all report the same payment. Kotlin implementation over our Room/DB entities. The "same sender reported twice ⇒ probably two real chais" heuristic is directly reusable.
4. **Learned merchant rules with `categoryLocked` and "user beats AI"** (`lib/data/db/database.dart` `setCategory`, `renameMerchant`; `lib/llm/ai_categorizer.dart`; `lib/features/activity/transaction_sheet.dart`).
   - *Borrow:* editing a category writes a `MerchantRule(pattern → category)` and back-fills other unlocked rows; AI may suggest but never lock; rename-all carries the rule; seedName keeps built-in keywords working after renames.
   - *For us:* maps to our category learning in the editor. Use a `lockedByUser` flag and a `merchant_rules` table.
5. **Currency discipline** (`lib/core/currency.dart`, `lib/ingestion/parser/currency_text.dart`, `amount_minor` columns).
   - *Borrow:* store integer minor units + ISO code on every amount; per-currency decimal digits (2, 0 for JPY/KRW/VND/IDR, 3 for KWD/BHD/OMR); home currency for totals; foreign rows excluded from totals until a converted amount exists (never guessed); converted amount only when the message states it or the user enters it; Indian lakh/crore grouping only for INR; shared-symbol resolution (`Rs`, `$`) by home currency.
   - *For us:* very relevant to multi-account + UPI. Keep `amountMinor: Long`, `currency: String`, `convertedMinor: Long?`.
6. **Grounded LLM validation patterns** (`lib/llm/fallback_parser.dart`, `ai_categorizer.dart`, `llm_json.dart`).
   - *Borrow:* strict JSON extraction tolerating fences/chatter; amount must literally appear in the message; implausible-amount cap; confidence below review threshold for AI-read rows; category names validated against the real DB list; direction/category-kind consistency; merchant rule only at high confidence and never overwriting user rules; provider errors leave work pending; idempotent batches; privacy toggles per AI feature (what leaves the device is explicit in the README table).
   - *For us:* our grounded AI helpers should use the same "validate every model number against the source" rule.
7. **Confirm-before-write agent tools** (`lib/llm/agent/finance_tools.dart`, `finance_agent.dart`, `assistant_controller.dart`).
   - *Borrow:* read-mostly tools over the local DB with JSON schemas; write tool returns a proposal, the UI asks the user, only then applies; step cap; one extra "answer now" turn; tool activity chips; no raw notification text in tool output.
   - *For us:* our assistant can expose `query_transactions`, `spending_summary`, `list_categories`, `list_accounts`, `find_recurring`, `recategorize(confirm)`.
8. **Tool-result budgeting for small context models** (`lib/llm/agent/tool_result_budget.dart`).
   - *Borrow:* keep `*_formatted` twins and drop raw numbers, drop nulls, cap rows by context size, add `*_omitted`, shrink longest list until it fits, never drop totals.
   - *For us:* if we run a small on-device model, this is directly applicable and easy in Kotlin.
9. **Budget pace + threshold alerts** (`lib/features/budgets/budget_math.dart`, `budget_providers.dart`, `budget_widgets.dart`).
   - *Borrow:* overall + per-category monthly budgets; warn at 80%, over at >100%; per-day allowance for remaining days; UTC date math; once-per-threshold-per-month alert ids persisted before sending; prune old months; budgets remember their currency and pause on switch.
   - *For us:* maps to our budgets/goals. The 80/100 ladder and "record before send" pattern are small but valuable.
10. **Recurring/subscription detector** (`lib/features/recurring/recurring_detector.dart`).
    - *Borrow:* group by merchant; median amount; ±20% band; cadence windows weekly/monthly/quarterly; ≥60% of gaps fit; stale cutoff; normalized monthly cost; overdue flag.
    - *For us:* a "subscriptions" analytics card and budget input.
11. **Amount input formatter for a custom keyboard** (`lib/ui/amount_field.dart` `AmountInputFormatter`, `amountInputText`, `parseAmountInput`).
    - *Borrow:* regroup as you type, digits limited by currency, one decimal point, leading zeros stripped, a max-whole-digit guard, selection always at end; `minor ↔ editable text` round trip.
    - *For us:* implement the equivalent in our custom numeric keyboard state machine; we already own the keyboard so this is easy and improves UX.
12. **Backup/restore design** (`lib/data/backup/data_export.dart`).
    - *Borrow:* raw table dump with format+formatVersion+schemaVersion+exportedAt; validate schema not newer, required tables, row shapes, ids; show a summary dialog; replace in a single transaction with deferred FKs; unknown columns dropped/missing defaulted so old backups restore; CSV with BOM/CRLF for Excel and a documented header.
    - *For us:* Room + JSON backup, or SQLite file copy; the validation/transaction semantics are the valuable part.
13. **Security posture** (`lib/data/db/db_encryption.dart`, `lib/core/security/app_lock.dart`, `MainActivity.kt`).
    - *Borrow:* SQLCipher with a keystore-held raw key; verify the key persisted before use; migrate plaintext safely with verification and rollback; never delete an unreadable DB (rename aside); disable cloud backup; FLAG_SECURE before first frame; app lock re-locks after 2 min; self-disable if the device loses its screen lock.
    - *For us:* we're Android/Kotlin, so SQLCipher + Android Keystore is natural. Note our app already has its own security decisions; borrow the failure-handling ideas, not necessarily the exact scheme.
14. **Testing practices** (`test/sms_parser_test.dart`, `parser_regressions_test.dart`, `ingestion_test.dart`, `llm_features_test.dart`, `data_export_test.dart`).
    - *Borrow:* masked real messages as fixtures; one test per bank template; explicit ignored-message group; regression file for every mis-parse; in-memory DB pipeline tests; fake LLM with scripted responses and request assertions; backup rejection tests asserting no mutation.
    - *For us:* JUnit + Robolectric/in-memory Room; a `NotificationParserTest` corpus per bank; golden dedup scenarios.

### Tier B — borrow UX patterns

15. **Needs-review workflow**: review banner on dashboard, badge on the Activity tab, "Needs review" filter, low-confidence panel with "Looks right", AI-read rows flagged. (`dashboard_screen.dart`, `home_shell.dart`, `activity_screen.dart`, `transaction_sheet.dart`)
16. **Explainable merge UI**: duplicate panel comparing the two candidates with "Keep both" / "Merge", plus source-evidence cards showing every message that produced the transaction. (`transaction_sheet.dart`, `_SourceCard`)
17. **Inspect log**: status chips (Ignored / Unreadable / Parsed / Merged), reason pill, message body, tap to copy for a bug report. (`messages_screen.dart`) For us: a "notification log" is the main debugging tool for parser coverage.
18. **Filter/search activity feed**: chips + fuzzy search across merchant/category/account/amount; day headers with daily totals. (`activity_screen.dart`)
19. **Dashboard composition**: gradient hero card with month spend + daily bar strip, budget card, donut with top-5 + "Everything else", recent list. (`dashboard_screen.dart`, `hero_card.dart`, `category_donut.dart`) Adapt to our analytics page.
20. **Transaction detail sheet**: info pills, category picker with "future transactions will use this", transfer toggle, delete-with-explanation.
21. **Onboarding**: hero visual, 3 value points, home-currency confirmation, import-range chips, connect source, skip. (`onboarding_screen.dart`) For us: notification-access permission explanation + currency + first import.
22. **Settings as source cards with parse stats**: parsed/merged/ignored/unreadable pills; Connect / Sync now / Inspect / Disconnect; data section with privacy statement and export/backup/restore/reset. (`settings_screen.dart`, `data_section.dart`)
23. **Empty states with gradient icon discs** and a next-step message. (`lib/ui/widgets.dart` `EmptyState`)
24. **Design tokens**: validated categorical palette (8 hues, fixed order, neutral catch-all), semantic income/expense aliases, tabular figures for money, dark-first theme. (`palette.dart`, `widgets.dart`)
25. **Month switcher + per-month stats** shared by dashboard and insights (`selectedMonthProvider`).

### Tier C — borrow only if/when we add on-device AI

26. **Device-aware model recommendation** (`model_catalog.dart`, `device_profile.dart`): RAM floor, low-RAM penalty, storage headroom, SoC/NPU match, backend choice, plain-language notes, and full-precision on GPU for digit accuracy.
27. **Single-slot priority scheduler with preemption + idle unload** (`on_device_scheduler.dart`): interactive before background, background yields, warm model reuse, timeout scaled by model size.
28. **Background AI policy** (`llm_providers.dart` `OnDeviceJobPolicy`): 6 h interval (30 min charging), 3 batches/run, only in foreground, yield to user, resume later, backoff on provider error.

### Tier D — do not borrow / not applicable

- SMS/READ_SMS/RECEIVE_SMS permissions and inbox scanning: our app captures **notifications**; keep notification-listener access only (our product rules prohibit SMS permissions).
- IMAP/Gmail email ingestion: out of scope unless we later want statement import.
- Flutter/Riverpod/drift/go_router specifics: stack-specific; only the architectural shape transfers.
- On-device LiteRT/`flutter_edge_ai`: different platform stack; borrow the policy, not the code.
- Branding/assets: GPL and brand-identified; do not copy.

---

## 11. Mapping summary: Pckt → our Android/Kotlin app

| Pckt concept | File(s) | Our equivalent |
|---|---|---|
| RawMessages evidence ledger | `lib/data/db/tables.dart`, `ingestion_service.dart` | `RawNotification` table (privacy-redacted per our rules), Inspect screen |
| SmsParser rules | `ingestion/parser/sms_parser.dart` | `NotificationParser` over NotificationListenerService data |
| Senders DLT directory | `ingestion/parser/senders.dart` | Bank/issuer identifier table keyed by package name/title fragments |
| DedupEngine | `ingestion/dedup/dedup_engine.dart` | `TransactionMatcher` over Room |
| MerchantRules + categoryLocked | `data/db/database.dart` | Learned merchant rules in our editor |
| Default categories/keywords | `data/seed/default_categories.dart` | India-first seed categories (re-authored) |
| Minor-unit money model | `core/currency.dart` | `Long amountMinor` + ISO code everywhere |
| LLM fallback validation | `llm/fallback_parser.dart` | Our AI helper's parse/validate layer |
| Agent tools + confirm | `llm/agent/*` | Assistant tools with confirmation |
| Budget math/alerts | `features/budgets/*` | Budgets/goals engine + local notifications |
| Recurring detector | `features/recurring/recurring_detector.dart` | Subscriptions analytics |
| Amount input formatter | `ui/amount_field.dart` | Our custom numeric keyboard |
| Backup/restore | `data/backup/data_export.dart` | Export/import feature |
| Encrypted DB/keystore | `data/db/db_encryption.dart` | SQLCipher + Android Keystore |
| Parser regression tests | `test/sms_parser_test.dart`, `parser_regressions_test.dart` | Kotlin parser corpus per bank |

---

## 12. File map of `lib/` (for follow-up reads)

```
lib/
  main.dart, app.dart, providers.dart
  core/ currency.dart format.dart notifications.dart secrets.dart
    security/app_lock.dart
    theme/ app_theme.dart category_icons.dart icons.dart palette.dart
  data/
    backup/data_export.dart
    db/ database.dart database.g.dart db_encryption.dart tables.dart
    seed/default_categories.dart
  ingestion/
    categorizer.dart ingestion_service.dart
    dedup/dedup_engine.dart
    email/ email_source.dart email_sync.dart email_text.dart gmail_api_source.dart imap_source.dart
    parser/ currency_text.dart email_parser.dart email_senders.dart parsed_txn.dart senders.dart sms_parser.dart text_utils.dart
    share/share_intake.dart
    sms/sms_source.dart
  llm/
    ai_categorizer.dart fallback_parser.dart llm_client.dart llm_config.dart llm_json.dart llm_providers.dart
    agent/ finance_agent.dart finance_tools.dart tool_result_budget.dart
    on_device/ device_profile.dart model_catalog.dart on_device_client.dart on_device_models.dart on_device_scheduler.dart
    providers/ anthropic_client.dart gemini_client.dart openai_client.dart
  features/
    stats.dart
    activity/ activity_screen.dart add_transaction_sheet.dart category_picker.dart conversion_sheet.dart edit_transaction_sheet.dart transaction_sheet.dart
    assistant/ assistant_controller.dart assistant_screen.dart chat_markdown.dart
    budgets/ budget_math.dart budget_providers.dart budget_widgets.dart budgets_screen.dart
    dashboard/ category_donut.dart dashboard_screen.dart hero_card.dart
    insights/insights_screen.dart
    lock/app_lock_gate.dart
    onboarding/onboarding_screen.dart
    recurring/ recurring_detector.dart recurring_screen.dart
    settings/ accounts_screen.dart categories_screen.dart currency_tile.dart data_section.dart email_connect_screen.dart email_source_card.dart llm_settings_screen.dart llm_status_card.dart manage_widgets.dart messages_screen.dart on_device_panel.dart security_card.dart settings_screen.dart sms_alerts_tile.dart
    shell/ home_shell.dart share_outcome.dart
  ui/ amount_field.dart brand_mark.dart currency_picker.dart widgets.dart
```

Native Android files worth reading if we pursue the SMS/notification side further:
`android/app/src/main/kotlin/com/pckt/pckt/MainActivity.kt` (MethodChannels `pckt/sms`, `pckt/device`, `pckt/share`, `pckt/security`; inbox query with `DATE > ?` ordered ascending; share/deep-link capture queue; device profile; FLAG_SECURE) and `SmsAlertReceiver.kt` (conservative native pre-detection: DLT header + bank map + `skip` regex + debit/credit regex + non-balance amount regex, then posts a notification; writes nothing).
# Cashiro (ritesh-kanwar/Cashiro) — Deep Repository Analysis

> Read-only analysis of the clone at `C:\Users\suraj\AppData\Local\Temp\opencode\repo-analysis\Cashiro`.
> No Gradle build or test was run. All paths below are relative to the repository root.

## 0. Repository metadata (verified from source)

| Fact | Value | Source |
|---|---|---|
| App name / package | Cashiro / `com.ritesh.cashiro` | `app/build.gradle.kts` |
| Version | `2.1.61-beta`, versionCode 94 | `app/build.gradle.kts` |
| Modules | `:app`, `:parser-core` | `settings.gradle.kts` |
| compileSdk / targetSdk / minSdk | 36 / 36 / 26 (Android 8.0+) | `app/build.gradle.kts` |
| Kotlin / AGP / KSP / Hilt | 2.3.0 / 8.13.2 / 2.3.0 / 2.58 | `gradle/libs.versions.toml`, root `build.gradle.kts` |
| Room database version | 62 (`CashiroDatabase`) | `app/src/main/java/com/ritesh/cashiro/data/database/CashiroDatabase.kt` |
| License | GNU AGPL v3.0 | `LICENSE` |
| Scale (source, excluding generated `bin/`) | app: 436 `.kt` files ≈ 100k lines; parser-core: 142 `.kt` files ≈ 19k lines | measured on clone |
| Bank parsers | 128 parser instances registered in the factory; 130+ concrete `*Parser.kt` classes | `parser-core/.../bank/BankParserFactory.kt` |
| Parser tests | 73 `.kt` test files under `parser-core/src/test` | measured |
| App unit tests | 20 `.kt` files under `app/src/test`; 1 instrumented example | measured |
| Room schema exports | `CashiroDatabase` 27–62 (36 JSON files), plus legacy `PennyWiseDatabase` 1–27 | `app/schemas/` |

The project is a fork/rebrand of **PennyWise AI** (`sarim2000/pennywiseai-tracker`): the README acknowledges it, and `app/schemas/com.pennywiseai.tracker.data.database.PennyWiseDatabase/` plus `DATABASE_NAME = "pennywise_database"` remain from the fork.

---

## 1. Project overview

**What it does** (`README.md`): an offline, privacy-first Android personal-finance tracker that turns bank/UPI **SMS** (and GPay/PhonePe **PDF** statements) into a transaction timeline with categories, accounts, budgets, subscriptions, analytics and an on-device AI assistant.

**Feature list** (README + settings/screens):
- SMS transaction capture (80+ banks, 14 countries per README; 128 parser entries in code) and PDF UPI statement import.
- Multi-account / multi-currency wallet, credit-card and bank-account ledger with running balances.
- Manual add/edit of transactions and subscriptions, transfers between accounts, "lend/borrow" (Khata) ledger with people, avatars, settle-up.
- Categories + subcategories, merchant→category mappings, category keyword auto-mapping.
- Budgets with period types, category limits, account scoping, history.
- Subscription/mandate detection from bank SMS, billing cycles, upcoming payments.
- Analytics (category/merchant breakdown, spending trend, charts).
- Rule engine (condition/action automation, blocking, templates, audit trail).
- On-device AI chat grounded in financial data (LiteRT-LM, Qwen 2.5).
- Backup/restore (ZIP+JSON), CSV export, Cashew app import, cloud backup (Google Drive / WebDAV, encrypted), outbound webhooks.
- App lock (biometric), multiple launcher icons, themed UI, widgets on home.

**Maturity**: beta (`2.1.61-beta`), published on F-Droid (`README.md` badge), 62 DB versions of history, very feature-rich but with visible churn: two SMS workers (legacy + optimized), duplicated `CompiledPatterns` in app and parser-core, TODOs for credit-card handling and hash collisions (`TODO.md`), leftover PennyWise schema folder. The README's store links/comments are partly stale.

**Module structure**:
```
Cashiro/
├── app/            # Android app (Compose UI, Room, Hilt, WorkManager, AI, backup, webhooks)
├── parser-core/    # Pure-JVM Kotlin module: SMS parsing engine + JUnit 5 tests (no Android deps)
├── docs/           # architecture.md, design.md, BANK_SUPPORT.md, database-migrations.md,
│                   # parser-test-standards.md, state-management.md, CONTRIBUTING_BANK_PARSERS.md, RELEASE.md
├── gradle/         # libs.versions.toml
├── scripts/        # release/version/translation/anonymization helpers
└── fastlane/       # store metadata
```

`parser-core/build.gradle.kts` is a plain `kotlin("jvm")` + `maven-publish` project; it is a deliberately Android-free, reusable library (`group = com.ritesh.cashiro`, `artifactId = parser-core`).

---

## 2. Architecture

### 2.1 Layering (`docs/architecture.md`)

MVVM + "Clean Architecture" + Unidirectional Data Flow:
- **Presentation**: Compose screens + `@HiltViewModel` ViewModels exposing `StateFlow` UI state (`AnalyticsState.kt`, `BudgetState.kt`, `TransactionsState.kt`, …).
- **Domain**: `domain/model` (rule model, lend/borrow models), `domain/service` (`RuleEngine`, `RuleTemplateService`, `LlmService`), `domain/repository` (`RuleRepository`), `domain/usecase` (thin orchestration: `AddTransactionUseCase`, `AddSubscriptionUseCase`, `ApplyRulesToPastTransactionsUseCase`, …), `domain/security` (`BiometricAuthManager`).
- **Data**: `data/database` (entities/DAOs/converters), `data/repository` (one repository per aggregate), `data/manager` (SMS processing), `data/parser/pdf`, `data/backup`, `data/cloud`, `data/currency`, `data/webhook`, `data/preferences` (DataStore), `data/service` (LLM impl, attachments).
- **DI**: Hilt modules in `di/` (`ApplicationModule`, `DatabaseModule`, `LlmModule`, `RuleModule`).
- **Workers/Receivers**: `worker/` (WorkManager with `@HiltWorker` + custom `WorkManagerInitializer`), `receiver/` (SMS broadcast, notification listener, boot/reminder/webhooks), `service/` (Quick Settings tiles).

### 2.2 Conventions observed
- One ViewModel per screen, each with a `*State.kt` data class; `_uiState = MutableStateFlow(...)` + `asStateFlow()`.
- Repositories are `@Singleton` and wrap DAOs; UI mostly consumes entities directly (no separate domain transaction model).
- Flows combined with `combine(...) { }.flatMapLatest { }` for filter-driven screens (`AnalyticsViewModel.kt`, `HomeViewModel.kt`).
- `stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initialValue)` everywhere (documented in `docs/state-management.md`).
- Typed Navigation Compose routes: `@Serializable` route classes in `presentation/navigation/CashiroDestinations.kt`; transitions centralized in `CashiroTransitions`.
- Dependencies are wired with constructor injection; receivers use Hilt `@EntryPoint` (`SmsBroadcastReceiver.SmsBroadcastReceiverEntryPoint`).
- Resources go through `res/values/strings.xml` (multi-language, Crowdin config present).

### 2.3 Notable architectural strengths
- **Parser isolation**: all bank parsing lives in a pure-JVM module with its own test harness and CI job (`.github/workflows/test.yml` runs `./gradlew :parser-core:test --continue`).
- **Single shared processing path**: `SmsTransactionProcessor` is reused by the broadcast receiver and the batch worker, so real-time and backfill behavior match.
- **Serialized DB writes**: the optimized worker parses in parallel but saves through one coroutine to avoid balance race conditions (`OptimizedSmsReaderWorker.processWithChannelPipeline`).
- **Auditability**: rule applications are persisted; balance entries carry `sourceType` (`TRANSACTION_CALCULATED`, `TRANSACTION_SMS_BALANCE`, `MANUAL`, `DELETE_REVERSAL`, …).

### 2.4 Weaknesses
- Legacy duplication: `SmsReaderWorker.kt` (909 lines) vs `OptimizedSmsReaderWorker.kt` (1117 lines) share most logic; app `core/CompiledPatterns.kt` duplicates parser-core's.
- `CashiroDatabase.kt` is 1133 lines mixing schema and many manual migrations; some migration bugs are visible in comments (orphaned index created then dropped in later migrations).
- Huge ViewModels (HomeViewModel 931 lines, AddViewModel 822 lines) and 1300-line mapping files (`CategoryMapping.kt`).
- No strict interface boundary between UI and Room entities.

---

## 3. Data model and persistence

### 3.1 Room database
`app/src/main/java/com/ritesh/cashiro/data/database/CashiroDatabase.kt` (`@Database(version = 62, exportSchema = true, autoMigrations = [...])`), 21 entities:

`TransactionEntity`, `SubscriptionEntity`, `ChatMessage`, `ChatSession`, `MerchantMappingEntity`, `CategoryEntity`, `AccountBalanceEntity`, `UnrecognizedSmsEntity`, `CardEntity`, `RuleEntity`, `RuleApplicationEntity`, `ExchangeRateEntity`, `SubcategoryEntity`, `BudgetEntity`, `BudgetCategoryLimitEntity`, `WebhookProfileEntity`, `WebhookLogEntity`, `WebhookCursorEntity`, `BankNotificationEntity`, `LendBorrowPersonEntity`, `LendBorrowTransactionEntity`.

### 3.2 Key entities

**`TransactionEntity`** (`data/database/entity/TransactionEntity.kt`) — 26 columns, unique index on `transaction_hash`:
```kotlin
@Entity(tableName = "transactions", indices = [Index(value = ["transaction_hash"], unique = true)])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: BigDecimal,
    val merchantName: String,
    val category: String,
    val subcategory: String? = null,
    val transactionType: TransactionType,
    val dateTime: LocalDateTime,
    val description: String? = null,
    val smsBody: String? = null,
    val bankName: String? = null,
    val smsSender: String? = null,
    val accountNumber: String? = null,
    val balanceAfter: BigDecimal? = null,
    @ColumnInfo(name = "transaction_hash", defaultValue = "") val transactionHash: String,
    val isRecurring: Boolean = false,
    @ColumnInfo(name = "is_deleted", defaultValue = "0") val isDeleted: Boolean = false,
    val createdAt: LocalDateTime = LocalDateTime.now(),
    val updatedAt: LocalDateTime = LocalDateTime.now(),
    @ColumnInfo(name = "currency", defaultValue = "INR") val currency: String = "INR",
    val fromAccount: String? = null, val toAccount: String? = null,
    val reference: String? = null, val billingCycle: String? = null,
    @ColumnInfo(name = "attachments", defaultValue = "") val attachments: String = "",
    @ColumnInfo(name = "is_sample", defaultValue = "0") val isSample: Boolean = false
)
enum class TransactionType(@StringRes val labelRes: Int) {
    INCOME, EXPENSE, CREDIT, TRANSFER, INVESTMENT, BALANCE_UPDATE, LENT, BORROWED
}
```
Notes worth borrowing: **soft delete** (`is_deleted`) doubles as a tombstone for dedup (a re-scanned deleted SMS is not re-inserted), **`is_sample`** for demo data that can be purged, **`updatedAt`** for merge-based backup restore, **`billing_cycle`** on the transaction for subscriptions.

**`AccountBalanceEntity`** — an append-only balance ledger per `(bankName, accountLast4)` with `balance`, `timestamp`, `transactionId`, `creditLimit`, `isCreditCard`, `smsSource`, `sourceType`, `currency`, `iconName`, `isWallet`, `color`. It is the "multi-account" backbone.

**`BudgetEntity`** (`entity/BudgetEntity.kt`):
```kotlin
@Entity(tableName = "budgets")
data class BudgetEntity(
    id, name, amount, year, month, currency = "INR", isActive = true, createdAt, updatedAt,
    startDate, endDate,
    periodType: BudgetPeriod = MONTHLY,         // CUSTOM, DAILY, WEEKLY, MONTHLY, YEARLY
    trackType: BudgetTrackType = ALL_TRANSACTIONS, // ADDED_ONLY vs ALL_TRANSACTIONS
    budgetType: BudgetType = EXPENSE,           // EXPENSE or SAVINGS
    accountIds: List<String> = emptyList(),     // "BankName:Last4"
    color: String = "#4CAF50",
    isSample: Boolean = false
)
```
`BudgetCategoryLimitEntity` has `budget_id` FK with `onDelete = CASCADE` and per-category `limit_amount`.

Other useful shapes:
- `MerchantMappingEntity` (`merchant_name` is the primary key → `category`).
- `RuleEntity` stores `conditions`/`actions` as JSON strings, indexed on `(priority, is_active)`.
- `RuleApplicationEntity` is an audit row (`rule_id`, `transaction_id`, `fields_modified` JSON, `applied_at`).
- `UnrecognizedSmsEntity` unique on `(sender, sms_body)`, with `reported`, `is_deleted`.
- `BankNotificationEntity` unique on `(package_name, notification_id)`, status `PENDING`/`PROCESSED`/`SKIPPED`/`FAILED`, error message, timestamps.
- `SubscriptionEntity`: merchant, amount, `next_payment_date`, `state` (`ACTIVE`/`HIDDEN`), bank, `umn` (mandate number), category, `sms_body`, currency, `billing_cycle`, `last_paid_date`.
- `CategoryEntity` keeps both current and `default_*` fields so system categories can be reset.

### 3.3 DAOs
- `TransactionDao.kt` (337 lines): Flow queries for lists, date ranges, currency/type-filtered queries, `LIKE '%' || :searchQuery || '%'` search over merchant/description/sms_body, top categories by usage, soft-delete by id/hash/list, `getTransactionByHash` (includes deleted), UPI dedup lookup `getTransactionsByReferenceAndAmount`, account-scoped queries that include incoming transfers (`transaction_type='TRANSFER' AND to_account = :accountLast4`), webhook delta query `getTransactionsUpdatedBetween`.
- `AccountBalanceDao.kt` (438 lines) contains the most valuable persistence logic: `insertTransactionBalance(...)` in a `@Transaction` computes the new balance (explicit SMS balance wins; otherwise previous balance ± amount), inserts, then `recalculateBalancesAfter(...)` walks forward through later rows, honoring explicit bank balances as authoritative anchors and cascading through manual entries (see §7.4).
- `SubscriptionDao`, `BudgetDao`, `RuleDao`, `MerchantMappingDao`, `BankNotificationDao`, `UnrecognizedSmsDao`, webhooks DAOs, etc.

### 3.4 Migrations
- Auto migrations plus manual specs (27→48 auto; 48→62 mostly manual), 36 exported schema JSONs committed.
- `docs/database-migrations.md` documents the policy: export schemas, test migrations, avoid destructive fallback in production.
- Real-world lessons embedded in `CashiroDatabase.kt` comments: table recreation for nullable-column changes (`MIGRATION_20_21`), deduplicating rows before creating a unique index (`MIGRATION_13_14`), dropping an index that was created but not declared on the entity (`MIGRATION_54_55`, `55_56`), normalizing legacy enum strings (`MIGRATION_48_49`), seed data migration (`MIGRATION_61_62` inserts the "Borrowed" income category).

### 3.5 Backup / export / import
- **Backup**: `data/backup/BackupExporter.kt` produces a ZIP (`backup.json` + `attachments/` + `avatars/` + `profile/`), with a **SHA-256 checksum over canonical JSON** embedded in the file, gson type adapters for `LocalDateTime`/`LocalDate`/`BigDecimal`, and privacy modes `FULL`, `MASKED` (smsBody redacted, account masked), `ANONYMOUS`. Metadata includes app version, DB version, device, stats, date range.
- **Restore**: `BackupImporter.kt` (850 lines) supports `REPLACE_ALL`, `MERGE`, `SELECTIVE` (a `SelectiveImportFilter` per entity type), migrates IDs (category → subcategory, transaction → rule applications, budget → category limits), and merges duplicates by natural keys (`transactionHash`, `bank_last4`, `merchant_amount`, `name_year_month`). Merge conflict heuristic: keep backup version when `backup.updatedAt > local.updatedAt`, or when local is an unedited scan (`updatedAt == dateTime`).
- **CSV**: `data/export/CsvExporter.kt` streams progress via `Flow<ExportResult>` and shares through `FileProvider`.
- **Cashew import**: `data/backup/CashewImporter.kt`, `CashewImportMapper.kt`, `CashewAttachmentImporter.kt` import another expense app's backup.
- **Cloud**: `data/cloud/` with `GoogleDriveStorageProvider`, `WebDavStorageProvider`, `BackupEncryptionEngine`, `CloudSyncEngine`, `CloudBackupWorker`; credentials in `CloudCredentialStore`.

---

## 4. Parsing engine (`parser-core`) — the most valuable part

### 4.1 Core types

**`parser-core/src/main/kotlin/com/ritesh/parser/core/ParsedTransaction.kt`**
```kotlin
data class ParsedTransaction(
    val amount: BigDecimal,
    val type: TransactionType,
    val merchant: String?,
    val reference: String?,
    val accountLast4: String?,
    val balance: BigDecimal?,
    val creditLimit: BigDecimal? = null,
    val smsBody: String,
    val sender: String,
    val timestamp: Long,
    val bankName: String,
    val transactionHash: String? = null,
    val isFromCard: Boolean = false,
    val currency: String = "INR",
    val fromAccount: String? = null,
    val toAccount: String? = null
) {
    fun generateTransactionId(): String {
        val normalizedAmount = amount.setScale(2, RoundingMode.HALF_UP)
        // Use SMS body hash for reliable deduplication across different timestamp sources
        // (BroadcastReceiver uses SC timestamp, ContentProvider uses device timestamp)
        val smsBodyHash = MessageDigest.getInstance("SHA-256")
            .digest(smsBody.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(16) // First 16 chars of SMS body hash
        val data = "$sender|$normalizedAmount|$smsBodyHash"
        return MessageDigest.getInstance("SHA-256").digest(data.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
```
This is a strong idea: the dedup key deliberately **excludes the timestamp** (the two ingestion paths produce different timestamps for the same SMS) and includes a truncated body hash.

**`TransactionType.kt`**: `INCOME, EXPENSE, CREDIT, TRANSFER, INVESTMENT, BALANCE_UPDATE`.
**`MandateInfo.kt`**: interface `{ amount, nextDeductionDate, merchant, umn, dateFormat = "dd/MM/yy" }` implemented per bank (HDFC, SBI, Federal, Indian Bank, generic).

### 4.2 `BankParser` base class (551 lines) — the template-method pipeline

`parser-core/.../bank/BankParser.kt`:
```kotlin
open fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? {
    if (smsBody.length > MAX_SMS_LENGTH) return null   // 5000 chars, ReDoS guard
    if (!isTransactionMessage(smsBody)) return null
    val amount = extractAmount(smsBody) ?: return null
    val type = extractTransactionType(smsBody) ?: return null
    val availableLimit = if (type == TransactionType.CREDIT) extractAvailableLimit(smsBody) else null
    val rawAccountLast4 = extractAccountLast4(smsBody)
    val safeAccountLast4 = rawAccountLast4?.let { extractLast4Digits(it) } ?: rawAccountLast4
    return ParsedTransaction(
        amount = amount, type = type,
        merchant = extractMerchant(smsBody, sender),
        reference = extractReference(smsBody),
        accountLast4 = safeAccountLast4,
        balance = extractBalance(smsBody),
        creditLimit = availableLimit,
        smsBody = smsBody, sender = sender, timestamp = timestamp,
        bankName = getBankName(), isFromCard = detectIsCard(smsBody), currency = getCurrency()
    )
}
```
Overridable hooks: `isTransactionMessage`, `extractAmount`, `extractTransactionType`, `isInvestmentTransaction`, `extractMerchant`, `extractReference`, `extractAccountLast4`, `isValidAccountLast4`, `extractBalance`, `extractAvailableLimit`, `detectIsCard`, `cleanMerchantName`, `isValidMerchantName`, `isBalanceUpdateNotification`, `parseBalanceUpdate`.

Shared helpers worth noting:
- `extractLast4Digits(raw)` → digits only, last 4, null if < 3.
- `isValidAccountLast4(last4, matchedText, fullMessage)` rejects numbers that are dates (`04/11/2025`), or a year in date context unless preceded by `A/c|Account|Acct` within 25 chars. This is a real-world bug fix worth copying conceptually.
- `isInvestmentTransaction(lower)` keyword list (clearing corporations, NACH/ACH/ECS, Groww/Zerodha/…, SIP/ELSS/IPO, NSE/BSE/CDSL/NSDL).
- `detectIsCard(message)` first excludes account patterns (`a/c`, `account`, `savings a/c`, …) then checks card patterns (`card ending`, `card xx`, `debit card`, …).
- `isValidMerchantName`: length ≥ 2, has a letter, not a stop-word (`USING`, `VIA`, …), not all digits, not containing `@`.

### 4.3 `CompiledPatterns` (shared regex catalogue)

`parser-core/.../CompiledPatterns.kt`:
```kotlin
object Amount {
    val RS_PATTERN  = Regex("""Rs\.?\s*([0-9,]+(?:\.\d{2})?)""", IGNORE_CASE)
    val INR_PATTERN = Regex("""INR\s*([0-9,]+(?:\.\d{2})?)""", IGNORE_CASE)
    val RUPEE_SYMBOL_PATTERN = Regex("""₹\s*([0-9,]+(?:\.\d{2})?)""")
}
object Account {
    val AC_WITH_MASK = Regex("""(?:A/c|Account|Acct)(?:\s+No)?\.?\s+(?:[Xx\*]*\**)?(\d+)""", IGNORE_CASE)
}
object Balance {
    val AVL_BAL_RS = Regex("""(?:Bal|Balance|Avl Bal|Available Balance)[:\s]+Rs\.?\s*([0-9,]+(?:\.\d{2})?)""", IGNORE_CASE)
    // + INR / ₹ / no-currency variants, Updated/Remaining Balance variants
}
object Merchant {
    val TO_PATTERN   = Regex("""to\s+([^\.\n]+?)(?:\s+on|\s+at|\s+Ref|\s+UPI)""", IGNORE_CASE)
    val FROM_PATTERN = Regex("""from\s+([^\.\n]+?)(?:\s+on|\s+at|\s+Ref|\s+UPI)""", IGNORE_CASE)
    val AT_PATTERN   = Regex("""at\s+([^\.\n]+?)(?:\s+on|\s+Ref)""", IGNORE_CASE)
    val FOR_PATTERN  = Regex("""for\s+([^\.\n]+?)(?:\s+on|\s+at|\s+Ref)""", IGNORE_CASE)
}
object Cleaning {
    val TRAILING_PARENTHESES = Regex("""\s*\(.*?\)\s*$""")
    val REF_NUMBER_SUFFIX = Regex("""\s+Ref\s+No.*""", IGNORE_CASE)
    val DATE_SUFFIX  = Regex("""\s+on\s+\d{2}.*""")
    val UPI_SUFFIX   = Regex("""\s+UPI.*""", IGNORE_CASE)
    val TIME_SUFFIX  = Regex("""\s+at\s+\d{2}:\d{2}.*""")
    val PVT_LTD = Regex("""(\s+PVT\.?\s*LTD\.?|\s+PRIVATE\s+LIMITED)$""", IGNORE_CASE)
    val LTD = Regex("""(\s+LTD\.?|\s+LIMITED)$""", IGNORE_CASE)
}
object HDFC {
    val DLT_PATTERNS = listOf(Regex("^[A-Z]{2}-HDFCBK.*$"), Regex("^[A-Z]{2}-HDFC.*$"),
                              Regex("^HDFC-[A-Z]+$"), Regex("^[A-Z]{2}-HDFCB.*$"))
    val SALARY_PATTERN = Regex("""for\s+[^-]+-[^-]+-[^-]+\s+[A-Z]+\s+SALARY-([^\.\n]+)""", IGNORE_CASE)
    val INFO_PATTERN = Regex("""Info:\s*(?:UPI/)?([^/\.\n]+?)(?:/|$)""", IGNORE_CASE)
    val VPA_WITH_NAME = Regex("""VPA\s+[^@\s]+@[^\s]+\s*\(([^)]+)\)""", IGNORE_CASE)
    val VPA_PATTERN = Regex("""VPA\s+([^@\s]+)@""", IGNORE_CASE)
    val UPI_REF_NO = Regex("""UPI\s+Ref\s+No\s+(\d{12})""", IGNORE_CASE)
    val AMOUNT_WILL_DEDUCT = Regex("""Rs\.?\s*([0-9,]+(?:\.\d{2})?)\s+will\s+be\s+deducted""", IGNORE_CASE)
    val UMN_PATTERN = Regex("""UMN\s+([a-zA-Z0-9@]+)""", IGNORE_CASE)
}
```

### 4.4 `SmsFilter` pre-scan (`SmsFilter.kt`)

Rejects OTP (`otp`, `one time password`, `verification code`), promotional (`offer`, `discount`, `cashback offer`, `win `), payment requests (`has requested`, `payment request`, `collect request`, `requesting payment`, `requests rs`, `ignore if already paid`), merchant acknowledgements (`have received payment`), due/reminder messages (`is due`, `min amount due`, `minimum amount due`, `in arrears`, `is overdue`, `ignore if paid`, `pls pay` + `min of`); then requires a transaction keyword (`debited`, `credited`, `withdrawn`, `deposited`, `spent`, `received`, `transferred`, `paid`, `credit`, `debit`). `TestSmsFilter.kt` shows the corpus used to validate this.

### 4.5 Factory / registry

`BankParserFactory.kt` is a plain ordered `listOf(...)` of **128 parsers**; order is priority. Comments explain ordering constraints, e.g. `HDFCMutualFundParser()` must precede `HDFCBankParser()` because HDFC's DLT pattern is broad, and `MPesaTanzaniaParser()` before the Kenya `MPESAParser()`. API:
```kotlin
fun getParser(sender: String): BankParser?          = parsers.firstOrNull { it.canHandle(sender) }
fun getParsers(sender: String): List<BankParser>    = parsers.filter { it.canHandle(sender) }
fun getParserByName(bankName: String): BankParser?
fun isKnownBankSender(sender: String): Boolean
```
Callers use `getParsers(sender).firstNotNullOfOrNull { it.parse(...) }` so multiple parsers for one sender can be tried until one succeeds (content decides).
`BankParserRegistry` is a small injectable wrapper over the same idea (currently barely used).

Base classes: `BaseIndianBankParser` (INR, mandate helpers `isEMandateNotification`/`isFutureDebitNotification`/`parseMandateSubscription`, generic balance-update detection `isBalanceUpdateNotification`/`parseBalanceUpdate`, month-abbreviation helper), `BaseIranianBankParser`, `BaseThailandBankParser`.

### 4.6 Parser anatomy (representative examples)

**HDFC** (`HDFCBankParser.kt`, 705 lines): `canHandle` matches `HDFCBK/HDFCBANK/HDFC/HDFCB` plus DLT regexes. `extractMerchant` is a long ordered chain of message-shape checks: card debit (`From HDFC Bank Card ... At ... On ...` via indexOf/substring), ATM location, credit-card `at ... by UPI`, salary (`SALARY-COMPANY`), `Info: UPI/merchant/...`, VPA `(Merchant Name)`, `spent on Card`, `debited for`, UPI Mandate `To ...`, `Sent Rs ... To ... On dd/MM/yy`, `towards ...`, `For: ...`, future debit `for ... will be debited`, then generic. Type extraction distinguishes credit card (`block cc`, `block pcc`, `spent on card` without `block dc`) from debit, and treats credit-card bill payments as `EXPENSE`. It also overrides `isTransactionMessage` to drop bill alerts, payment requests and CC payment confirmations, and implements E-mandate parsing + balance-update parsing (`is INR 12,678.00`, `as on yesterday:21-AUG-25`).

**SBI** (`SBIBankParser.kt`, 826 lines): DLT patterns `^[A-Z]{2}-SBIBK-S$`, `^[A-Z]{2}-SBIBK-[TPG]$`; credit-card handling when sender contains `SBICRD` (`ending with 1234`, `spent on`, BBPS); many amount patterns (`has credit for X of Rs`, `has a credit by`, `Credited INR`, `debit by transfer of`, `transaction number N for Rs`, `Yono Cash Rs`, ...); a full UPI-mandate flow (`isUPIMandateNotification`, `parseUPIMandateSubscription`, `UPIMandateInfo : MandateInfo`); and CC statement anchoring (`statement is generated` + `Total Amount Due` → balance anchor with `isCreditCard = true`).

**Federal** (`FederalBankParser.kt`, 612 lines): DLT `^[A-Z]{2}-FEDBNK-S$` etc.; `detectIsCard` with explicit exclusions (`via upi`, `to vpa`, `atm`, IMPS/NEFT/RTGS); `parseUPIMerchant(vpa)` maps VPA prefixes to brand names (`swiggy`→Swiggy, `razorpay`→Online Payment, numeric VPA→Individual); e-mandate creation/declined detection and `EMandateInfo` with `dateFormat = "dd-MM-yyyy"`.

**International**: 130+ parsers cover UAE (FAB, ADCB, Emirates NBD, Mashreq), US (Citi, Chase, Discover, Navy Federal, Schwab), Nepal, Thailand (`BaseThailandBankParser`, Buddhist-era handling in individual parsers), Ethiopia (`Telebirr`), Tanzania/Kenya mobile money, Nigeria, Iran (Persian numerals/`BaseIranianBankParser`), Pakistan, Saudi (Arabic), France (BPCE comma decimal amounts), Belarus, Colombia, Germany, Turkey. This is a broad multi-language, multi-format corpus.

### 4.7 Parsing-relevant app-side logic (beyond parser-core)
- `data/mapper/ParsedTransactionMapper.kt`: `ParsedTransaction.toEntity()` maps parser type → Room enum, normalizes all-caps merchant to Title Case, derives category (`determineCategory`: income keywords salary/refund/cashback/interest/dividend, else `CategoryMapping.getCategory(merchant)`), uses `transactionHash` or `generateTransactionId()`, sets `updatedAt = dateTime` for fresh scans (used later by backup merge).
- `data/manager/TransactionDeduplication.kt` (full file quoted in §7.2).
- `data/manager/SmsTransactionProcessor.kt` (orchestrator: parse → dedup → merchant mapping → rule engine (block/evaluate) → subscription matching → account resolution → insert → rule applications → balance processing).
- Unrecognized SMS capture (only senders ending `-T`/`-S`, and only if `SmsFilter.isTransactionMessage`).

---

## 5. Notification capture

### 5.1 Permissions (`app/src/main/AndroidManifest.xml`)
```xml
<uses-permission android:name="android.permission.READ_SMS" />
<uses-permission android:name="android.permission.RECEIVE_SMS" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.SCHEDULE_EXACT_ALARM" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<uses-permission android:name="android.permission.INTERNET" />          <!-- AI model download -->
<uses-permission android:name="android.permission.USE_BIOMETRIC" />
<uses-permission android:name="com.google.android.gms.permission.AD_ID" tools:node="remove" />
```
`android:allowBackup="false"`, data-extraction rules, FileProvider for CSV, `SMS_RECEIVED` receiver with `android:permission="android.permission.BROADCAST_SMS"` and priority 999, Quick Settings tile services, and:
```xml
<service android:name=".receiver.BankNotificationListenerService" android:exported="true"
         android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
    <intent-filter><action android:name="android.service.notification.NotificationListenerService" /></intent-filter>
</service>
```
(This app takes `READ_SMS`/`RECEIVE_SMS`; our app deliberately does not.)

### 5.2 SMS broadcast receiver
`receiver/SmsBroadcastReceiver.kt`: groups multipart messages by sender, concatenates bodies, keeps the earliest timestamp, obtains dependencies via Hilt `@EntryPoint` (`EntryPointAccessors.fromApplication`), calls `SmsTransactionProcessor.processAndSaveTransaction`, then (when app is in background) posts a notification with the amount/merchant, category and bank, plus up to 3 quick-action buttons for the user's top categories (from `getTopCategoriesByUsage(3)`) handled by `NotificationActionReceiver`.

### 5.3 Bank push-notification listener
`receiver/BankNotificationListenerService.kt` (`NotificationListenerService`) + `receiver/BankNotificationConfig.kt`:
```kotlin
private val packageToAlias = mapOf(
    "com.avanza.ambitwizfbl" to "FaysalBank",
    "finansbank.enpara" to "Enpara",
    "com.enparabank.retail" to "Enpara"
)
fun extractMessage(notification: Notification): String? =
    extras.getString("android.text") ?: extras.getString("android.title")
    ?: extras.getString("android.subText") ?: extras.getString("android.infoText")
    ?: extras.getString("android.bigText") ?: /* CharSequence variants */
```
The listener is package-allowlisted, extracts text, inserts a `BankNotificationEntity` (unique per package+notification id so re-posts dedupe), processes it synchronously through the same SMS processor, and marks it processed/skipped/failed. `worker/BankNotificationRetryWorker.kt` retries `PENDING` rows in batches of 20 (`Result.retry()` when all failed).

### 5.4 Batch scan
`data/manager/SmsScanManager.kt` enqueues `OptimizedSmsReaderWorker` as unique work (`ExistingWorkPolicy.REPLACE`).
`worker/OptimizedSmsReaderWorker.kt`:
- Scan window: if no previous scan / period increased / all-time mode → go back `smsScanMonths` (or 10 years); else incremental from `max(min(lastScanTimestamp, now-3days), periodLimit)`; stores `lastScanTimestamp`/`lastScanPeriod` in DataStore.
- Queries `Telephony.Sms.CONTENT_URI` inbox only, oldest first; also reads RCS-over-MMS (`content://mms`, `tr_id` starting with `proto:`, base64 protobuf sender extraction, JSON rich-card text extraction) but **only** from recognized financial senders (PNB, Department of Post/`DOPBNK`).
- Skips promotional/government senders (`-P`, `-G`) unless a known bank; stores unknown `-T`/`-S` financial messages in `unrecognized_sms`.
- 3-stage pipeline: feed channel → N parse coroutines → **single save coroutine** (serial DB writes prevent balance races), plus a progress job reporting totals/processed/parsed/saved/ETA via `setProgress`.
- `BalanceUpdateProcessor` and `SmsTransactionProcessor` handle balance entries and all downstream side-effects.

### 5.5 Privacy handling
- `utils/PiiRedactor.kt`:
```kotlin
private val EMAIL_REGEX = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
private val UPI_REGEX   = Regex("[a-zA-Z0-9._-]+@[a-zA-Z]{2,}")
private val DIGITS_REGEX = Regex("\\b\\d{3,18}\\b")
private val REF_REGEX   = Regex("\\b(?=[A-Za-z]*\\d)(?=\\d*[A-Za-z])[A-Za-z\\d]{8,24}\\b")
fun redact(input: String?) = input?.replace(EMAIL_REGEX, "[EMAIL]")?.replace(UPI_REGEX, "[UPI]")
    ?.replace(REF_REGEX, "[REF]")?.replace(DIGITS_REGEX, "[MASKED]") ?: ""
```
- Logging discipline: parser debug logs are gated by `BuildConfig.DEBUG` because `Log.e` is not stripped in release (see comments in `OptimizedSmsReaderWorker.parseMessage` and `PdfStatementParser`).
- `PRIVACY.md`: all processing on-device, no analytics/crash reporting/ads, Internet only for model download/updates.
- Trade-off to note: raw `smsBody` is persisted on `TransactionEntity`, `SubscriptionEntity` and `AccountBalanceEntity.smsSource` (truncated). Our notification-only capture can avoid storing raw text entirely.

---

## 6. UI/UX

### 6.1 Navigation and screens
Typed routes in `presentation/navigation/CashiroDestinations.kt`: `AppLock`, `OnBoarding`, `Home`, `Transactions(...)`, `Settings`, `CurrencySettings`, `Subscriptions`, `Categories`, `Analytics`, `Chat`, `TransactionDetail(id)`, `AddTransaction(initialTab, subscriptionId, type)`, `AccountDetail(bankName, accountLast4)`, `UnrecognizedSms`, `Rules`, `CreateRule(ruleId)`, `Appearance`, `ManageAccounts`, `Profile`, `Contacts(personId)`, `SmsSettings`, `DataPrivacy`, `CloudBackup`, `NotificationSettings`, `Webhooks`, `WebhookEditor`, `Budgets`, `BudgetDetail`, `BudgetHistory`, `About`, `Licenses`, `LendBorrow`, `PersonDetail`.
Bottom navigation is shown only for `Home`, `Analytics`, `Transactions` (`BOTTOM_NAV_ROUTES`). Transitions are centralized (`CashiroTransitions`: horizontal slide for sub-screens, FAB scale for add, shared-element for detail).

### 6.2 Home dashboard
`features/home/HomeScreen.kt` + `HomeViewModel.kt`: greeting/profile header, **net-worth summary first**, then reorderable/hideable widget list (`HomeWidget` enum persisted as order + hidden set in DataStore, with debounced saves). Widgets: account carousel, credit cards, budget carousel, balance chart, 26-week transaction heatmap, upcoming subscriptions, recent transactions (with undo-delete snackbar), spend breakdown for current/last month/year by currency. Everything reacts to the selected currency and converts on the fly.

### 6.3 Add/Edit editor
`features/add/AddScreen.kt`, `AddViewModel.kt` with two tabs and separate state classes (`TransactionUiState`, `SubscriptionUiState`), per-field errors, `isValid`, transfer source/target validation, loan person linking (`selectedPersonId`, `dueDate`), attachments, custom billing cycle (`custom_<count>_<unit>_<endDate>`).
`features/add/AmountInput.kt`: animated amount counter (`animateFloatAsState` spring, dynamic font size 50 → 14 sp based on length, thousands separators, trailing-zero trimming).
`features/accounts/NumberPad.kt`: custom numeric keypad with **an inline expression evaluator** (recursive-descent `SimpleMathEvaluator` supporting `+ - * / % ( )`), buttons `AC ( ) % / 7 8 9 * 4 5 6 - 1 2 3 + 0 . ⌫ =`, live result preview, bank/account chip, done button. This is directly relevant to our custom numeric keyboard.

### 6.4 Transactions
List (`TransactionsScreen.kt`) with search, filter bottom sheet (`TransactionsFilterBottomSheet.kt`), selection mode + batch edit (`BatchEditTransactionsBottomSheet.kt`), grouped list items, swipe/long-press actions, shared-element transition to detail (`TransactionDetailScreen.kt`/`ViewModel`), attachments, account/merchant/category editing with "apply to all transactions from this merchant" affordances (`updateCategoryForMerchant`, `updateCategoryAndSubcategoryForMerchantContains`).

### 6.5 Transaction row design
`presentation/ui/components/TransactionItem.kt` (501 lines): brand icon via fallback chain (brand → subcategory → category → account → miscellaneous, see `CategoryMapping.IconProvider`), amount colored by type (income/expense/credit/transfer/investment color tokens for light/dark), subtitle tags (`date` with a deterministic per-date color, category, recurring, balance-after, description/attachment indicators), converted amount line (`≈ ...`), selection checkbox, shared-element keyed icon, list-item shape grouping.

### 6.6 Analytics
`features/analytics/`: filter state (`TimePeriod` THIS_MONTH/LAST_MONTH/CURRENT_FY/ALL/CUSTOM + `TransactionTypeFilter` set + currency), custom date range persisted in `SavedStateHandle` as epoch days. Output: total spending, category breakdown with percentages, top 10 merchants (primary category/subcategory, account icon, subscription flag), average, top category, spending trend aggregated by day/month/year depending on period, charts (`AnalyticsCharts.kt` using Compose Charts), summary card.

### 6.7 Budgets
`features/budgets/`: list, detail, history; edit sheet with period type, track type, budget type (expense/savings), account multi-select, color, category limits. `BudgetWithSpending` exposes computed `remaining`, `percentUsed`, `isOverBudget`, `spendingPerDay`, `recommendedDailySpending` (the last is a nice "budget coaching" touch).

### 6.8 Settings
`features/settings/`: appearance (theme style, accent, AMOLED, font, blur), notifications, currency, SMS settings (scan period dialog, unrecognized messages entry), data & privacy (backup/restore, PDF import, CSV export, app lock, cloud backup), rules, webhooks, developer options, about/licenses.

### 6.9 Design system (`docs/design.md`)
Material 3 with dynamic color (Android 12+), custom light/dark schemes, 8dp spacing scale, type scale, shape scale (4/8/12/16/28), semantic colors for income/expense/credit/transfer/investment, empty-state guidance, motion tokens, accessibility (48dp targets, content descriptions, WCAG AA), responsive breakpoints (compact/medium/expanded) with NavigationRail on tablets. Implementation adds Material 3 Expressive APIs, Haze blur, a large custom icon set (`presentation/ui/icons`, `Iconax`), and grouped-list shapes (`ListItemPosition.toShape()`).

---

## 7. "Smart" features

### 7.1 Rule engine
Model (`domain/model/rule/`):
```kotlin
@Serializable data class RuleCondition(field: TransactionField, operator: ConditionOperator,
                                       value: String, logicalOperator: LogicalOperator = AND)
enum class TransactionField { AMOUNT, TYPE, CATEGORY, MERCHANT, NARRATION, SMS_TEXT, BANK_NAME, SUBCATEGORY }
enum class ConditionOperator { EQUALS, NOT_EQUALS, CONTAINS, NOT_CONTAINS, STARTS_WITH, ENDS_WITH,
    LESS_THAN, GREATER_THAN, LESS_THAN_OR_EQUAL, GREATER_THAN_OR_EQUAL, IN, NOT_IN,
    REGEX_MATCHES, IS_EMPTY, IS_NOT_EMPTY }
@Serializable data class RuleAction(field: TransactionField, actionType: ActionType, value: String)
enum class ActionType { SET, APPEND, PREPEND, CLEAR, ADD_TAG, REMOVE_TAG, BLOCK }
data class TransactionRule(id, name, description, priority = 100, conditions, actions,
                           isActive, isSystemTemplate, createdAt, updatedAt)
```
`RuleEngine.kt` evaluates rules sorted by priority, ANDs all conditions (the `logicalOperator` field exists in the model but the engine explicitly does "KISS: Simply AND all conditions"), applies actions sequentially with per-field modification records, and supports pre-filtering by transaction type and `shouldBlockTransaction`. Actions on `SUBCATEGORY` auto-resolve the parent category. `RuleTemplateService.kt` ships ready-made (inactive) templates: UPI cashback, salary, rent, investment, EMI, transfer, subscription, fuel, healthcare. `RuleApplicationEntity` records every applied rule for audit/undo UI.

### 7.2 Dedup and reconciliation
`TransactionDeduplication.kt`:
```kotlin
private val upiReferencePattern = Regex("""\d{12}""")
val UPI_DUPLICATE_WINDOW: Duration = Duration.ofMinutes(3)
fun hasUpiReference(t) = t.reference?.let { upiReferencePattern.matches(it) } == true
fun isSameUpiTransaction(existing, incoming, window = UPI_DUPLICATE_WINDOW): Boolean =
    existing.reference == incoming.reference && existing.transactionType == incoming.transactionType &&
    existing.amount.compareTo(incoming.amount) == 0 &&
    Duration.between(existing.dateTime, incoming.dateTime).abs() <= window
fun shouldReplaceWithIncoming(existing, incoming): Boolean {
    // prefer SBI-sourced copy, then the copy that carries a bank-reported balance
}
```
Flow in `SmsTransactionProcessor.saveParsedTransaction`: hash tombstone check (`PreviouslyDeleted` vs `HashDuplicate`) → UPI 3-minute window (replace weaker copy or reject) → merchant mapping → rules (block/evaluate) → subscription match → account resolution → insert (`OnConflictStrategy.IGNORE` returns -1 on duplicate) → save rule applications → balance processing.

### 7.3 Subscriptions / mandates
`SubscriptionRepository.kt`: per-bank mandate parsers produce a common `MandateInfo`; `createOrUpdateFromMandate` identifies existing rows by `umn` (mandate number) or merchant+amount, parses the next deduction date with the bank's date format, and **reactivates hidden subscriptions** only when the new date is later than the stored one and in the future. On a matching charge it advances `nextPaymentDate` and marks the transaction `isRecurring`. Matching tolerates ±5% amount difference (`areAmountsEqual`). `SubscriptionUtils.kt` handles billing cycles (`weekly/quarterly/semi-annual/annual/custom_N_unit_endDate`) with `monthlyEquivalent` and `calculateNextPaymentDate` (advances until in the future).

### 7.4 Balance ledger and reconciliation
`AccountBalanceDao.insertTransactionBalance` (see §3.3) computes:
```kotlin
val newBalance = explicitBalance ?: calculateTransactionBalance(
    currentBalance = previousForBalance?.balance ?: BigDecimal.ZERO,
    amount, transactionType, isCreditCard)
// credit card: INCOME decreases outstanding; other types increase it
```
then `recalculateBalancesAfter` cascades:
- `MANUAL` rows are not hard stops (updated in place with the running delta),
- explicit SMS balances are authoritative anchors (stop),
- calculated rows are recomputed (`currentBalance ± amount`), deletes/undo inserted as `DELETE_REVERSAL`/`UNDO_REVERSAL` snapshots.
Deleting a transaction inserts a reversal balance row (`DELETE_REVERSAL`), undo inserts `UNDO_REVERSAL` (`TransactionRepository.reverseBalanceForDeletion` / `applyBalanceForTransaction`). This is a well-thought-out design for "bank SMS gives a balance sometimes" reality.

### 7.5 Categorization
- User merchant mappings (`MerchantMappingEntity`) take precedence.
- Keyword auto-categorization (`presentation/common/icons/CategoryMapping.kt`, 1314 lines): ordered `RULES` list (Tax, Hidden Charges, Credit Bill, Food & Drinks, Groceries, Transport, Shopping, Bill, Entertainment, Medical, Investment, Business, Personal, Children, Top-up, Fitness, Insurance, Travel), each with include/exclude keyword sets; single-word keywords match with word boundaries via cached regex; first matching rule wins; fallback `Miscellaneous`.
- Income-specific category derivation in `ParsedTransactionMapper.determineCategory`.

### 7.6 AI (on-device)
- `domain/service/LlmService.kt`: `initialize`, `generateResponse`, `generateResponseStream`, `reset`, `resetConversation`, `isInitialized`.
- `data/service/LiteRtLmServiceImpl.kt`: LiteRT-LM engine; tries GPU (OpenCL) then CPU, catching `Throwable` (JNI/`UnsatisfiedLinkError`/OOM); sampler `topK=10, topP=0.95, temperature=0.3` for factual output; streaming via `Conversation.sendMessageAsync` Flow of `Content.Text`.
- `data/repository/AiContextRepository.kt`: gathers context in parallel (`async`): month summary, recent 14-day transactions, active subscriptions, top categories, quick stats (daily average, largest expense, most frequent merchant), budgets, account balances, category tree.
- `data/repository/LlmRepository.kt`: builds the **grounded system prompt** ("Answer only from the data below. Never guess or invent numbers.") with currency rules, chat history, and a reset-per-turn strategy:
```kotlin
// reset the Conversation (wipes KV-cache) then send one combined prompt
// to avoid history duplication that caused hallucination loops
llmService.resetConversation()
llmService.generateResponseStream(fullPrompt)
```
- Chat UX (`ChatViewModel.kt`): sessions persisted in Room, streaming partial response, stop generation, edit message (deletes following messages and re-sends), regenerate, token/context usage stats (`TokenUtils.estimateTokens`, max 4096), model download states and friendly error mapping (`ChatErrorMapper`).

### 7.7 PDF statement import
`data/parser/pdf/PdfStatementParser.kt`: `interface PdfStatementParser { canHandle(text); parse(text) }`, implementations `GPayPdfParser` and `PhonePePdfParser`. Strategy: detect app by header strings, find all date-time matches, split the text into rows between matches, then per row extract amount (`(?:₹|Rs\.?)\s*([0-9,]+(?:\.\d+)?)`), merchant (`Paid to|Received from|...` non-greedy until an ID/amount marker), bank + last4, UPI/UTR reference, and type; reconstruct a synthetic SMS body so the rest of the pipeline treats it like an SMS. Date parsing tries a list of 10 `DateTimeFormatter` patterns and normalizes "Sept"→"Sep", weird separators and AM/PM case.

### 7.8 Other smart features
- Currency conversion service with exchange-rate cache and `rateChangeTrigger` Flow so all screens recompute.
- Webhooks: outbound sync of transactions to a user URL with profiles, headers, schedules, cursor, logs, exponential backoff, HMAC-ish header encoding (`WebhookHeaderEncoder`), validation.
- Cloud backup with encryption engine.
- App lock with biometric.
- Quick Settings tiles to add transaction/subscription/transfer.

---

## 8. Testing

- **parser-core (the strong part)**: JUnit 5 with `ParserTestUtils` (`parser-core/src/test/kotlin/com/ritesh/parser/core/test/ParserTestUtils.kt`). Data classes `ExpectedTransaction`, `ParserTestCase`, `SimpleTestCase`, `TestResult`, `TestSuiteResult`; helpers `runTestSuite(parser, cases, handleCases)` and `runFactoryTestSuite(cases)` return JUnit `DynamicTest`s and use `assertAll` so every field mismatch is reported. 73 test files including per-bank tests (`HDFCBankParserTest`, `SBIBankParserTest`, `ICICIBankParserTest`, `FederalBankParserTest`, `MPESAParserTest`, `ThailandBankParsersTest`, …), factory smoke tests, `TestSmsFilter`, and an anonymized XML SMS fixture `src/test/resources/fab_sms_test_data_anonymized.xml` (with `XMLTestUtils.kt` / `scripts/verify_anon_smsxml.py`).
- Standards documented in `docs/parser-test-standards.md`; CI in `.github/workflows/test.yml` runs `:parser-core:test --continue` and uploads results.
- **app**: 20 unit test files, e.g. `PdfStatementParserTest`, `AccountBalanceRepositoryTest`, `AddTransactionUseCaseTest`, `CreditBalanceCalculationTest`, `SubscriptionUtilsMonthlyEquivalentTest`, `CategoryMappingTest`, `IconStabilityTest`, `ChatErrorMapperTest`, webhook tests. One instrumented example (`ExampleInstrumentedTest`). Room schema exports + `androidx.room:room-testing` dependency enable migration testing, though no migration tests are visible.
- **Gaps**: no Compose UI tests of real screens, almost no ViewModel tests, no DAO tests for most DAOs, no end-to-end SMS processing tests.

---

## 9. Dependencies and notable libraries

From `gradle/libs.versions.toml` and module build files:

| Area | Libraries |
|---|---|
| Build | AGP 8.13.2, Kotlin 2.3.0, KSP 2.3.0, Hilt 2.58, kotlinx-serialization plugin |
| AndroidX core | core-ktx 1.17.0, appcompat 1.7.x, splashscreen 1.2.0, activity-compose 1.12.2, lifecycle 2.10.0 |
| Compose | Compose BOM 2026.03.01, Material3 1.5.0-alpha12 / 1.4.0, material-icons-extended, animation 1.10.1 |
| Navigation | navigation-compose 2.9.6, hilt-navigation-compose 1.3.0 |
| Persistence | Room 2.8.4 (runtime/ktx/compiler/testing), DataStore Preferences 1.2.0 |
| DI | Hilt 2.58, hilt-work 1.3.0 |
| Background | WorkManager 2.11.0 |
| Serialization/HTTP | kotlinx-serialization-json 1.9.0, Ktor 3.3.3 (core/android/content-negotiation/json, mock for tests), Gson 2.13.2 |
| AI | LiteRT-LM Android 0.13.1 (`com.google.ai.edge.litertlm:litertlm-android`) |
| Security | biometric 1.1.0, security-crypto 1.1.0-alpha06, play-services-auth 21.3.0 |
| Export/IO | OpenCSV 5.12.0, PDFBox-Android 2.0.27.0 |
| UI extras | Coil 3.3.0 (compose/okhttp/gif), Compose Charts 0.2.0, Reorderable 2.4.3, Haze 1.7.1, colorpicker-compose 1.1.3, JetBrains markdown 0.7.3 + Mikepenz markdown renderer-m3 0.25.0 |
| Play-only flavor | play app-update 2.1.0, review 2.0.2 |
| Test | JUnit 4.13.2 + kotlin-test, kotlinx-coroutines-test 1.10.2, room-testing, ktor-client-mock, work-testing, espresso 3.7.0, compose ui-test-junit4 |

Notable: **no Firebase, no analytics, no crash reporting SDK** (own `CrashHandler` + `:crash` process activity), Java 11 target with core-library desugaring (`desugar_jdk_libs` 2.1.5) for `java.time` on API 26.

---

## 10. License and what it implies

`LICENSE` is the full text of the **GNU Affero General Public License, Version 3 (AGPL-3.0)**.

Implications:
- AGPL is a strong copyleft license. You may copy, modify and distribute the code, but any distributed derivative (and any modified version offered as a network service) must be licensed under AGPL and its complete corresponding source must be offered.
- Copying any Cashiro source file (parsers, regex catalogues, DAO logic, UI code) into our app would make the combined work subject to AGPL obligations. If our app is not going to be AGPL, **do not copy code**.
- If our app is (or could be) AGPL-licensed, we could even depend on the published `parser-core` artifact (`maven-publish` is configured in `parser-core/build.gradle.kts`), but that would pull in all its parsers and its data model.
- Ideas, architectures, data-model shapes, UX flows, and algorithm concepts are not copyrightable. Regex fragments for factual bank formats are borderline; the safest path is to **re-implement from our own corpus of messages** and treat Cashiro as documentation.
- The parser test corpus (SMS templates in `parser-core/src/test/**`) is expressive content under AGPL; use it as a checklist of formats to cover, not as copied test data.
- `README.md` and docs are also AGPL unless stated otherwise; quoting short passages in an internal report like this is fair use, but do not ship them.

---

## 11. Ranked "what to borrow" list

Legend: **IDEA** = concept/UX/architecture to reimplement; **CODE** = only if our app can be AGPL-compatible; **CORPUS** = use as a checklist of SMS formats, never copy messages.

| # | What | Where in Cashiro | Type | How it maps to our app |
|---|---|---|---|---|
| 1 | **Pure-JVM parser module with its own JUnit 5 harness** | `parser-core/` (`build.gradle.kts`, `bank/BankParser.kt`, `test/.../ParserTestUtils.kt`) | IDEA | Move our notification/SMS parsing into an Android-free `parser-core` module with `BankParser` template method, `ParsedTransaction` model, per-source parser classes, and a dynamic-test harness (`ExpectedTransaction`, `runTestSuite`). Lets us test parsing on the JVM in CI without an emulator. |
| 2 | **Stable dedup key from sender + normalized amount + truncated body hash (timestamp excluded)** | `parser-core/.../ParsedTransaction.kt` `generateTransactionId()`; `TransactionEntity.transaction_hash` unique index | IDEA | Our notification capture sees the same message from multiple paths (listener re-posts, backfill). Use a hash that ignores timestamps and is stored with a unique index + tombstone (soft delete) so deleted transactions are not resurrected. |
| 3 | **UPI reference 3-minute duplicate window + "keep the better copy" replacement** | `data/manager/TransactionDeduplication.kt`, `SmsTransactionProcessor.saveParsedTransaction` | IDEA | Bank app + SMS often both report one UPI payment with the same 12-digit reference; dedup by reference/amount/type within a small time window, prefer the copy that carries a bank-reported balance. |
| 4 | **Balance ledger with forward recalculation and authoritative SMS anchors** | `data/database/dao/AccountBalanceDao.kt` (`insertTransactionBalance`, `recalculateBalancesAfter`), `AccountBalanceRepository` | IDEA | For multi-account balances: append-only entries, explicit bank balance wins, otherwise derive from previous, and cascade recomputation when a backdated transaction is inserted. Also handle delete/undo via reversal rows. |
| 5 | **`SmsFilter` pre-scan (OTP/promo/request/due/ack rejection)** | `parser-core/.../SmsFilter.kt` + `TestSmsFilter.kt` | IDEA/CORPUS | Our notification filter should reject OTP/CVV/PIN/promo/request/due messages before parsing; the keyword lists are a good checklist (we already have some of this). |
| 6 | **Rule engine with typed condition/action model + priority + blocking + audit trail** | `domain/model/rule/*`, `domain/service/RuleEngine.kt`, `RuleTemplateService.kt`, `RuleApplicationEntity` | IDEA | Power-user automation for our app (e.g. "if SMS_TEXT contains Uber → category Transport", "if amount < 10 and INCOME → Cashback"). JSON-serialized conditions/actions in Room is a compact storage pattern. |
| 7 | **Unrecognized-message inbox for parser coverage** | `UnrecognizedSmsEntity`, `OptimizedSmsReaderWorker.processUnrecognizedSms`, `settings/unrecognized/UnrecognizedSmsScreen.kt` | IDEA/UX | Store unknown bank/UPI notifications (already parsed filters applied) in a review inbox so users can report them and we can add parsers. Only sender suffix `-T/-S` and transaction-like messages, deduped by `(sender, body)`. |
| 8 | **Merchant mapping + ordered keyword category rules** | `MerchantMappingEntity`, `CategoryMapping.kt` (`RULES`, word-boundary `matches`) | IDEA | User corrections should persist per merchant; auto-categorization with ordered include/exclude keyword rules and word-boundary matching is simple and explainable. Our category list differs, but the `Rule(category, includes, excludes)` structure is reusable. |
| 9 | **Budget model with period/track/type/account scoping and category limits** | `BudgetEntity`, `BudgetCategoryLimitEntity`, `BudgetRepository.BudgetWithSpending` (`recommendedDailySpending`), `BudgetViewModel` | IDEA | Extend our budgets/goals: daily/weekly/monthly/yearly/custom periods, expense vs savings mode, per-category caps, account filter, and the "recommended daily spending to stay within budget" derived metric. |
| 10 | **Subscription/mandate pipeline via a common `MandateInfo` interface** | `MandateInfo.kt`, per-bank `parse*MandateSubscription`, `SubscriptionRepository.createOrUpdateFromMandate` | IDEA | Detect recurring payments from notification text; identify by mandate number when present, else merchant+amount; reactivate hidden ones only when the next date moves forward; ±5% amount tolerance. |
| 11 | **Expression-capable numeric keypad + animated amount display** | `presentation/ui/features/accounts/NumberPad.kt` (`SimpleMathEvaluator`), `add/AmountInput.kt` | IDEA/UX | Our custom keyboard could gain inline arithmetic (`+ - * / % ()`), a live result line, and a spring-animated amount counter with dynamic font size. Reimplement, do not copy the code. |
| 12 | **Bank push-notification listener with allowlist + tracked processing table + retry worker** | `receiver/BankNotificationListenerService.kt`, `BankNotificationConfig.kt`, `BankNotificationEntity`, `BankNotificationRetryWorker.kt` | IDEA | This is closest to our notification capture. The pattern of persisting every captured notification with a status (`PENDING/PROCESSED/SKIPPED/FAILED`) and retrying failures is robust. The package→alias allowlist is small but the extraction order (`android.text` → `title` → `subText` → `infoText` → `bigText`) is useful. |
| 13 | **3-stage channel pipeline (feed → parallel parse → single writer)** | `OptimizedSmsReaderWorker.processWithChannelPipeline` | IDEA | Any bulk backfill should parse in parallel but write sequentially to avoid balance/DB race conditions; the `Channel` + `AtomicInteger` progress pattern is clean. |
| 14. | **Incremental scan window with 3-day overlap + period tracking in DataStore** | `OptimizedSmsReaderWorker` scan-window code, `UserPreferencesRepository.{LAST_SCAN_TIMESTAMP, LAST_SCAN_PERIOD, SMS_SCAN_MONTHS, SMS_SCAN_ALL_TIME}` | IDEA | If we ever backfill from stored notifications or SMS, a 3-day overlap plus a "period changed → full rescan" rule prevents missed messages without rescanning everything. |
| 15 | **DLT sender conventions and sender-suffix filtering** | `SmsFilter` usage in workers, per-bank `canHandle` DLT regexes (e.g. `^[A-Z]{2}-HDFCBK.*$`) | CORPUS/IDEA | India's `XX-BANK-S/T/P/G` sender IDs encode transaction/service/promotional/government. Useful heuristic if we ever accept SMS; for notifications the app package is the equivalent signal. |
| 16 | **Per-bank parser catalogue as a format checklist** | `parser-core/.../bank/*` + `docs/BANK_SUPPORT.md` | CORPUS | 130+ real-world formats (amount phrasings, VPA naming, ATM, salary, mandate, CC statements, Arabic/Thai/Iranian/European formats). Use as a requirements list to write our own parsers and tests. |
| 17 | **PDF UPI statement import (GPay/PhonePe)** | `data/parser/pdf/PdfStatementParser.kt` | IDEA | Row segmentation by date regex + multi-format date parsing + synthetic SMS reconstruction. Good extension for users who export statements; PDFBox-Android is the enabler. |
| 18 | **ZIP+JSON backup with checksum, privacy modes and ID remapping on restore** | `data/backup/BackupExporter.kt`, `BackupImporter.kt`, `BackupModels.kt`, `SanitizationUtils.kt` | IDEA | For our backup/export: embed SHA-256 checksum, offer FULL/MASKED/ANONYMOUS exports, support REPLACE/MERGE/SELECTIVE restore, and remap foreign keys (budget→limits, transaction→rule applications) during merge. |
| 19 | **Grounded AI prompt builder + reset-per-turn conversation strategy** | `AiContextRepository.kt`, `LlmRepository.buildSystemPrompt/buildFullPrompt`, `LiteRtLmServiceImpl.kt` | IDEA | Our AI helpers can reuse: context assembled in parallel from DB, explicit "answer only from data, never invent numbers" instruction, currency rules, and wiping the KV cache each turn to avoid duplicated history. The GPU→CPU fallback that catches `Throwable` is a practical on-device detail. |
| 20 | **Balance-aware credit-card and multi-currency bookkeeping** | `AccountBalanceEntity` (`creditLimit`, `isCreditCard`, `availableCredit` math), `HomeViewModel` net-worth aggregation, `CurrencyConversionService` | IDEA | Net worth = assets − liabilities; available credit = limit − outstanding; convert per-account currency into a display currency. Our multi-account support can copy the model shape. |
| 21 | **Soft delete + undo + `is_sample` demo data** | `TransactionEntity` (`is_deleted`, `is_sample`), `TransactionRepository.deleteTransaction/undoDeleteTransaction`, `HomeViewModel.undoDelete` | IDEA | Undo snackbar plus tombstoned dedup; sample data that can be purged in one query. |
| 22 | **Rule application audit rows** | `RuleApplicationEntity`, `RuleApplicationDao`, `RuleEngine.serializeFieldModifications` | IDEA | Show "why did this transaction get this category?" and allow undo of automation. |
| 23 | **Settings/UX inventory** | `presentation/ui/features/settings/**`, `CashiroDestinations.kt`, `docs/design.md` | UX | Menu structure, grouped-list shapes, scan-period dialog, unrecognized-message badge, home widget reorder/hide, empty states, shared-element transitions. |
| 24 | **Test standards doc + factory smoke tests** | `docs/parser-test-standards.md`, `parser-core/src/test/.../ParserTestUtils.runFactoryTestSuite` | IDEA | Adopt the convention: every parser has a JUnit 5 class using a shared helper; registry lookups are tested too. |

**Not recommended to borrow**:
- `READ_SMS`/`RECEIVE_SMS` capture and storing raw `smsBody` (our app is notification-only and should stay privacy-minimal).
- Full SMS-inbox scanning code, RCS/MMS protobuf extraction (fragile, broad permissions).
- The 1133-line database class with ad-hoc manual migrations; prefer a small number of tested migrations.
- Duplicated workers and app-level `CompiledPatterns` copy.
- The sprawling 100k-line app module; keep our modules smaller.

---

## 12. Quick-reference appendix

### 12.1 Where the most valuable parser logic lives
```
parser-core/src/main/kotlin/com/ritesh/parser/core/
├── ParsedTransaction.kt        # model + dedup id
├── TransactionType.kt          # 6 types
├── MandateInfo.kt              # recurring-payment abstraction
├── SmsFilter.kt                # OTP/promo/request/due rejection
├── CompiledPatterns.kt         # shared regex catalogue
├── Constants.kt
└── bank/
    ├── BankParser.kt           # template-method pipeline + helpers (551 lines)
    ├── BankParserFactory.kt    # ordered registry of 128 parsers
    ├── BankParserRegistry.kt
    ├── BaseIndianBankParser.kt # mandate + balance-update helpers
    ├── BaseIranianBankParser.kt
    ├── BaseThailandBankParser.kt
    └── <130+ bank parsers>
```

### 12.2 App-side processing path
```
SMS/notification
  → SmsBroadcastReceiver / BankNotificationListenerService / OptimizedSmsReaderWorker
  → BankParserFactory.getParsers(sender).firstNotNullOfOrNull { it.parse(...) }
  → ParsedTransactionMapper.toEntity()          (category + hash)
  → SmsTransactionProcessor.saveParsedTransaction()
      → TransactionDeduplication (hash tombstone / UPI window)
      → MerchantMappingRepository
      → RuleEngine (shouldBlock, evaluateRules)
      → SubscriptionRepository.matchTransactionToSubscription
      → AccountBalanceRepository.resolveEntityAccountNumber
      → TransactionRepository.insertTransaction (unique hash, IGNORE)
      → RuleRepository.saveRuleApplications
      → BalanceUpdateProcessor → AccountBalanceDao.insertTransactionBalance
                                   (+ recalculateBalancesAfter)
```

### 12.3 Most reusable regexes (reimplement, verify against our corpus)
- Amount: `Rs\.?\s*([0-9,]+(?:\.\d{2})?)`, `INR\s*([0-9,]+(?:\.\d{2})?)`, `₹\s*([0-9,]+(?:\.\d{2})?)`
- Account last4: `(?:A/c|Account|Acct)(?:\s+No)?\.?\s+(?:[Xx\*]*\**)?(\d+)` then take last 4 digits
- Balance: `(?:Bal|Balance|Avl Bal|Available Balance)[:\s]+(?:Rs\.?|INR|₹)?\s*([0-9,]+(?:\.\d{2})?)`
- UPI ref: `UPI\s+Ref\s+No\s+(\d{12})`
- Mandate: `UMN[:\s]+([^.\s]+)`, `Rs\.?\s*([0-9,]+(?:\.\d{2})?)\s+will\s+be\s+deducted`
- Merchant cleanup: strip trailing `(...)`, `Ref No...`, `on dd...`, `UPI...`, `at HH:mm...`, `Pvt Ltd`/`Ltd`.

---

## Buckwheat local AI implementation audit (2026-12-20)

A code-level audit of Buckwheat's local AI against the 16 feature requirements found **2 present, 7 partial, 7 missing**. The full table with file names, test inventory, model options for Pixel 7a (8 GB), and the speed/reliability priority lives in `LOCAL_AI_FEATURE_REQUEST.md`.

Corrections to earlier assumptions:

- Friendly error mapping already exists: `UnavailableReason` in `ChatViewModel.kt` is mapped in `ChatScreen.kt` to five `chat_ai_unavailable_*` strings. Missing: retry affordance and timeout-specific text.
- A single-slot gate already exists: `ModelSessionGate.kt` (`Mutex`, model-id check, tests). Missing: priority and preemption.
- Download-state UI already exists: `ModelDownloader.kt` (resume, size + SHA check, Wi-Fi gate, gated HF handling) and `LocalAiSettingsScreen.kt` (progress, waiting, failed, cancel, delete). Missing: an explicit verifying stage.
- `PromptFactCap` in `AgentOrchestrator.kt` already shrinks arrays, protects totals, adds `_truncated`, and falls back to valid totals-only JSON. Missing: formatted twins and explicit per-array caps.
- Import amount validation is partial: `BillAiJson.kt` checks parseability, non-negative values, and an upper cap, but does not require the amount to appear literally in OCR text.
- Sampling and model tier are the biggest speed/quality levers: fixed topK=40 and a 0.8B default. Candidate 1.5B-2B LiteRT-LM files for 8 GB are listed in `LOCAL_AI_FEATURE_REQUEST.md`; none are verified on hardware yet.

*End of report.*
