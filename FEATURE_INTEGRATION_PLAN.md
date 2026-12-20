# Feature Integration Plan: pckt + Cashiro borrows into Buckwheat

> **Date:** 2026-12-20
> **Target app:** Buckwheat (`D:\Just-try\buckwheat`) — Android/Kotlin, GPL-3.0
> **Inputs:** `REPO_BORROW_ANALYSIS.md` (pckt GPL-3.0 / Cashiro AGPL-3.0 deep dives)
> **Method:** read-only, file-level code inspection of Buckwheat plus the two source repos. No builds, no tests, no edits were made. Every path in the attached reports was checked against the working tree.
> **Contents:** this synthesis + five complete implementation reports (F1–F17) appended as Parts 1–5.

---

## 1. Direct answers

**Is it proper to edit the application?**
Yes — but incrementally, feature by feature, never by transplanting another app's code. All 17 features fit Buckwheat's existing architecture as adaptations or extensions. The high-risk ones (F2 dedup, F6 backup, F7 security, F9 rules) need dedicated slices with tests and migrations, not quick edits.

**Does it suit our app?**
Every analyzed feature got **ADOPT** or **ADAPT**; none was rejected outright. Buckwheat already has partial implementations of most themes (capture, patterns, categories, budgets, recurring, AI agent, keyboard, backup), so the work is mostly *delta hardening*, not greenfield.

**Can we borrow the whole thing?**
**No, for every feature.** Nothing can be copied wholesale:
- **Cashiro is AGPL-3.0** → its code cannot enter a GPL-3.0 app. Ideas, architecture, algorithms and format checklists only.
- **pckt is GPL-3.0 but Flutter/Dart** → same license family, wrong language. Reimplement in Kotlin with provenance notes.
- **F1 is special:** the "borrow" is Cashiro's *module architecture*, applied to Buckwheat's own GPL code. It is a refactor of our parser into a pure-JVM `:parser` module, not an import.

**What is the single most valuable first move?**
F1 (`:parser` module + JUnit 5 corpus harness). It makes F2/F3/F4 and every future parser fix testable without an emulator, and it is the foundation the other capture work depends on.

---

## 2. Feature summary

Priority: P0 next, P1 high, P2 later, P3 polish. Effort: S ≤ half day, M 1–3 days, L 1–2 weeks.

| ID | Feature | Primary source | Verdict | Priority | Effort | Risk |
|---|---|---|---|---|---|---|
| F1 | Pure-JVM parser module + JUnit 5 corpus harness | Cashiro #1 | **ADOPT** | P0 | M | Medium |
| F2 | Hybrid dedup: stable hash + tombstone + UPI window + fuzzy bands | Cashiro #2/#3, pckt #3 | **ADAPT** | P0 core / P2 fuzzy | L full / M core | High |
| F3 | Evidence lifecycle: status/reason/inspect/reparse/unrecognized inbox | pckt #1, Cashiro #7/#12 | **ADAPT** | P1 | M | Medium |
| F4 | Notification filter/extraction hardening | pckt #2, Cashiro #5/#15 | **ADOPT** | P0 | M | Medium |
| F5 | Balance ledger: anchors, forward recalc, credit/net worth | Cashiro #4/#20 | **ADAPT** | P1 | M | Medium |
| F6 | Backup/restore hardening: validation, checksum, transaction, modes | pckt #12, Cashiro #18 | **ADAPT** | P1 | L full / M phase 1 | High |
| F7 | Security failure handling (+ optional SQLCipher) | pckt #13 | **ADAPT** | P1 handling / P2 SQLCipher | S phase A / L SQLCipher | High |
| F8 | Soft delete + exact undo + sample-data purge | Cashiro #21 | **ADAPT** (sample purge deferred) | P2 | M | Medium |
| F9 | Rules engine: typed conditions/actions, priority, BLOCK, audit | Cashiro #6/#22 | **ADAPT** | P1 | L | **High** |
| F10 | Merchant/category learning: rules, locks, backfill, keyword order | pckt #4, Cashiro #8 | **ADOPT** | P1 | M (2–3 d) | Medium |
| F11 | Budgets: scoping, category limits, pace, alerts, daily recommendation | pckt #9, Cashiro #9 | **ADAPT** | P1 | M phase 1 / L full | Medium |
| F12 | Recurring/subscriptions + mandates | pckt #10, Cashiro #10 | **ADAPT** | P1 | L total | Medium–High |
| F13 | AI grounding/tooling: source validation, caps, confirm-write, budgeting | pckt #6/#7/#8, Cashiro #19 | **ADAPT** | P1 | M | Medium |
| F14 | Keyboard/amount input: formatter, math, animated amount | pckt #11, Cashiro #11 | **ADAPT** | P2 | M | Medium |
| F15 | Review UX: needs-review flow, merge panel, evidence cards, inspect log | pckt #15/#16/#17, Cashiro #7/#23 | **ADAPT** | P2 | M core / L merge UI | Medium |
| F16 | Design system: palette, semantic colors, empty states, dashboard | pckt #19/#23/#24/#25 | **ADAPT** | P3 | M | Low |
| F17 | Settings inventory: source cards, grouped menu, transitions | pckt #22, Cashiro #23 | **ADAPT** | P3 | M | Low–Medium |

---

## 3. Recommended sequencing

### Wave 1 — Parser foundation (P0)
**F1 → F4 → F2 (core only).**
Create `:parser`, move/adapt the existing parsing code, add the corpus harness; then harden filtering/extraction with positive/negative fixture pairs; then add the stable dedup key, unique index, tombstone and UPI-reference window. Fuzzy scoring stays out until real duplicate data justifies it.

### Wave 2 — Capture trust (P1)
**F3 → F15 (core review UX).**
Privacy-adapted evidence rows, inspect/reparse, retry, unrecognized inbox; then surface status/reason, needs-review filter, evidence cards and merge/keep-both UI. These two are one product story: a capture the user can trust and debug.

### Wave 3 — Money correctness (P1)
**F5 → F10 → F11 (phase 1) → F12 (stages 1–2) → F13 → F6 (phase 1) → F7 (phase A) → F9.**
Ledger anchors and net worth; merchant/category learning; budget scoping and pace; recurring detector and mandate matching; AI validation; backup validation/transaction semantics; security failure handling; finally the typed rule engine (largest and riskiest).

### Wave 4 — Polish and long tail (P2/P3)
**F8 → F14 → F16 → F17**, then the deferred halves: fuzzy dedup, full budget scoping, mandate stage 3, merge UI, full backup modes, SQLCipher, sample-data purge.

Every wave follows the repo process: one slice = disjoint clean files, tests first where logic exists, compile + targeted tests actually run, one note appended to `MASTER.md`, local commit only (never push without an explicit ask). Builds must go through the machine-wide queue (`D:\buckwheat-testing\job-run.ps1`) because only one heavy job may run at a time.

---

## 4. Cross-cutting decisions and constraints

1. **License discipline.** Reimplement every idea in our own Kotlin. Cite pckt/Cashiro in provenance comments or docs. Never paste AGPL code, comments, assets or design-doc text from Cashiro. pckt code is GPL-compatible but Dart; porting logic keeps GPL obligations and needs attribution.
2. **Privacy is non-negotiable.** No SMS/READ_SMS/RECEIVE_SMS permissions, no SMS inbox scanning, no raw notification text stored or logged. Evidence features must use redacted metadata, HMAC fingerprints with a salted key, curated reason enums and opt-in encrypted retention only.
3. **Don't restructure core UX.** No tab bar or navigation redesign. The custom keyboard, bottom card and top card (Editor/History) stay. F14/F16 must improve within that structure.
4. **Dedup identity must ignore timestamps** and survive deletes (tombstone). Auto-merge of money records only when an equal payment reference exists; everything else goes to user review.
5. **Money is integer minor units + ISO currency** everywhere; foreign amounts are excluded from totals until a conversion is explicitly known, never guessed.
6. **Grounded AI only.** Every number the model emits must be validated against source/DB data; AI never locks a category rule or writes a transaction without confirmation.
7. **Room migrations are the main technical hazard.** F2/F3/F5/F6/F8/F9/F10/F11/F12 all touch entities/DAOs/`DatabaseModule.kt`. One migration per slice, tested, and coordinate because another session currently has dirty files in accounts/DI/editor/settings.
8. **Parser changes need a corpus.** Every new regex or exclusion rule ships with masked positive/negative fixtures and a regression test for each real mis-parse.
9. **Testability first.** F1 exists so every later parser/dedup feature can be JVM-tested without an emulator.

---

## 5. What this plan is not

- It is not an approval to edit code. It is a feasibility and file-level impact analysis.
- It does not copy either repo. Attached reports describe *how to implement* ideas, with exact Buckwheat paths to add or modify.
- It does not claim any feature will be quick: the effort/risk ratings above are honest ranges, and F2/F6/F7/F9 are explicitly large and risky.

---

## 6. Attached reports

- **Part 1** — F1–F4: parser module, dedup, evidence lifecycle, capture hardening.
- **Part 2** — F5–F8: balance ledger, backup/restore, security handling, soft delete/undo.
- **Part 3** — F9–F10: rules engine, merchant/category learning.
- **Part 4** — F11–F12: budgets, recurring/subscriptions.
- **Part 5** — F13–F17: AI grounding, keyboard, review UX, design system, settings.

Each report contains, per feature: verdict, fit reasoning, borrow-whole answer, implementation approach, a `Path | Modify/New | What changes` table, data-model/migration notes, UI changes, tests, effort/risk and blockers.

---

---

# Integration feasibility: parser, dedup, evidence lifecycle, capture hardening (F1–F4)

> **Target:** Buckwheat (`D:\Just-try\buckwheat`), Android/Kotlin, GPL-3.0.
> **Sources analyzed:** `REPO_BORROW_ANALYSIS.md` (synthesis + pckt/Cashiro deep dives), read selectively by section.
> **Method:** read-only inspection of the Buckwheat working tree on 2026-12-20. No file edited, no Gradle run, no build, no test. All paths below were verified with the filesystem unless marked **NEW**.
> **Working-tree note:** another session currently has uncommitted changes in `accounts/AccountBalances.kt`, `data/entities/Account.kt`, `di/BackupRepository.kt`, `di/DatabaseModule.kt`, `di/SpendsRepository.kt`, `editor/account/AccountSelector.kt`, `settings/AccountsSheet.kt`, `settings/AccountsViewModel.kt` and `accounts/AccountBalancesTest.kt` (plus untracked `BalanceSnapshot*`, `strings_accounts.xml`, e2e scripts). `DatabaseModule.kt` is DB version 25 and `app/schemas/.../25.json` is not in the tree yet. **Any feature here that adds a Room migration is blocked on that session landing**, because migrations and `DatabaseModule.kt` are a shared file.

## Recommended sequencing

1. **F4** (parser behaviour, no DB) and **F1** (module/test harness) touch `capture/MoneyNotificationParser.kt`; do F1 first, then F4 inside the new module, or F4 first and move the file afterwards.
2. **F2 core** (stable key + tombstone + reference window) after F4 (reference extraction is its input).
3. **F3** (lifecycle columns/UI) shares the v26 migration with F2.
4. **F2 fuzzy bands** last (needs F3's linked-transaction columns and UI).

---

### F1. Pure-JVM parser module + JUnit 5 corpus harness (Cashiro #1; pckt testing practices; P0)

- **Verdict:** ADOPT
- **Does it suit Buckwheat?** Yes. `MoneyNotificationParser` and `StatementParser` are already pure JVM logic: they import only `java.math`, `java.util`, `java.time` plus `TransactionType` (a plain enum declared in `data/entities/Transaction.kt` in `:app`). Buckwheat already embraces modules (`:app`, `:ocr`, `:llm`), and its parser tests (`MoneyNotificationParserTest`, 690 lines; `StatementParserTest`; `StatementPdfLineParserTest`) are plain JUnit 4 with no Robolectric, so they are exactly the tests that benefit from an Android-free module and a data-driven harness. No privacy rule is involved (parsing stays in memory), no SMS permission, no UI/navigation change. The honest caveat: the "unlocks CI without an emulator" argument is weaker than the source report claims, because these tests already run on the JVM; the real gains are isolation from the heavyweight `:app` compile, JUnit 5 dynamic tests with full-field failure reporting, and a corpus format that makes F4 hardening cheap.
- **Can we borrow the whole thing?** Partially. The *architecture* is fully borrowable, but no code: Cashiro is AGPL-3.0 (incompatible with GPL-3.0 Buckwheat), pckt is GPL-3.0 Dart (same family, different language). The parser code being moved is Buckwheat's own GPL-3.0 code, so this is a refactor, not a borrow. Stack fits: both Cashiro and Buckwheat are Kotlin/JVM.
- **Implementation approach:**
  1. Add `:parser` to `settings.gradle.kts`.
  2. Create `parser/build.gradle.kts` as a pure Kotlin/JVM module (Java toolchain 17) with JUnit 5 (`useJUnitPlatform()`, Jupiter BOM).
  3. Move `MoneyNotificationParser` and `StatementParser` (plus `ParsedCapture`, `ParsedStatementRow`, `StatementParseResult`, `ColumnMapping`) into `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/`.
  4. Break the `:app` dependency: `ParsedCapture.type` and `ParsedStatementRow.type` currently use `TransactionType`. Define `enum class MoneyDirection { SPENT, INCOME }` in `:parser` and map it in `:app` (`fun MoneyDirection.toTransactionType()`); do **not** move `TransactionType` (it also carries `SET_DAILY_BUDGET`/`TRANSFER` and is used all over the app).
  5. Add `implementation(project(":parser"))` to `app/build.gradle.kts`; update imports at the verified call sites.
  6. Move the parser tests into `:parser`; keep Robolectric/Room integration tests (`CaptureIngestorTest`, migration tests) in `:app`.
  7. Build the corpus harness:
     ```kotlin
     data class ExpectedCapture(
         val amount: String? = null, val type: MoneyDirection? = null,
         val merchant: String? = null, val currency: String? = null,
         val accountHint: String? = null, val reference: String? = null,
     )
     data class NotificationCase(
         val name: String, val pkg: String, val title: String, val text: String,
         val at: Long, val expected: ExpectedCapture?, // null = must be rejected
     )
     class NotificationCorpusTest {
         @TestFactory
         fun corpus(): List<DynamicTest> = NotificationCorpus.cases.map { case ->
             DynamicTest.dynamicTest(case.name) {
                 val parsed = MoneyNotificationParser.parse(case.pkg, case.title, case.text, case.at)
                 if (case.expected == null) assertNull(parsed)
                 else {
                     assertNotNull(parsed)
                     assertAll(
                         { assertEquals(case.expected.amount, parsed!!.amount.toPlainString()) },
                         { assertEquals(case.expected.type, parsed.type) },
                         { assertEquals(case.expected.merchant, parsed.merchant) },
                         { assertEquals(case.expected.currency, parsed.currencyCode) },
                         { assertEquals(case.expected.accountHint, parsed.accountHintDigits) },
                     )
                 }
             }
         }
     }
     ```
  8. Fixture conventions: one Kotlin list per bank/app group (HDFC, ICICI, SBI, Axis, Kotak, Paytm, PhonePe, GPay), an explicit `ignored` group (OTP, promo, request, failed, future, balance-only), and one regression entry per real mis-parse. Use masked messages only, never real customer data.
  9. Fallback if the pure-JVM Kotlin plugin fights the AGP 9 built-in-Kotlin setup: make `:parser` an Android library like `:ocr` and keep JUnit 4 parameterized tests; the corpus harness still works, JUnit 5 is lost.
- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `settings.gradle.kts` | Modify | `include(":parser")` |
| `parser/build.gradle.kts` | **NEW** | Kotlin/JVM module, toolchain 17, JUnit 5 (`useJUnitPlatform()`) |
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt` | **NEW** (moved) | Parser + `ParsedCapture`; no Android imports |
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/StatementParser.kt` | **NEW** (moved) | `StatementParser`, `ParsedStatementRow`, `StatementParseResult`, `ColumnMapping` |
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyDirection.kt` | **NEW** | Direction enum shared by capture + statement models |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParserTest.kt` | **NEW** (moved) | Existing 50+ cases |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/StatementParserTest.kt` | **NEW** (moved) | Needs a local `Date.toLocalDate()` helper (currently `com.danilkinkin.buckwheat.util.toLocalDate` in `:app`) |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/StatementPdfLineParserTest.kt` | **NEW** (moved) | Existing cases |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/corpus/ParserCorpusHarness.kt` | **NEW** | `ExpectedCapture`, `NotificationCase`, `assertAll` helper |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/corpus/NotificationCorpus.kt` | **NEW** | Masked fixtures grouped per bank + ignored group |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/corpus/StatementCorpus.kt` | **NEW** | CSV / PDF-line fixtures |
| `app/build.gradle.kts` | Modify | `implementation(project(":parser"))` |
| `gradle/libs.versions.toml` | Modify | JUnit Jupiter BOM/API/launcher entries |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Imports + direction mapping |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesSheet.kt` | Modify | Import `StatementParser.parseStatementAmount` from `:parser` |
| `app/src/main/java/com/danilkinkin/buckwheat/statementimport/StatementImportViewModel.kt` | Modify | Imports |
| `app/src/main/java/com/danilkinkin/buckwheat/statementimport/StatementImportSheet.kt` | Modify | Imports |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/SearchHistorySheet.kt` | Modify | Import of `StatementParser` |
| `app/src/test/java/com/danilkinkin/buckwheat/statementimport/XlsxRoundTripTest.kt` | Modify | Import of `StatementParser` (test stays in `:app` because `XlsxReader` stays) |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/MoneyNotificationParserTest.kt` | Delete (moved) | — |
| `app/src/test/java/com/danilkinkin/buckwheat/statementimport/StatementParserTest.kt` | Delete (moved) | — |
| `app/src/test/java/com/danilkinkin/buckwheat/statementimport/StatementPdfLineParserTest.kt` | Delete (moved) | — |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/CaptureIngestorTest.kt` | Keep | Robolectric + fake DAO integration stays in `:app` |

- **Data model/migration:** None. No Room entity, DAO or schema changes; `PendingCapture` stays in `:app`.
- **UI changes:** None.
- **Tests:** Moved parser suites plus new corpus tests: one group per bank/app template, explicit ignored group, regression entry per mis-parse, and a `StatementCorpus` for delimiter/date/amount variants. Keep `CaptureIngestorTest` for the ingest path and `DatabaseMigrationTest` for Room.
- **Effort:** M (1–3 days) · **Risk: medium.** Main risks: (a) applying `org.jetbrains.kotlin.jvm` alongside AGP 9 built-in Kotlin must be verified with a real build; (b) `TransactionType` coupling; (c) mechanical import churn across ~7 app files and 3 moved test files; (d) mixed JUnit 4 (`:app`) and JUnit 5 (`:parser`) conventions.
- **Dependencies/blockers:** None functionally; needs one real build to prove the module setup. Does not touch the other session's dirty files. Respect the repo's one-heavy-job rule when verifying.

---

### F2. Hybrid dedup: stable timestamp-excluded hash + unique index + tombstone + UPI-reference window + fuzzy bands (Cashiro #2/#3, pckt #3; P0 core, P2 fuzzy)

- **Verdict:** ADAPT
- **Does it suit Buckwheat?** Partially, and the parts fit differently than in the source apps. What exists today (verified): `PendingCapture.dedupKey` with a unique index; the key is `package|amount|merchant|minuteBucket`, so the timestamp **is** included and a re-post one minute later gets a different key; `CaptureIngestor` additionally queries `countRecentSameAmountMerchant` over ±2 minutes; `discard`/`confirm` hard-delete rows, so a dismissed alert can reappear; there is no reference extraction, no tombstone and no matching against existing transactions. What suits: the stable key fixes a real re-post bug, the tombstone prevents dismissed alerts resurfacing, and the reference window is a strong signal. What needs care: a timestamp-free unique hash can collapse two genuinely identical payments (the source repos have this exact TODO), so the key must be paired with a time window/tombstone policy. Privacy: a body hash is a one-way fingerprint, not raw text, but it should be an **HMAC with a per-install salt** so it cannot be dictionary-matched against known bank templates; only the fingerprint is stored, never the body. Fuzzy scoring across channels is valuable, but `transactions` has no source column, so pckt's cross-source bonus and same-source penalty cannot be computed without a much larger schema change.
- **Can we borrow the whole thing?** No. Cashiro is AGPL-3.0 and pckt is GPL-3.0 Dart; reimplement the ideas in Kotlin on Buckwheat's own models. The algorithms (hash composition, time window, scoring rubric) are ideas, not code.
- **Implementation approach:**
  1. **Reference extraction (from F4)** lands in `ParsedCapture.reference`.
  2. **Body fingerprint:** in memory only, `HMAC-SHA256(installSalt, normalizedText)` truncated to 16 hex chars. Salt is a random 32-byte value in `settingsDataStore` (new key in `SettingsRepository`). Never persist text.
  3. **Stable key:** `dedupKey = SHA-256("$package|${amount.toPlainString()}|$type|${merchant.lowercase()}|$bodyFingerprint")` hex. Deliberately excludes `detectedAtEpochMillis`. The existing unique index stays.
  4. **Tombstone:** add a `status` column; `discard` sets `DISMISSED` + `resolvedAt`, `confirm` sets `CONFIRMED` + `linkedTransactionId`. Rows are pruned by the existing 30-day retention, after which an identical alert may insert again. `@Insert(IGNORE)` + a lookup distinguishes "re-post of live row" (skip), "re-post of dismissed row" (skip, bump `repostCount`), and "new" (insert).
  5. **UPI 3-minute window:** before insert, `findRecentByReference(reference, type, amount, detectedAt ± 3 min)`. If found, **keep the better copy**: enrich the existing row when the incoming copy has an account hint, currency, longer merchant or a reference (never insert a second row). Criteria in priority order: has account hint > has currency > longer merchant > earlier detected time. This mirrors Cashiro's "replace weaker copy" without copying its code.
  6. **Fuzzy scoring:** new pure object `CaptureMatcher` (fits `:parser` if F1 lands) over a `MatchCandidate(amount, direction, reference, accountLast4, epochMillis, merchant)`:
     | Signal | Effect |
     |---|---|
     | Same reference | return 1.0 |
     | Both references present, different | return 0.0 |
     | Account last-4 same / different | +0.25 / −0.5 |
     | Time ≤5 min / ≤30 min / ≤3 h / ≤24 h | +0.45 / +0.35 / +0.2 / +0.1 |
     | Merchant token Jaccard ≥ 0.5 / no overlap | +0.2 / −0.1 |
     | Base (amount + direction already equal) | 0.15, clamped 0..1 |
     Cross-source bonus and same-source penalty are **omitted** with a comment: `transactions` has no source field. Bands: `autoMerge = 0.75` only when the reference is equal; `review = 0.5` shows the duplicate panel.
  7. **Confirm flow:** load candidate transactions in ±48 h; score. `≥0.75` with equal ref → mark capture `DUPLICATE`, link the transaction, do not insert. `0.5–0.75` → show "possible duplicate" with **Keep both / Merge**; Merge fills category/account/comment and links; Keep both inserts normally. `<0.5` → unchanged.
- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/CaptureMatcher.kt` | **NEW** (or `app/.../capture/` if F1 is deferred) | Pure scoring rubric + bands |
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/CaptureFingerprint.kt` | **NEW** | HMAC body fingerprint + stable key |
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt` | Modify (after F1 move) | Stable key instead of minute bucket; reference in `ParsedCapture` |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Repost/tombstone/reference-window/enrich flow; matcher call at confirm |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/PendingCapture.kt` | Modify | `reference`, `fingerprint`, `status`, `mergeScore`, `linkedTransactionId`, `resolvedAt`, `repostCount` |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/PendingCaptureDao.kt` | Modify | Lookup by key/reference, status updates, enrich, pending-only list/count |
| `app/src/main/java/com/danilkinkin/buckwheat/di/SettingsRepository.kt` | Modify | Per-install fingerprint salt key + accessor |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | v26 + `Migration25to26` (**blocked: dirty from another session**) |
| `app/schemas/com.danilkinkin.buckwheat.di.DatabaseModule/26.json` | **NEW** | Exported schema (KSP build) |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt` | Modify | Merge / keep-both actions; pending-only count |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesSheet.kt` | Modify | Duplicate panel + score explanation |
| `app/src/main/res/values/strings.xml` | Modify | Duplicate/merge labels |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/CaptureMatcherTest.kt` | **NEW** | Rubric, bands, clamp, ref mismatch |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/CaptureFingerprintTest.kt` | **NEW** | Same text/different time = same; amount changed = different; salt changed = different |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/CaptureIngestorTest.kt` | Modify | Next-minute repost, tombstone, ref window, keep-better |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/PendingCaptureDaoTest.kt` | **NEW** | Room in-memory DAO semantics |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` | Modify | Loop `until 26` + data-preservation case for pending captures |

- **Data model/migration:** Extend `pending_captures` (SQLite cannot add a unique partial index through Room, so the existing full unique index is kept and tombstones stay in the table):
  ```sql
  ALTER TABLE pending_captures ADD COLUMN reference TEXT;
  ALTER TABLE pending_captures ADD COLUMN fingerprint TEXT;
  ALTER TABLE pending_captures ADD COLUMN status TEXT NOT NULL DEFAULT 'PENDING';
  ALTER TABLE pending_captures ADD COLUMN merge_score REAL;
  ALTER TABLE pending_captures ADD COLUMN linked_transaction_id INTEGER;
  ALTER TABLE pending_captures ADD COLUMN resolved_at INTEGER;
  ALTER TABLE pending_captures ADD COLUMN repost_count INTEGER NOT NULL DEFAULT 0;
  CREATE INDEX IF NOT EXISTS index_pending_captures_status_detected_at ON pending_captures(status, detected_at);
  CREATE INDEX IF NOT EXISTS index_pending_captures_reference ON pending_captures(reference);
  ```
  Old rows keep minute-bucket keys; that is harmless (they simply never match new keys). No change to `transactions` in phase 1: adding `is_deleted` tombstones there would force `deleted = 0` filters through every DAO/query and is out of scope. Migration concerns: version 25 is owned by the other session; `25.json` is not exported yet; the v26 migration must be written after that lands and validated by `DatabaseMigrationTest`.

- **UI changes:** `PendingCapturesSheet` card gains a "possible duplicate" block (matched transaction summary, score band label, **Keep both / Merge**). Optional filter chip for duplicates. No navigation changes.

- **Tests:** Rubric unit tests (each signal, boundary times, clamp, ref-equal short-circuit, ref-mismatch short-circuit). Ingest tests: a repost at `t0 + 61 s` (next minute bucket) is now suppressed (this test fails on today's code and proves the fix); a dismissed capture is not resurrected; same UPI ref within 3 min enriches instead of inserting; +4 min inserts; the richer copy wins. DAO tests: unique-key conflict, enrich update, pending-only queries. Migration: 25→26 preserves existing pending rows with `status='PENDING'`.

- **Effort:** L for the full hybrid (1–2 weeks); core stable key + tombstone + reference window is M (1–3 days). **Risk: high.** Main risks: suppressing legitimate repeated identical payments; fingerprint privacy perception (mitigate with HMAC + salt); migration collision with the dirty `DatabaseModule.kt`; fuzzy auto-merge creating/destroying money records (mitigate: auto-merge only with an equal reference).

- **Dependencies/blockers:** F4 (reference extraction), F3 (shared lifecycle columns), F1 (if the matcher goes into `:parser`), and the other session's `DatabaseModule.kt` change.

---

### F3. Evidence lifecycle: status/reason/linked txn/merge score, inspect + reparse UI, retry, unrecognized inbox, privacy-adapted (pckt #1, Cashiro #7/#12; P1)

- **Verdict:** ADAPT
- **Does it suit Buckwheat?** Partially. What exists today (verified): `pending_captures` is a parsed-only queue; `PendingCapturesSheet` lists rows with editable amount/merchant/account/category and Confirm/Discard; `PendingCapturesViewModel` deletes rows after confirm/discard and prunes rows older than 30 days; `Settings.kt` shows the queue with a count; `PendingCaptureNotifier` deep-links to it. There is **no** status, reason, linked transaction, merge score, inspect log, reparse action, retry, unrecognized inbox or notification-id keying. What suits: provenance and status make capture explainable and testable, and the sheet is already the natural review surface. What does not suit: pckt stores every raw message forever and Cashiro persists `smsBody`; Buckwheat's binding rule says raw notification text is never stored or logged, only parsed amount/merchant/type/currency/account hint. Consequently **reparse-after-upgrade cannot be done honestly without raw text**. A privacy-adapted version can inspect metadata and re-run matching/normalization, but not re-parse. The unrecognized inbox is also thin without a body: package, time and reason only. The retry worker is less relevant because Buckwheat processes synchronously in the listener coroutine rather than in queued workers.
- **Can we borrow the whole thing?** No. pckt is GPL-3.0 Dart and Cashiro is AGPL-3.0 Kotlin; reimplement. The lifecycle shape is borrowable, the raw-body retention is not.
- **Implementation approach:**
  1. Change `MoneyNotificationParser.parse` from `ParsedCapture?` to a sealed outcome: `Parsed(capture)` / `Rejected(reason)` where `Reason` ∈ `OTP_OR_SECRET, FAILED, REQUEST, FUTURE, STATEMENT, PROMO, MANDATE, BALANCE_ONLY, NO_AMOUNT, NO_DIRECTION, UNKNOWN_SOURCE`. The listener uses the reason for the log without ever passing text along.
  2. Persist only non-sensitive rejections. OTP/CVV/PIN texts should not leave any row (not even a reason) to stay clearly inside the privacy rule; increment an in-memory counter only.
  3. `pending_captures` lifecycle: insert `PENDING`; confirm → `CONFIRMED` + `linked_transaction_id`; discard → `DISMISSED`; dedup hit → `DUPLICATE` + link; exception → `FAILED` + reason (exception class only, never message text). Wrap the insert/notify in one coroutine path.
  4. New metadata-only table `capture_rejections` for unrecognized notifications (package, reason, time, notification key). No body, no title, no fingerprint of sensitive text.
  5. Inspect UI: extend `PendingCapturesSheet` with filter chips (Pending / Confirmed / Dismissed / Rejected) plus status chips and reason pills, or add a separate `CaptureLogSheet` registered in `BottomSheets.kt` and opened from `Settings.kt`. Show package display name, amount/merchant if parsed, timestamps, link id. Never show a body.
  6. Reparse: label the action **Re-match** and be honest in the UI subtitle. For rows with parsed fields, re-run merchant normalization and `CaptureMatcher` against transactions. Full re-parse is only possible with an opt-in encrypted raw-text store, which contradicts the current binding rule and needs explicit user/product approval. Do not build it silently.
  7. Retry: only for `FAILED` rows with parsed fields; re-run the post-parse pipeline. No parsing retry.
  8. Key updates by `(packageName, notificationId)` so an updated notification replaces the row instead of creating a second capture.
  9. Retention: prune terminal rows at 30 days (current behaviour), keep `FAILED`/rejected rows for a shorter period if they are noise.
- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt` | Modify | Sealed outcome + reason enum |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/MoneyNotificationListenerService.kt` | Modify | Gather candidate text, persist allowed rejection reasons, notification key |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Lifecycle transitions, transactional insert, no silent drops |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/PendingCapture.kt` | Modify | `status`, `reason`, `linkedTransactionId`, `mergeScore`, `resolvedAt`, `notificationKey` |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/CaptureRejection.kt` | **NEW** | Metadata-only rejected notifications |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/PendingCaptureDao.kt` | Modify | Status-filtered flows, update/transition queries |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/CaptureRejectionDao.kt` | **NEW** | Insert/list/prune |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | Register entity + v26 migration (**blocked: dirty**) |
| `app/src/main/java/com/danilkinkin/buckwheat/di/AppModule.kt` | Modify | Provide `CaptureRejectionDao` |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt` | Modify | Filters, re-match, retry, status counts |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesSheet.kt` | Modify | Status chips, reason pills, linked row, filter chips |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureLogSheet.kt` | **NEW** (optional if the sheet is extended instead) | Inspect log |
| `app/src/main/java/com/danilkinkin/buckwheat/home/BottomSheets.kt` | Modify | Register `CAPTURE_LOG_SHEET` if separate |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/Settings.kt` | Modify | Capture-log entry next to pending captures |
| `app/src/main/res/values/strings.xml` | Modify | Status/reason/filter labels and the honest re-match subtitle |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/CaptureIngestorTest.kt` | Modify | Rejection persistence, status transitions, no sensitive rows |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModelTest.kt` | **NEW** | Confirm/discard/merge transitions, filters |
| `app/src/test/java/com/danilkinkin/buckwheat/data/CapturePrivacyTest.kt` | **NEW** | Asserts the v26 schema has no body/text/raw column in capture tables |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` | Modify | v25→26 preserves capture rows and seeds status |

- **Data model/migration:** Shared v26 migration with F2 (`pending_captures` columns above) plus:
  ```sql
  CREATE TABLE IF NOT EXISTS capture_rejections (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    package_name TEXT NOT NULL,
    reason TEXT NOT NULL,
    detected_at INTEGER NOT NULL,
    notification_key TEXT,
    resolved_at INTEGER
  );
  CREATE INDEX IF NOT EXISTS index_capture_rejections_detected_at ON capture_rejections(detected_at);
  CREATE INDEX IF NOT EXISTS index_capture_rejections_package_name ON capture_rejections(package_name);
  ```
  No raw text columns anywhere. Migration concerns: same v25 ownership issue; Room schema must match column defaults exactly; adding an entity requires updating the `@Database(entities = [...])` list.

- **UI changes:** Pending-captures sheet filters and status chips; reason pills; optional separate capture log sheet; settings entry with counts. No navigation restructure (sheets are the app's existing pattern).

- **Tests:** Parser outcome per exclusion class; ingestor stores a metadata-only row for non-sensitive unrecognized notifications and nothing for OTP/CVV; confirm/discard/duplicate transitions; DAO filters; privacy schema assertion; migration data preservation; ViewModel re-match and retry.

- **Effort:** M (1–3 days) for the adapted subset. **Risk: medium.** Main risks: product-rule tension around reparse/raw text; migration collision; UI scope creep; the reason enum can leak hints about sensitive notifications if not curated.

- **Dependencies/blockers:** F4 (reason taxonomy), F2 (merge score/columns), F1 (outcome API and fast tests). Explicit user decision on whether any raw-text opt-in is ever allowed; default recommendation: no.

---

### F4. Notification filter/extraction hardening: exclusion taxonomy, refund override, reference/VPA order, merchant cleanup, balance look-back, text extraction order, package allowlist (pckt #2, Cashiro #5/#15; P0)

- **Verdict:** ADOPT
- **Does it suit Buckwheat?** Yes. This is the most directly applicable feature: it hardens exactly the notification-only pipeline Buckwheat already has, and it only operates in memory (no raw text stored, no SMS permission). What exists today (verified in `MoneyNotificationParser` and `MoneyNotificationListenerService`): OTP, sensitive-card/PIN, failed and request exclusions; balance-cue binding with intervening-amount handling; spend/income cue sets with nearest-cue direction; reversal treated as income; merchant cleanup (domain suffix, comma, via/using, direction verbs, junk prefixes, sender-id/generic-title rejection); masked account last-4 extraction; `CaptureSourcePolicy` package allowlist with hints; listener skips self, non-clearable and group summaries. What is missing versus pckt/Cashiro: future/scheduled, statement/bill, promotional and mandate-setup exclusions; a refund override that is not just `"revers" in text`; reference extraction (UPI path → keyed ref → bare RRN); explicit VPA extraction and merchant-from-VPA cleanup; `EXTRA_INFO_TEXT`; candidate-based text selection; confidence scoring; package display aliases. The **balance look-back** sub-item should be **SKIPped**: Buckwheat's current balance logic (a balance cue binds only to the next amount, with intervening amounts breaking the binding) is already stronger than pckt's 28-character look-back.
- **Can we borrow the whole thing?** Partially. pckt is GPL-3.0 Dart: the rules are ideas, reimplemented in Kotlin against Buckwheat's own notification corpus (GPL family, but do not copy files or comment text). Cashiro is AGPL-3.0: ideas only, never code. DLT sender conventions are not applicable because Buckwheat takes no SMS permission; the package allowlist is the equivalent signal.
- **Implementation approach:**
  1. **Ordered exclusion taxonomy** in `parse()`: sensitive/OTP → failed → request → future/scheduled → mandate setup → statement/bill (unless a completed verb + amount) → promo (unless a completed verb + amount). Add cue lists for `will be debited`, `is scheduled`, `due on`, `payment due`, `reminder`, `upcoming`, `would be debited`, `mandate ... registered/created`, `autopay ... set up`, `e-mandate`, `si registered`, `total amount due`, `minimum due`, `statement generated`, `e-statement`, `bill generated`, `outstanding of`, `offer`, `cashback up to`, `win `, `apply now`, `limited period`, `congratulations`, `t&c`. Define `completedVerb = debited|credited|paid|sent|received|spent|withdrawn|deposited` plus an amount present as the exception gate.
  2. **Refund override:** treat `refund|reversed|reversal|credited back` as income when the picked amount is nearest a refund/reversal cue or when there is no strong debit cue; do not let a stray "refund initiated" line flip a completed debit. Add both positive and negative tests.
  3. **Reference extraction order:** UPI path (`upi/p2m|p2a|cr|dr/<digits>/<name>`) → keyed (`upi ref`, `ref no`, `rrn`, `utr`, `txn id`, `imps ref`) with ≥6 digits/alphanumerics → bare 12-digit only when the text mentions UPI. Store in `ParsedCapture.reference` (consumed by F2).
  4. **VPA extraction:** `\b([a-z0-9][a-z0-9._-]{1,63}@[a-z][a-z0-9]{1,30})\b`; derive merchant from the VPA local part, stripping payment-app noise (`paytmqr`, `gpay`, `phonepe`, `bharatpe`, `qr`, `merchant`, `upi`) and rejecting all-digit local parts. Add a small re-authored brand alias map for dedup (e.g., instamart→swiggy, grofers→blinkit, one97→paytm).
  5. **Merchant cleanup:** add legal-suffix stripping (`PVT LTD`, `PRIVATE LIMITED`, `LTD`, `LIMITED`), reference/UPI/date suffix cuts, and date-like token rejection. Keep the existing junk-prefix and sender-id guards.
  6. **Text extraction order:** instead of a fixed `BIG_TEXT ?: TEXT ?: SUB_TEXT`, collect candidates (`title`, `EXTRA_TEXT`, `EXTRA_BIG_TEXT`, `EXTRA_SUB_TEXT`, `EXTRA_INFO_TEXT`) and parse `title + candidate` for each; pick the result with the highest confidence (amount + direction + reference + account hint weighted). Move the money-cue prefilter *after* candidate collection so a message whose amount lives only in `infoText` is not dropped. `EXTRA_TEXT` is `android.text`, so it is already covered.
  7. **Package allowlist:** keep `CaptureSourcePolicy` as the gate; add `displayAlias(packageName)` for UI/log readability. A user-editable allowlist is P2 and would be a settings addition, not part of this slice.
  8. **Confidence:** 0.45 base, +0.25 known source, +0.15 reference, +0.10 account hint, +0.05 merchant, −0.15 unknown source with neither reference nor hint; clamp 0..1. Since every capture already requires explicit confirmation, confidence only annotates/orders or routes to a "needs review" chip; it must not auto-post.
- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt` | Modify (after F1) | Exclusion taxonomy, refund override, reference/VPA extraction, confidence |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/MoneyNotificationListenerService.kt` | Modify | Candidate extraction incl. `EXTRA_INFO_TEXT`; prefilter after candidates |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureSourcePolicy.kt` | Modify | Display aliases; curate package list |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Pass reference/confidence into the capture |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/PendingCapture.kt` | Modify | `reference`, `confidence` (shared with F2/F3) |
| `app/src/main/res/values/strings.xml` | Modify | Confidence/review labels |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/corpus/NotificationCorpus.kt` | Modify/New | One group per exclusion class, refund cases, reference/VPA cases |
| `parser/src/test/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParserTest.kt` | Modify (moved) | New cases |
| `app/src/test/java/com/danilkinkin/buckwheat/capture/CaptureSourcePolicyTest.kt` | Modify | Alias + package curation |

- **Data model/migration:** Only `reference` and `confidence` columns on `pending_captures` (folded into the v26 migration of F2/F3). Parser-only changes otherwise.
- **UI changes:** Show reference and a confidence/review chip in the pending capture card. No new screens.
- **Tests:** For every exclusion class, one positive (must reject) and one negative control (completed debit containing the same wording must still capture). Refund override positive/negative. Reference order: UPI path beats keyed ref beats bare RRN. VPA merchant cleanup (numeric VPA → null; `tea.stall@okhdfc` → `tea.stall`; `swiggy.stores@axb` → `Swiggy Stores`). Merchant legal-suffix cleanup. Candidate selection: amount only in `infoText` still parses; `bigText` with a promotional tail does not beat `text`. Confidence bands. Balance sandwich stays green (existing tests).
- **Effort:** M (1–3 days). **Risk: medium.** Main risks: over-rejection (a promo word inside a real debit), reference regex false positives (dates/account numbers), refund override misclassifying a debit that merely mentions a refund, and corpus coverage gaps. Mitigate with the "completed verb + amount" exception and positive/negative pairs.
- **Dependencies/blockers:** F1 for fast corpus iteration (nice-to-have, not required); F2/F3 consume `reference`/`confidence`. The parser file is clean, so this slice can start immediately.

---

# Integration feasibility analysis 2 — data integrity (F5–F8)

Read-only analysis. No files were edited, no Gradle/build/test was run.

**Target:** Buckwheat (`D:\Just-try\buckwheat`, GPL-3.0), Android/Kotlin, Room 2.8.5, Compose, Hilt.
**Sources analyzed elsewhere:** pckt (GPL-3.0, Dart/Flutter/drift) and Cashiro (AGPL-3.0, Kotlin/Room), summarized in `REPO_BORROW_ANALYSIS.md` (read by grep, not linearly).
**Working-tree caveat:** at analysis time `git status --short` showed uncommitted work owned by another session in
`accounts/AccountBalances.kt`, `data/entities/Account.kt`, `di/BackupRepository.kt`, `di/DatabaseModule.kt`,
`editor/account/AccountSelector.kt`, `settings/AccountsSheet.kt`, `accounts/AccountBalancesTest.kt`, plus untracked
`BalanceSnapshot.kt`, `BalanceSnapshotDao.kt`, `strings_accounts.xml`. Those files were still changing while being read
(AccountBalances.kt and AccountsSheet.kt both grew between two reads). Statements about them are point-in-time and must be
re-verified before implementation. No dirty file was modified by this analysis.

**License rules used below:** GPL-3.0 (Buckwheat) can incorporate GPL-3.0 (pckt) code, but not AGPL-3.0 (Cashiro) code.
AGPL-3.0 → GPL-3.0 is the incompatible direction. Both sources are also non-Kotlin or structurally different, so all
borrowing here is concept-level reimplementation regardless.

**Verified existing code read for this report:** `accounts/AccountBalances.kt`, `accounts/AccountColors.kt`,
`data/entities/Account.kt`, `data/dao/AccountDao.kt`, `data/entities/BalanceSnapshot.kt`, `data/dao/BalanceSnapshotDao.kt`,
`di/SpendsRepository.kt` (relevant sections), `data/SpendsViewModel.kt` (relevant sections), `settings/AccountsSheet.kt`,
`settings/AccountsViewModel.kt`, `wallet/Wallet.kt`, `wallet/Total.kt`, `backup/BackupCrypto.kt`, `backup/BackupData.kt`,
`di/BackupRepository.kt`, `settings/BackupRestoreSetting.kt`, `settings/RestoreBackupFlow.kt`,
`settings/BackupRestoreViewModel.kt`, `export/PeriodCsv.kt`, `data/AppLockRepository.kt`, `data/AppLockViewModel.kt`,
`util/PinHash.kt`, `util/AppLockBiometricKey.kt`, `ui/AppLockScreen.kt`, `MainActivity.kt`, `Application.kt`,
`di/AppModule.kt`, `di/DatabaseModule.kt`, `di/RoomConverters.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`,
`res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, `history/History.kt`, `history/SpentItemActions.kt`,
`history/BulkSelection.kt`, `home/MainScreen.kt` (snackbar section), `billbreakdown/data/BillRepository.kt`,
`billbreakdown/data/BillDetail.kt`, tests `di/BackupRepositoryTest.kt`, `backup/BackupDataTest.kt`,
`accounts/AccountBalancesTest.kt`, `di/DatabaseMigrationTest.kt`, `data/AppLockRepositoryTest.kt`,
`util/AppLockPolicyTest.kt`.

---

## F5. Balance ledger

### F5. Balance ledger (Cashiro #4/#20; pckt money discipline, priority P1)

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes for the anchor + credit-card + net-worth parts; no for a stored append-only ledger.

  **Already in Buckwheat:** balances are derived, not stored. `AccountBalances.calculate(accounts, transactions, archivedTransactions, snapshots)` starts each account at `initialBalance` (or the latest snapshot balance) and applies every INCOME/SPENT/TRANSFER, skipping `SET_DAILY_BUDGET` and `isBudgetMarker` rows, de-duplicating archived copies of still-active rows by multiset key, and absorbing movements at/before the latest checkpoint. `calculateFromTotals()` does the same over SQL `GROUP BY` rows (`AccountMoneyTotal`, `TransactionDao.accountMoneyTotalsNow()`). The anchor concept already exists: `BalanceSnapshot` (`id`, `account_id`, `balance`, `snapshot_date`, `note`, `created_at`, indexed by account), `BalanceSnapshotDao`, the `balance_snapshots` table in the in-flight v25 migration, and checkpoint save/delete UI being added to `AccountsSheet.kt` right now. `Account.creditLimit` exists as a column (v25) but is never read or written by any UI or math. Transfers exist as one `TRANSFER` row (`SpendsRepository.transfer`), deletable from Accounts. Wallet shows per-account balances (`Wallet.kt` lines ~158–285).

  **Delta:**
  1. Credit-card model: available credit and utilisation are not computed or shown; `creditLimit` is dead data.
  2. Net worth (assets − liabilities) does not exist anywhere.
  3. There is no bank-reported anchor ingestion: notification capture deliberately rejects balance-only alerts (`MoneyNotificationParser` balance cues), and statement import discards opening/closing/running balance columns (`StatementParser.kt` comments around lines 48/113/344). The only anchor source today is manual reconcile in Accounts.
  4. A stored append-only ledger with running balances, forward recalculation and reversal rows is **not needed**. Because the balance is recomputed from the row set on every read, a backdated insert is automatically re-applied in date order (Cashiro's forward recalculation), and a delete/undo automatically reverses its own effect (Cashiro's reversal rows). Adding a second stored balance state would create a reconciliation burden with no user-visible gain, and Buckwheat has no bank-SMS stream that would require row-level provenance.
  5. Multi-currency correctness for net worth: accounts carry `currencyCode`; summing raw balances across different currencies would be wrong. pckt's "foreign excluded until converted" discipline applies.

- **Can we borrow the whole thing?**
  Partially. The *ideas* transfer (anchor wins, otherwise derive; credit-card sign convention; net worth split; foreign amounts excluded until converted), but no code: Cashiro is AGPL-3.0 (cannot be merged into GPL-3.0 Buckwheat) and Flutter/Dart/Drift; pckt is GPL-3.0 but also Dart/drift. Buckwheat already implements the anchor half in Kotlin.

- **Implementation approach:**
  1. Write pure math first in `AccountBalances`:
     - `creditCardState(balance, limit)`: `outstanding = max(0, -balance)`, `available = limit - outstanding` (a positive/overpaid balance raises available above the limit, display as "overpaid" instead of clamping), `utilisation = outstanding / limit` when `limit > 0`.
     - `netWorth(accounts, balances, homeCurrency)`: group by account currency; convert only accounts whose currency is blank or equals the display currency; return per-currency totals plus an excluded list. Assets = Σ positive balances, liabilities = Σ negative balances, net = assets − liabilities (equals Σ balance per currency, but the split is what the UI shows).
  2. Persist `creditLimit` end-to-end: `SpendsRepository.createAccount`/`updateAccount` (create currently has no credit-limit parameter), `AccountsViewModel.create/update`, account form field (only for `AccountType.CARD`).
  3. UI summary in Accounts header: net worth card with assets/liabilities lines, per-card "available of limit" + utilisation bar.
  4. Bank anchor: when a statement import contains a closing balance, surface "Set balance from statement" (checkbox, default off) and write a `BalanceSnapshot` after the import commits. Same optional anchor from the reconcile dialog already being added.
  5. Optional: push snapshot absorption into SQL (`snapshot_date` bound per account) if full-history loading becomes a measured problem. Do not do it speculatively.

- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `app/src/main/java/com/danilkinkin/buckwheat/accounts/AccountBalances.kt` | Modify | Add `AccountSummary`/`CreditCardState`/`netWorth` pure functions. **Dirty file, another session owns it.** |
| `app/src/main/java/com/danilkinkin/buckwheat/accounts/AccountColors.kt` | Modify (small) | Icon/tone for credit-card rows if the card type needs a distinct marker. |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/Account.kt` | Modify | Already carries `creditLimit`; add only a currency-aware liability helper if kept on the entity. **Dirty.** |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/BalanceSnapshot.kt` | Modify (optional) | Add `source` (MANUAL / STATEMENT / IMPORT) so anchors are explainable. **Untracked, another session owns it.** |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/BalanceSnapshotDao.kt` | Modify (optional) | `latestPerAccount()` query, or keep loading all snapshots. **Untracked.** |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/TransactionDao.kt` | Modify (optional) | Snapshot-aware totals query if profiling demands it. |
| `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt` | Modify | Pass `creditLimit` through create/update; expose summary flow; save statement anchor. |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/AccountsViewModel.kt` | Modify | Credit-limit parameter, summary state, snapshot source. |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/AccountsSheet.kt` | Modify | Credit-limit field, available-credit/utilisation, net-worth header. **Dirty, actively edited.** |
| `app/src/main/java/com/danilkinkin/buckwheat/wallet/Wallet.kt` | Modify | Card account chip shows available credit; optional net-worth line. |
| `app/src/main/java/com/danilkinkin/buckwheat/statementimport/StatementParser.kt` | Modify | Expose an optional closing balance instead of discarding it. |
| `app/src/main/java/com/danilkinkin/buckwheat/statementimport/StatementImportViewModel.kt` | Modify | Optional post-import checkpoint. |
| `app/src/main/res/values/strings.xml` | Modify | `account_credit_limit`, `account_available_credit`, `account_utilisation`, `net_worth_title`, `net_worth_assets`, `net_worth_liabilities`, `net_worth_excluded_currency`, `account_balance_from_statement`. |
| `app/src/test/java/com/danilkinkin/buckwheat/accounts/AccountBalancesTest.kt` | Modify | See tests. **Dirty.** |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.java` (`.kt`) | Modify | Extend the `for (version in 1 until 24)` loop to the current version; it currently misses 23→24 and 24→25. |

- **Data model/migration:**
  No new table is required. Current v25 state already has `balance_snapshots(id, account_id, balance TEXT, snapshot_date INTEGER, note TEXT, created_at INTEGER)` with `index_balance_snapshots_account_id`, and `accounts.credit_limit TEXT NOT NULL DEFAULT '0'`. Optional later migration: `balance_snapshots.source TEXT NOT NULL DEFAULT 'MANUAL'`. Money stays `BigDecimal` stored as TEXT via `RoomConverters`; do not move to minor units (the string representation is already exact, and changing it would touch every table).
  Migration concern: any future column must ship with an exported schema JSON and a `MigrationTestHelper` step; the in-flight v25 was not yet covered by `DatabaseMigrationTest` when read.

- **UI changes:**
  Accounts sheet header: net-worth card (assets, liabilities, net; excluded-currency note). Account rows: card rows show "₹x available of ₹y" with a utilisation bar; negative balances already render in error color. Account form: credit-limit input for `CARD`, and the reconcile dialog becomes "set checkpoint" (already in flight). Wallet: the account switcher chip shows available credit for cards. Credit limit is a budgeting hint, not spendable money: never fold it into the budget or net worth.

- **Tests:**
  - Snapshot absorption: movement exactly at snapshot timestamp is absorbed; one millisecond later counts; multiple snapshots → latest wins; tie on date → highest id; archived account snapshot still applies.
  - Credit card: outstanding = max(0, −balance), available = limit − outstanding, overpaid card, zero limit (no division).
  - Net worth: mixed signs, card liability, foreign-currency exclusion, empty accounts.
  - Transfer + snapshot interaction.
  - Statement closing balance → snapshot (parser unit test).
  - Migration v24→v25 opens and preserves data (extend the existing loop).

- **Effort:** M (1–3 days) for credit limit + net worth + statement anchor on top of the in-flight checkpoint work. Risk: medium. Main risks: overlapping edits with another agent's dirty balance/snapshot slice; multi-currency net-worth mistakes; BigDecimal sign-convention bugs in credit math.

- **Dependencies/blockers:**
  Blocks/blocked by the in-flight BalanceSnapshot slice (dirty files). No new dependency. F6 must include `balance_snapshots` in backups or restores would silently drop anchors.

---

## F6. Backup/restore hardening

### F6. Backup/restore hardening (pckt #12, Cashiro #18, priority P1)

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes. Backup/restore is a core data-safety surface in a local-first app with no cloud sync, and the existing implementation is already transactional and validates more than most apps. Hardening it is high value. The Cashiro-scale importer (modes + merge + selective) is a later phase, not the first one.

  **Already in Buckwheat:**
  - JSON container with `app: "buckwheat"`, `version: 1` (`BACKUP_VERSION`), `exportedAt`, per-table arrays, typed preference values (`BackupValue`).
  - `parseBackupData` rejects a wrong app tag and a version that is not exactly 1; it returns null for any parse failure.
  - Defaulted trailing fields (`accounts`, `billDetails`, `billItems`) so older backups parse.
  - Optional AES-GCM password encryption with `BWENC1` magic + PBKDF2-HMAC-SHA256 120k (`BackupCrypto`).
  - Export from DAOs + both DataStores; restore validates bill parent/item links, snapshots both DataStores, applies prefs first, strips app-lock and API-key keys, validates money-string types, wipes and reinserts inside one Room `withTransaction`, and rolls prefs back on failure.
  - UI: file picker with 50 MB cap, password dialog, generic confirm dialog with spinner.

  **Delta:**
  1. One `version` field conflates format version and DB schema version, and equality rejects *older* backups after any schema bump. pckt separates `formatVersion`/`schemaVersion` and only rejects *newer* schemas.
  2. No checksum for plaintext backups (GCM protects encrypted ones).
  3. No summary dialog (counts, date range, accounts, exportedAt, mode).
  4. Validation is partial: archived `period_id` existence, transaction→account references, duplicate PKs, and per-row enum/money validity are not checked (an unknown `type` throws and the whole backup becomes "invalid", with no diagnosis).
  5. No privacy modes; `FULL` is the only export.
  6. No `MERGE`/`SELECTIVE`; `REPLACE` is the only restore mode.
  7. No `PRAGMA defer_foreign_keys` (manual insert ordering instead), which is fine for replace but required for remapping/merge.
  8. Backup omits `balance_snapshots` (v25 table) and drops `Account.creditLimit`, `Account.icon` and `Account.color` because `Account.toJson()` does not serialize them. A restore today loses those fields.
  9. `settingsPreferences` are restored wholesale (minus sensitive keys), including values that only make sense with the old database (period dates, last-used account).

- **Can we borrow the whole thing?**
  Partially. pckt's sequence (format/schema split → validate → summary → single transaction with deferred FKs) is worth porting conceptually; pckt is GPL-3.0, so even code reuse would be license-compatible, but it is Dart/drift and Buckwheat has its own JSON format. Cashiro's ZIP+checksum+modes+ID-remap importer is AGPL-3.0: concepts only, no code. Buckwheat also deliberately excludes attachments/avatars, so a ZIP container is unnecessary.

- **Implementation approach:**
  1. **Header split.** Keep the existing top-level keys for backward compatibility but add: `formatVersion` (container shape), `schemaVersion` (DB version at export), `appVersion`, `checksum` (`sha256:<hex>` over the canonical payload), `mode` (`FULL|MASKED|ANONYMOUS`). A legacy file without these keys is treated as `formatVersion = 1`, `schemaVersion = 1` (permissive) and restored through the same path.
  2. **Typed parse result.** Replace `BackupData?` with `sealed interface BackupParseResult { Success(data, summary); Failure(reason) }`, reasons: `NOT_BUCKWHEAT`, `FORMAT_TOO_NEW`, `SCHEMA_TOO_NEW`, `CHECKSUM_MISMATCH`, `MALFORMED_JSON`, `MISSING_TABLE`, `INVALID_ROW`. The UI can then say "This backup was made by a newer version" instead of "invalid".
  3. **Not-newer check.** `schemaVersion > currentDbVersion` → reject with a clear message; `schemaVersion < currentDbVersion` → accept and let Room defaults fill new columns (this is what defaulted fields already do). Add `const val DB_VERSION` in `DatabaseModule` and use it in both `@Database(version = ...)` and the backup header.
  4. **Checksum.** Canonicalize the payload (stable key order, no whitespace), SHA-256 it, store hex in the header. Verify before decoding. State clearly in the UI that a checksum detects corruption, not a malicious edit (an attacker can recompute it; authenticity would need a signature).
  5. **Row + cross-table validation.** Decode each array with a per-row `runCatching` that collects `(table, index, reason)` instead of aborting everything. Enforce: enum names valid, money parseable, non-negative ids, unique PKs per table, `archived.period_id ∈ periods`, `tx.account_id/to_account_id ∈ accounts ∪ {null}`, `bill.parent ∈ tx ∪ archived`, `bill_item.bill_detail_id ∈ bill_details`.
  6. **Summary object** built during validation: table counts, date range, account names/count, exportedAt, schema/format/mode. Show it in the confirm dialog (replaces the generic message).
  7. **Restore transaction.** `database.withTransaction { db.execSQL("PRAGMA defer_foreign_keys = ON"); wipe; remap; insert }`. Deferred FKs remove the ordering constraints and let the archived→period FK validate at commit. Keep the existing prefs snapshot/rollback around it.
  8. **Modes.** Export transformer applied to the in-memory `BackupData` before serialization:
     - `FULL`: as today.
     - `MASKED`: keep amounts, dates, types, categories; replace comments/merchant names/account names/last4/goal names/tag names/recurring comments with `"•••"`; drop `receiptImagePath` (device-local); drop non-functional preference keys.
     - `ANONYMOUS`: MASKED plus placeholder account names (`Account 1…n`), placeholder categories/tags, and optionally date shifting to preserve intervals. Do not pretend it is k-anonymous.
  9. **Restore modes.**
     - `REPLACE`: current path (summary + deferred FK + full validation).
     - `MERGE`: insert parents and build `oldId → newId` maps: account by `(name,type,last4Digits)`, period by `(startDate,finishDate)`, archived transaction → mapped period, transaction by natural key `(type,value,date,comment,accountId,toAccountId)` (keep local on duplicate by default), bill by mapped parent uid, item by `(billId,itemName,lineTotal,position)`. Remap `archived.period_id`, `bill.parent_transaction_id`, `bill_item.bill_detail_id`. Never remap transaction uids when the local row wins.
     - `SELECTIVE`: table checkbox list (and optional date range for transactions/archived) feeding the MERGE machinery for the enabled tables only.
  10. **Complete the payload.** Add `balanceSnapshots`; extend the account codec with `creditLimit`, `icon`, `color`. Decide explicitly on `pendingCaptures`/`agent*` (recommend: exclude, document why).

- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` | Modify | Header/payload split, `schemaVersion`, mode, typed parse result, per-row validation, snapshot + full account codec, backward-compatible legacy parse. |
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupFormat.kt` | New | Header model, format/schema constants, canonical JSON + SHA-256, `BackupParseResult`/`BackupSummary` types. |
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupSanitizer.kt` | New | `FULL`/`MASKED`/`ANONYMOUS` transforms over `BackupData`. |
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupCrypto.kt` | Modify (none required) | Container magic can stay `BWENC1`; it wraps opaque bytes. |
| `app/src/main/java/com/danilkinkin/buckwheat/di/BackupRepository.kt` | Modify | Export modes, summary, merge/selective restore with ID remapping, deferred FK, complete table list. **Dirty.** |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | `DB_VERSION` constant; no schema change needed for Phase 1. **Dirty.** |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/BackupRestoreViewModel.kt` | Modify | Parse/summary/restore APIs, mode arguments. |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/BackupRestoreSetting.kt` | Modify | Export privacy-mode picker. |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/RestoreBackupFlow.kt` | Modify | Summary dialog, restore-mode selector, selective checklist. |
| `app/src/main/res/values/strings.xml` | Modify | Mode names, summary labels, typed errors (`restore_from_newer_version`, `restore_checksum_failed`, `restore_missing_table`, `restore_invalid_row`). |
| `app/src/test/java/com/danilkinkin/buckwheat/backup/BackupDataTest.kt` | Modify | Header/schema/legacy/mode/validation cases. |
| `app/src/test/java/com/danilkinkin/buckwheat/di/BackupRepositoryTest.kt` | Modify | Replace/merge/selective, remap, failure-keeps-data. |
| `app/src/test/java/com/danilkinkin/buckwheat/backup/BackupSanitizerTest.kt` | New | No sensitive field survives MASKED/ANONYMOUS. |
| `app/src/test/java/com/danilkinkin/buckwheat/backup/BackupMergeTest.kt` | New | ID remapping for periods, bills, accounts. |
| `app/src/test/java/com/danilkinkin/buckwheat/backup/BackupCryptoTest.kt` | Modify (optional) | Round-trip of a checksummed payload through encryption. |

- **Data model/migration:**
  No schema change for validation/checksum/summary/deferred FK. `MERGE`/`SELECTIVE` may later want natural-key indexes and `updated_at` columns (`transactions`, `accounts`, `budget_periods`) in a new migration for conflict resolution; Phase 1 can keep-local-on-duplicate without them. Backup format goes 1 → 2 (header), with format 1 still accepted. Keep restore id-preserving for REPLACE: `archived.period_id` and `bill_items.bill_detail_id` depend on preserved ids. For MERGE, never preserve auto-generated ids; allocate and remap.

- **UI changes:**
  Export sheet: privacy-mode selector (FULL/MASKED/ANONYMOUS) with a one-line explanation of each. Restore flow: after file/password, a summary dialog ("12 accounts, 4 231 transactions, 1 203 archived, period 2024-01-01…2026-12-01, exported 2026-11-02, mode FULL, schema 25") with mode selector and "Restore"/"Cancel". Selective mode shows a table checklist. Errors become specific snackbars instead of one "invalid" message.

- **Tests:**
  - Round-trip each mode; MASKED/ANONYMOUS output contains no comment, account last4, merchant or tag text.
  - Legacy v1 file without a header still restores.
  - Newer `schemaVersion` rejected with `SCHEMA_TOO_NEW` and nothing changed.
  - Bad checksum rejected; truncated JSON rejected.
  - Missing table / dangling `period_id` / dangling bill parent / duplicate uid rejected with the right reason.
  - Failure mid-insert leaves all previous rows and prefs unchanged (existing pattern in `BackupRepositoryTest`).
  - MERGE remaps period and bill ids and does not duplicate transactions; SELECTIVE touches only selected tables.
  - Account codec preserves `creditLimit/icon/color`; `balance_snapshots` round-trips.

- **Effort:** L (1–2 weeks) for the full scope; M for Phase 1 (header/schema split, typed errors, checksum, summary, validation, deferred FK, payload completion). Risk: high. Main risks: data loss on a bad restore; merge heuristics silently duplicating or collapsing transactions; forgetting a table in wipe/reinsert; a concurrent session editing `BackupRepository.kt`/`DatabaseModule.kt`.

- **Dependencies/blockers:**
  Depends on F5's `balance_snapshots` shape being final. No new dependency (`org.json` and JCA SHA-256 already available). The dirty `BackupRepository.kt`/`DatabaseModule.kt` are owned by another session: coordinate before editing. The app-lock key stripping in restore must be kept.

---

## F7. Security failure handling

### F7. Security failure handling (pckt #13, priority P1 for failure handling; SQLCipher P2)

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Partly. The failure-handling ideas are cheap and clearly right; full SQLCipher is a large, irreversible-risk decision.

  **Already in Buckwheat:**
  - App lock: PBKDF2 PIN hash with legacy upgrade on successful verify (`util/PinHash.kt`), 3 attempts → 5-minute lockout (`appLockLockoutMillis`), biometric unlock bound to an AndroidKeyStore AES-GCM key that requires a real OS biometric and is invalidated by enrollment changes (`util/AppLockBiometricKey.kt`), self-disable when the key is missing/invalidated (`AppLockViewModel.refresh`), lock on background (`MainActivity.onStop → armLock`), smart-timeout re-lock (10 s…5 min options), lockout ticker, tests.
  - `FLAG_SECURE` is applied while the lock screen is shown (`ui/AppLockScreen.kt` lines ~138–145), then cleared.
  - Room DB is plaintext (`di/AppModule.provideYourDatabase`, file `buckwheat-db`), no SQLCipher, no `openHelperFactory`, no destructive fallback (a schema mismatch fails loudly, which is good, but a corrupt/unreadable file has no handler).
  - `allowBackup="true"`; only `datastore/settings.preferences_pb` is excluded from cloud backup and device transfer. The Room DB and budget DataStore are included.
  - No `androidx.security-crypto`, no DB keystore key, no plaintext→encrypted migration (nothing to migrate yet), no unreadable-DB handling.

  **Delta (pckt #13 → Buckwheat):**
  1. DB encryption at rest (SQLCipher) with a keystore-held key: absent.
  2. Key verification before opening: absent (a lost key currently surfaces as a generic SQLite "file is not a database" crash).
  3. Safe plaintext→encrypted migration with rollback: absent.
  4. Never delete an unreadable DB: absent.
  5. Cloud backup of the DB: currently allowed.
  6. `FLAG_SECURE` scope: lock screen only.
  7. Re-lock policy: already implemented; no delta beyond maybe a "lock immediately" option.

- **Can we borrow the whole thing?**
  Partially. pckt is GPL-3.0, but Flutter/Dart with drift + SQLCipher build hooks: no Kotlin code to take. Cashiro's practices are concepts only (AGPL-3.0). The SQLCipher mechanics are documented by the library itself (`net.zetetic:sqlcipher-android`): `SupportOpenHelperFactory(passphrase)` for Room, `System.loadLibrary("sqlcipher")`, and `ATTACH … KEY …; SELECT sqlcipher_export('encrypted'); DETACH` for plaintext migration. Reimplement in Kotlin.

- **Implementation approach:**
  - **Phase A (cheap, no new dependency):**
    1. Set `allowBackup="false"` (or exclude the DB, both DataStores and shared prefs from cloud backup and device transfer). The app's own JSON backup is the intended migration path. Keep the existing exclusion rules for older APIs.
    2. Extend `FLAG_SECURE` to the whole activity when an app lock is configured (not only while the lock screen is visible), so recents never shows a balance snapshot.
    3. Add a Room open-failure handler: if the DB cannot be opened, rename the file (plus `-wal`/`-shm`) aside as `buckwheat-db.unreadable-<timestamp>` and start a fresh DB; show a dialog pointing to Restore backup. Never delete.
    4. Keep the existing biometric key-loss self-disable path; add a user-visible explanation instead of silently turning biometrics off.
  - **Phase B (needs explicit approval for a new dependency):**
    5. Generate a random 32-byte DB passphrase; wrap it with a non-biometric AndroidKeyStore AES-GCM key (biometric-gated would break background work); store `{iv, wrapped, keyCheck}` in the settings DataStore, where `keyCheck = HMAC-SHA256(passphrase, "buckwheat-db-key-check")`. A missing/undecryptable key or mismatched check is detected before opening.
    6. Build Room with `.openHelperFactory(SupportOpenHelperFactory(passphrase))`; call `System.loadLibrary("sqlcipher")` at startup.
    7. One-time plaintext migration on app start, guarded by a `pending` marker: open the plaintext DB, `ATTACH` the encrypted target, `sqlcipher_export`, verify per-table row counts + `PRAGMA user_version` + `quick_check` + `cipher_integrity_check`, close, rename plaintext to `.migrating` (keep it), swap, reopen and verify; on any failure restore the plaintext file and retry next start; delete the plaintext copy only after a second successful verification.
    8. Never delete: unreadable encrypted DB → rename aside, keep the wrapped key (so a later keystore recovery is possible), offer restore.

- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `app/src/main/AndroidManifest.xml` | Modify | `allowBackup="false"` or DB/DataStore excludes in the backup rules; keep `dataExtractionRules`. |
| `app/src/main/res/xml/backup_rules.xml` | Modify | Exclude `database/buckwheat-db*`, `datastore/budget.preferences_pb`, `sharedpref/*`. |
| `app/src/main/res/xml/data_extraction_rules.xml` | Modify | Same for cloud backup and device transfer. |
| `app/src/main/java/com/danilkinkin/buckwheat/MainActivity.kt` | Modify | Apply `FLAG_SECURE` for the session when app lock is on (re-lock policy already exists). |
| `app/src/main/java/com/danilkinkin/buckwheat/ui/AppLockScreen.kt` | Modify (optional) | Keep the lock-screen flag; remove duplicate clearing once the activity owns it. |
| `app/src/main/java/com/danilkinkin/buckwheat/di/AppModule.kt` | Modify | Open-failure handler now; `openHelperFactory` in Phase B. |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify (no schema change) | Nothing required for encryption; keep migrations. **Dirty.** |
| `app/src/main/java/com/danilkinkin/buckwheat/data/db/DatabaseKeyManager.kt` | New | Keystore wrap/unwrap, key check, failure classification. |
| `app/src/main/java/com/danilkinkin/buckwheat/data/db/DatabaseEncryptionMigrator.kt` | New | Plaintext→encrypted export/verify/swap/rollback. |
| `gradle/libs.versions.toml` | Modify (Phase B only) | Add `net.zetetic:sqlcipher-android` (verify latest version then). |
| `app/build.gradle.kts` | Modify (Phase B only) | Add the dependency; check ABI splits/native size. |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` | Modify | Extend to the current version; add encryption-migration tests (file DB under Robolectric or instrumentation). |
| `app/src/test/java/com/danilkinkin/buckwheat/data/db/DatabaseKeyManagerTest.kt` | New | Wrap/unwrap, wrong key, missing keystore entry, key-check mismatch. |

- **Data model/migration:**
  No entity change. New persisted keys in the settings DataStore: `dbKeyWrapped`, `dbKeyIv`, `dbKeyCheck`, `dbEncryptionPending`. Room migrations still run inside the encrypted file after the swap. Backup/restore is unaffected because backups are JSON, not DB files. Migration risks: Robolectric support for SQLCipher native libs on x86_64, ABI split size, and the fact that losing the keystore key makes the DB permanently unreadable (hence never delete).

- **UI changes:**
  App-lock settings: "Database encryption" status row and, if biometrics were disabled due to a lost key, an explanatory message. On unreadable DB: blocking dialog with "Restore backup" and "Start fresh" (explicit), never a silent wipe. No visual change otherwise.

- **Tests:**
  - Key wrap/unwrap round-trip; wrong key detected via key check; missing keystore entry returns a typed error.
  - Migration: plaintext DB with representative tables → encrypted copy has identical row counts and integrity checks; simulated failure mid-swap restores the plaintext file; interrupted swap recovered on next start.
  - Unreadable file is renamed, not deleted.
  - Manifest/backup rules: assert the DB path is excluded (Robolectric or a resource test).
  - Existing app-lock tests keep passing.

- **Effort:** Phase A S (half day); SQLCipher phase L (1–2 weeks with migration testing). Risk: high. Main risks: permanent data loss from keystore/key handling; native library/build friction; migration interruption; hidden cloud-backup interactions.

- **Dependencies/blockers:**
  New dependency requires explicit user approval (repo rule: no new dependency without checking latest + toolchain). The `DatabaseModule.kt` dirty work must land first. The emulator is x86_64, so the SQLCipher ABI must be available there.

---

## F8. Soft delete + undo + sample/demo data purge

### F8. Soft delete + undo + sample/demo data purge (Cashiro #21, priority P2)

- **Verdict:** ADAPT (soft delete for undo durability; DEFER/SKIP the `is_sample` purge until demo data exists)

- **Does it suit Buckwheat?**
  Partly. Undo already exists; making it durable is a real improvement. Sample-data purge has no producer in this app.

  **Already in Buckwheat:**
  - Hard delete: `SpendsRepository.removeSpent` and `removeSpendsBulk` adjust the DataStore budget counters (today vs previous-day fold logic) and then `transactionDao.deleteById`.
  - Undo via snackbar: `MainScreen` collects `lastRemovedTransaction`/`lastRemovedBatch` and calls `undoRemoveSpent`/`undoRemoveSpentBulk`, which re-run `addSpent` (counter math + insert). `insertConfirmed` binds the saved non-zero uid, so the uid normally survives, but the counter math is re-derived by date, which can distort the daily-budget fold if the period day rolled over between delete and undo.
  - Bulk selection and bulk delete exist (`history/BulkSelection.kt`, `History.kt`).
  - Self-healing counters on startup: `SpendsRepository.reconcileCounters()` rebuilds `spent`/`spentFromDailyBudget` from rows.
  - No `is_sample`/demo data and no seeding anywhere (the tutorial is UI state only). Nothing to purge today.

  **Delta:**
  1. `is_deleted` tombstone and filtering: absent.
  2. Multi-level undo / exact counter restore: absent.
  3. Purge of old tombstones: absent (nothing to purge).
  4. `is_sample` + "Delete demo data": no producer, so no value until a demo/tutorial dataset or sample-data import is added.

- **Can we borrow the whole thing?**
  No. Cashiro is AGPL-3.0 (concepts only) even though it is Kotlin/Room. Soft delete is a standard pattern; implement independently. There is no code to port into Buckwheat's GPL-3.0 tree.

- **Implementation approach:**
  1. Migration: add `is_deleted INTEGER NOT NULL DEFAULT 0` and `deleted_at INTEGER` to `transactions` (active table only; archived rows are history and stay hard).
  2. DAO: every list/aggregate query used by the app filters `is_deleted = 0` (history, period, analytics, balances, AI context, backup export, reconcile). `deleteById` becomes a mark; add `restoreById`, `purgeDeletedBefore(cutoff)`.
  3. Repository: `removeSpent` saves a `RemovedEntry(transaction, counterSnapshot, billId?)`, writes counters and marks the row deleted in one Room transaction; `undo` restores the row and writes the saved counters back verbatim (no re-derivation, no date math). `reconcileCounters` filters deleted rows.
  4. Bill interaction: a deleted expense keeps its `bill_details` row (logical FK) while in the undo window; purge deletes bill + receipt image after the tombstone expires. Today a hard delete leaves the bill orphaned until `pruneOrphanBills`.
  5. Purge: on app start (or a WorkManager job) hard-delete tombstones older than 30 days together with their bills and receipt files.
  6. Undo stack: keep the last N removed entries in the ViewModel; snackbar still exposes the latest (current UX unchanged).
  7. `is_sample`: only if a demo dataset is introduced. Then add `is_sample` to `transactions`, `accounts`, `budget_periods`, exclude it from backup by default, and add Settings → "Delete demo data" that runs one transaction. Do not add a dead column now.

- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/Transaction.kt` | Modify | `isDeleted: Boolean = false`, `deletedAt: Date? = null` (only if soft delete is adopted). |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/TransactionDao.kt` | Modify | Filter `is_deleted = 0` in all queries; `markDeleted`, `restore`, `purgeDeletedBefore`, `getDeletedNow`. |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | Next migration after v25 adds the columns. **Dirty.** |
| `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt` | Modify | Transactional delete + counter snapshot, exact undo, purge, reconcile filter. |
| `app/src/main/java/com/danilkinkin/buckwheat/data/SpendsViewModel.kt` | Modify | Undo stack, purge trigger. |
| `app/src/main/java/com/danilkinkin/buckwheat/home/MainScreen.kt` | Modify | Snackbar action maps to the stack (optional; single undo still works). |
| `app/src/main/java/com/danilkinkin/buckwheat/history/History.kt` | Modify | Delete paths unchanged; ensure bulk selection sees only live rows. |
| `app/src/main/java/com/danilkinkin/buckwheat/history/BulkSelection.kt` | Modify (optional) | Nothing if DAO filtering is correct. |
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` | Modify | Export excludes tombstones (or includes `isDeleted` explicitly; recommend exclude). |
| `app/src/main/res/values/strings.xml` | Modify | `undo_delete_expired` if the window is surfaced; existing `remove_spent`, `remove_spent_undo`, `bulk_removed` stay. |
| `app/src/test/java/com/danilkinkin/buckwheat/di/SpendsRepositorySpentTest.kt` | Modify | Undo restores uid and exact counters. |
| `app/src/test/java/com/danilkinkin/buckwheat/di/BulkSpentOperationsTest.kt` | Modify | Bulk tombstone/restore. |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` | Modify | Next-version migration preserves rows. |
| `app/src/test/java/com/danilkinkin/buckwheat/di/SoftDeletePurgeTest.kt` | New | Purge cutoff, bill + receipt cleanup, live rows untouched. |

- **Data model/migration:**
  `transactions.is_deleted INTEGER NOT NULL DEFAULT 0`, `transactions.deleted_at INTEGER` (nullable). No FK change. Do not index `is_deleted` alone (low cardinality); if a purge query is frequent, index `deleted_at`. Archived transactions: no change (they are immutable history). Backup: tombstones must never be exported, or a restore could resurrect deleted rows. If `is_sample` is added later: `transactions.is_sample`, `accounts.is_sample`, `budget_periods.is_sample`, default 0, excluded from backups.
  Migration concern: every new DAO query must be audited for the filter; a missed query silently resurrects deleted rows in analytics or balances.

- **UI changes:**
  No new screen required. Snackbar undo stays. Optional: "Deleted items" list with restore (only if multi-undo is exposed). The reconcile/accounts UI is unaffected. If demo data arrives: Settings row "Delete demo data" with a confirmation.

- **Tests:**
  - Delete marks, hides from history/analytics/balances/AI/backup, and undo restores the same uid + exact counters (including the rollover case).
  - Bulk delete/undo.
  - Purge removes only tombstones older than cutoff, plus their bill and receipt file.
  - `reconcileCounters` ignores tombstones.
  - Migration preserves rows and defaults `is_deleted = 0`.

- **Effort:** M (1–3 days) for soft delete + exact undo + purge; S for each extra (bill cleanup, undo stack); the `is_sample` part is deferred and would be S when a demo dataset exists. Risk: medium. Main risks: a missed query filter; counter drift; tombstone buildup if purge fails; the delete path already touches budget counters, so the regression surface is wide.

- **Dependencies/blockers:**
  F5 balance calculation reads the transaction list: it must consume the filtered DAO output (it will, if the DAO filters). F6 backup must exclude tombstones. The dirty `DatabaseModule.kt` is owned by another session. No new dependency.

---

## Cross-feature notes

- **Shared schema step:** F5's `balance_snapshots`/account columns (v25) are in flight. F8 needs a following migration. F6 needs no schema change but must serialize any new table. Sequence: land v25 → F6 Phase 1 → F7 Phase A → F5 credit/net worth → F8.
- **Backup is the common failure point:** any new table or column must be added to `BackupData` codecs and to `BackupRepository` wipe/insert lists in the same change, or restores silently drop it.
- **Dirty-tree coordination:** `AccountBalances.kt`, `Account.kt`, `BackupRepository.kt`, `DatabaseModule.kt`, `AccountsSheet.kt`, `AccountSelector.kt` are another session's slice. Do not edit them concurrently.
- **Verified existing gap worth a separate ticket:** `DatabaseMigrationTest.everySchemaStepMigratesAndValidates` loops `1 until 24` while the DB is at v25 (dirty), so 23→24 and 24→25 are untested by that loop.

---

# Integration feasibility: F9 rules engine + F10 merchant/category learning

Read-only code-level analysis of Buckwheat (`D:\Just-try\buckwheat`, GPL-3.0). No files edited, no Gradle, no build or test run. Sources: current working tree (DB v25) and the relevant sections of `REPO_BORROW_ANALYSIS.md` (pckt GPL-3.0 / Cashiro AGPL-3.0 deep dives).

## Verified Buckwheat baseline (what already exists)

- **DB**: `di/DatabaseModule.kt` is a Room DB at **version 25**, `exportSchema = true` (schemas under `app/schemas/com.danilkinkin.buckwheat.di.DatabaseModule`), no destructive fallback, manual migrations `AutoMigration4to5` … `Migration24to25`, migration tests in `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` (Robolectric + `MigrationTestHelper`).
- **Transaction model** (`data/entities/Transaction.kt`): `type` (`SET_DAILY_BUDGET|INCOME|SPENT|TRANSFER`), `value: BigDecimal`, `date`, `comment` (free text; the tag system derives tags from comments via `deriveTags`), `category: String?` (a `SpendCategory` name or a free-form custom category name), `accountId`, `toAccountId`, `isBudgetMarker`, `uid: Int` autoincrement. **There is no merchant field, no subcategory, no reference, no SMS body, no lock flag.** `ArchivedTransaction` mirrors it plus `periodId`.
- **Category model**: `SpendCategory` enum (TRAVEL, HEALTH, ENTERTAINMENT, BILLS, TRANSPORT, SHOPPING, FOOD, OTHER) with hard-coded seed `keywords`; `SavedCategory(name, emoji)` for user categories (no keywords, no seed identity); `SavedCategoryDao` CRUD only.
- **Categorization pipeline**: `SpendCategorizer` (word-boundary `\b(...)\b` regex over enum keywords, first enum match wins; AI batch classifier `categorizeSpendsWithAi`; response parser), `MerchantCategoryMemory` (pure, **in-memory majority vote** over existing transactions, no persistence, no locks, no backfill), `CategoryAssigner` (fills only NULL categories: merchant memory → offline keywords → AI, for both `transactions` and `archived_transactions`), `CategoryAssignmentScheduler` (app-scoped coalescing coroutine), `SpendCategoriesViewModel`.
- **Category write paths**: editor save in `keyboard/Keyboard.kt` → `SpendsViewModel.addSpent/editSpent`; bulk category dialog in `history/History.kt` → `SpendsRepository.setSpentCategoryBulk`; notification capture confirmation in `capture/PendingCapturesViewModel.confirm`; import in `SpendsRepository.importTransactions`. `SpendsRepository.addSpent` mutates DataStore budget counters **before** inserting the row; `editSpent` deletes the old row and reinserts it with a **new uid** inside a Room transaction.
- **Category caps**: `settings/CategoryCapsSheet.kt` + `CategoryCapsViewModel`, caps stored by category **name** in Settings DataStore (`di/SettingsRepository.kt`, `categoryCaps` string map; announced levels in `categoryCapNotified`), checked by `di/CategoryCapTracker.kt`.
- **Category management**: `settings/CategoriesManagementSheet.kt` + `CategoriesManagementViewModel` — add/rename/delete only the `saved_categories` row. **Rename does not touch transactions, archived rows, caps, or rules; delete does not re-home anything** (the old name simply reappears as a transaction-only category).
- **Patterns**: `patterns/PatternEngine.kt` (pure analytics over `PatternData.kt`: trends, categories, anomalies, forecast, recurring detection, suggestions, report), `PatternPrompt.kt` (AI-safe summary), `PatternsSheet.kt` (read-only report UI), `PatternsViewModel.kt`. It is **analysis only** — no automation, no user rules, no actions.
- **Existing "rules"**: `analytics/insights/InsightRules.kt` is a hard-coded, read-only evaluator producing `Insight` facts (budget, bills due, subscription price change, category spike, large transaction, savings rate, runway). No persistence, no user-defined rules, no actions, no audit.
- **Licensing**: pckt is GPL-3.0 (Dart, so code reuse impossible in Kotlin anyway), Cashiro is **AGPL-3.0** (never copy its code into GPL Buckwheat), Buckwheat is GPL-3.0. Borrow architecture/algorithms/data-model shapes, rewrite in Kotlin, cite inspiration.

---

### F9. Rules engine with typed conditions/actions, priority, BLOCK, audit rows, rule templates (Cashiro #6/#22, priority P1)

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Partially, and only in a narrowed form. The idea (typed conditions + actions + priority + audit + templates) fits Buckwheat's "explainable automation" posture, but Cashiro's engine is built for a much richer transaction model (`SMS_TEXT`, `BANK_NAME`, `SUBCATEGORY`, `NARRATION`, 8 transaction types, subcategory auto-resolution) that Buckwheat does not have. Buckwheat's fields are amount, type, category, comment (merchant/tag), account, date. The product rules also require: no nav restructure, no unconfirmed AI writes, preserve the editor/keyboard core, no new dependency. A full rule-builder UI would be a large surface for a small budget app. Best fit is a **slim automation layer**:
  1. typed rules over the fields Buckwheat actually has,
  2. priority ordering,
  3. actions limited to `SET_CATEGORY`, `APPEND_TAG`/`REMOVE_TAG` (comment is the tag), `SET_ACCOUNT`, and `BLOCK`,
  4. audit rows with a recent-applications list,
  5. inactive, localized templates.
  The existing `InsightRules` and `PatternEngine` are read-only analytics; they are not a base to extend into automation. Reusing their pure-Kotlin style and unit-test discipline is the right move.

- **Can we borrow the whole thing?** **No.** Cashiro is AGPL-3.0, so no code may be copied. Conceptually, only part of it maps: `RuleCondition(field, operator, value, logicalOperator)` with the engine's documented "KISS: AND all conditions", `RuleAction(field, actionType, value)`, `priority = 100`, `isActive`, `isSystemTemplate`, `RuleApplicationEntity` audit, and `RuleTemplateService` inactive templates are all good ideas. The `SUBCATEGORY` action (auto-resolve parent), SMS/NARRATION fields, and the 14-operator surface do not fit Buckwheat. Reimplement from scratch in Kotlin (own code, GPL-compatible), cite Cashiro as inspiration only.

- **Implementation approach:**
  1. **Pure model + engine** (`rules/`): `RuleField { AMOUNT, TYPE, CATEGORY, MERCHANT, COMMENT, ACCOUNT, DAY_OF_WEEK }`, `RuleOperator { EQUALS, NOT_EQUALS, CONTAINS, NOT_CONTAINS, STARTS_WITH, ENDS_WITH, LESS_THAN, GREATER_THAN, LESS_OR_EQUAL, GREATER_OR_EQUAL, IN, NOT_IN, IS_EMPTY, IS_NOT_EMPTY }`, `RuleActionType { SET_CATEGORY, APPEND_TAG, REMOVE_TAG, SET_ACCOUNT, BLOCK }`. Skip `REGEX_MATCHES` in v1 (ReDoS and user confusion; CONTAINS covers the practical cases).
  2. **Evaluation**: sort active rules by `priority ASC, id ASC`; every condition ANDed against a `RuleTx` value object; actions applied in declaration order to a mutable copy; `BLOCK` marks the outcome blocked and stops further rule evaluation (audit the blocking rule). Unknown JSON fields/operators are ignored, never crash.
  3. **Serialization**: `org.json` (`JSONArray`/`JSONObject`) for `conditions_json`/`actions_json`; the app already uses `org.json` in `SpendCategorizer` and has no kotlinx-serialization dependency, so this avoids a new dependency. Round-trip tested.
  4. **Application points**:
     - **Manual add/edit** (`Keyboard.kt` save): evaluate in the ViewModel **before** `SpendsRepository.addSpent` so a BLOCK never mutates DataStore counters (addSpent writes DataStore first). On block show a snackbar/dialog with the rule name; offer "save anyway" only if product approves (default: no).
     - **Import** (`SpendsRepository.importTransactions`): evaluate per row before `addSpent`; blocked rows are **not silently dropped** — collect them into the import result and show "N rows blocked by rule X" with a review list (reuse the existing import summary UI, do not invent a new plan).
     - **Capture confirm** (`PendingCapturesViewModel.confirm`): evaluate before `addSpent`; blocked capture stays pending with a reason.
     - **Bulk edit / explicit user category changes**: do **not** run rules (never fight an explicit user action).
  5. **Audit**: write one `rule_applications` row per applied rule with a snapshot of modified fields (before/after), plus `blocked`. Because `editSpent` deletes/reinserts with a new uid, the audit must store a transaction signature and a nullable uid, not rely on a FK. Undo is offered only when the transaction's signature still matches; otherwise disabled with a hint.
  6. **Templates**: static Kotlin list → inserted as inactive rows on "Add template" (no seed migration needed). Adapted set: Salary income (tag), Rent (category BILLS), Fuel (TRANSPORT), Subscription (ENTERTAINMENT), Pharmacy/hospital (HEALTH), EMI (BILLS), Cash withdrawal (tag), Large purchase (tag only, no category). Localized names/descriptions from `strings.xml`.
  7. **Retention**: prune audit rows beyond the newest N (e.g. 500) on insert or app start.

- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `NEW app/src/main/java/com/danilkinkin/buckwheat/rules/RuleModels.kt` | New | `RuleField`, `RuleOperator`, `RuleActionType`, `RuleCondition`, `RuleAction`, `RuleTx`, `RuleOutcome`, `FieldChange` + org.json encode/decode |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/rules/RuleEngine.kt` | New | Pure evaluation: priority sort, AND conditions, sequential actions, BLOCK short-circuit, audit records |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/rules/RuleTemplates.kt` | New | Inactive template definitions (name/description string resources, conditions, actions) |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/entities/TransactionRule.kt` | New | Room entity `rules` |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/entities/RuleApplication.kt` | New | Room entity `rule_applications` (audit) |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/dao/RuleDao.kt` | New | CRUD, active-rule flow, audit insert/list/prune/delete |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | Add 2 entities, `version = 26`, `Migration25to26`, `ruleDao()` accessor; **currently dirty (another session owns it)** |
| `app/src/main/java/com/danilkinkin/buckwheat/di/AppModule.kt` | Modify | `provideRuleDao(db)` |
| `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt` | Modify | Inject `RuleDao`; evaluate on import/capture-confirm paths; write audit rows; return blocked rows to callers |
| `app/src/main/java/com/danilkinkin/buckwheat/data/SpendsViewModel.kt` | Modify | Pre-evaluate before add/edit; expose blocked UI events |
| `app/src/main/java/com/danilkinkin/buckwheat/keyboard/Keyboard.kt` | Modify | Show block reason and abort save |
| `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt` | Modify | Evaluate before confirming a capture |
| `app/src/main/java/com/danilkinkin/buckwheat/home/BottomSheets.kt` | Modify | Route `RULES_MANAGEMENT_SHEET` (same `BottomSheetWrapper` pattern as categories/caps) |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/Settings.kt` | Modify | One `OpenRow` entry next to Categories/Category caps |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/settings/RulesManagementSheet.kt` | New | Rule list (active toggle, priority, template add), editor (conditions/actions rows), recent audit list with undo |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/settings/RulesManagementViewModel.kt` | New | CRUD, template insert, audit state, undo |
| `app/src/main/res/values/strings.xml` | Modify | Rule field/operator/action labels, sheet title, block messages, template names/descriptions, audit strings |
| `app/src/main/java/com/danilkinkin/buckwheat/di/BackupRepository.kt` | Modify | Export/restore `rules` + (optionally) audit; **currently dirty (another session owns it)** |
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` | Modify | New backup sections for rules |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` | Modify | Add v25→v26 migration test |
| `NEW app/src/test/java/com/danilkinkin/buckwheat/rules/RuleEngineTest.kt` | New | Operator matrix, priority, AND, BLOCK, action order, JSON round-trip, malformed JSON |
| `NEW app/schemas/com.danilkinkin.buckwheat.di.DatabaseModule/26.json` | New (generated) | Room-exported schema, committed like the others |

- **Data model/migration:**
  ```
  rules
    id            INTEGER PK AUTOINCREMENT
    name          TEXT NOT NULL
    description   TEXT NOT NULL DEFAULT ''
    priority      INTEGER NOT NULL DEFAULT 100
    is_active     INTEGER NOT NULL DEFAULT 1
    is_template   INTEGER NOT NULL DEFAULT 0
    conditions_json TEXT NOT NULL
    actions_json    TEXT NOT NULL
    created_at    INTEGER NOT NULL
    updated_at    INTEGER NOT NULL
    INDEX index_rules_priority_is_active (priority, is_active)

  rule_applications
    id                    INTEGER PK AUTOINCREMENT
    rule_id               INTEGER NOT NULL          -- logical ref, no FK (templates can be deleted)
    rule_name             TEXT NOT NULL             -- snapshot for the audit list
    transaction_uid       INTEGER                   -- nullable: uid is regenerated on edit
    transaction_signature TEXT NOT NULL             -- type|value|date|normalized comment snapshot
    fields_modified_json  TEXT NOT NULL             -- [{"field":"category","before":null,"after":"FOOD"}]
    blocked               INTEGER NOT NULL DEFAULT 0
    applied_at            INTEGER NOT NULL
    INDEX index_rule_applications_rule_id (rule_id)
    INDEX index_rule_applications_transaction_uid (transaction_uid)
    INDEX index_rule_applications_applied_at (applied_at)
  ```
  Migration `25→26` is pure `CREATE TABLE`/`CREATE INDEX` (no data rewrite), low risk. No FK from audit to `transactions` on purpose: `editSpent` deletes and reinserts the row with a new uid, and deleting a transaction should not cascade-delete the automation history. If per-transaction audit is required long-term, the clean alternative is a stable `external_id` column on transactions (bigger migration, not v1).

- **UI changes:**
  - Settings → new "Automation rules" row → `RulesManagementSheet`.
  - Rule list: name, priority, active switch, template chips; FAB/button "Add rule"/"Add from template".
  - Rule editor: condition rows (field dropdown → operator dropdown → value input), action rows (action dropdown → value), reorder/priority, save/cancel. Empty-state text.
  - Audit section: latest applications (rule name, date, amount, before → after, blocked badge, undo when signature still matches).
  - Block feedback: editor snackbar "Blocked by rule: <name>"; import summary line with blocked count and a review list.
  - No new tab/bar; everything is a bottom sheet, consistent with the existing sheet architecture.

- **Tests:**
  - Pure `RuleEngineTest`: every operator (including blank/null and case-insensitive EQUALS/CONTAINS decisions), AND semantics, priority tie-break by id, action sequencing (SET then APPEND), BLOCK short-circuit, unknown field/operator ignored, org.json round-trip, malformed JSON returns no-op.
  - `RuleTemplatesTest` (could live in the same file): every template decodes and is inactive.
  - `DatabaseMigrationTest`: v25 → v26 validates the exported schema, tables/indexes exist, existing transactions preserved.
  - Repository-level (Robolectric or fakes): blocked add does not change DataStore counters; blocked import row is reported, not inserted; audit row written on applied rule; undo restores fields only when signature matches.

- **Effort:** **L (1–2 weeks)**. Risk: **HIGH**.
  Main risks: (1) scope creep into a full automation product; (2) BLOCK interacts with `addSpent`'s DataStore-first side effects and must be evaluated before them; (3) audit identity is fragile because transaction uids are regenerated on edit; (4) rule ordering/conflicts are hard to explain in UI; (5) `DatabaseModule.kt` and `BackupRepository.kt` are currently dirty from another session, so any DB/backup edit must wait or be coordinated; (6) backup format must stay backward compatible; (7) no new dependencies allowed, so keep org.json.

- **Dependencies/blockers:**
  - Product sign-off on BLOCK semantics (manual entry vs import vs capture; "save anyway" or not).
  - F10 first is strongly recommended: durable category identity + merchant rules give F9 a stable target and reduce the rename problem (rule actions reference category names).
  - Dirty-file coordination for `di/DatabaseModule.kt`, `di/BackupRepository.kt` (and account-related files).
  - Migration test + emulator/JVM test budget (Robolectric) under the one-heavy-job rule.

---

### F10. Merchant/category learning (pckt #4, Cashiro #8, priority P1)

- **Verdict:** ADOPT

- **Does it suit Buckwheat?**
  Yes. It is the natural completion of machinery Buckwheat already has, and it stays inside the existing UX (editor category pill, categories sheet, analytics) instead of adding a new surface. Today:
  - `MerchantCategoryMemory.learn` recomputes a majority vote in memory on every import/assignment pass and applies it only to **NULL** categories. The vote can be won by an **AI** category, and nothing persists a user's intent.
  - `SpendCategory.keywords` is a hard-coded word-boundary classifier, first enum match wins; **custom categories have no keywords at all**, and there is no include/exclude ordering.
  - `CategoryAssigner` only fills NULL rows. A user correction in the editor is never backfilled to other rows of the same merchant, and `setSpentCategory`/`setSpentCategoryBulk` do not learn anything.
  - `CategoriesManagementViewModel.updateCategory` renames only the saved row: transactions keep the old string, caps keep the old key, and the old name reappears as a transaction-only category. `deleteCategory` has the same orphan behavior. There is no `seedName`, so a renamed built-in-style category loses its keyword identity.
  - AI only fills NULL categories, so it already cannot overwrite a manual category; but there is no explicit lock flag or provenance, and merchant memory can propagate an AI guess.
  The pckt/Cashiro ideas fill exactly these gaps: persistent `MerchantRule(pattern → category, lockedByUser)`, backfill of unlocked rows on user edit, ordered include/exclude keyword rules with word-boundary matching, AI-never-locks, and rename-all that keeps seed keywords working.

- **Can we borrow the whole thing?** **Partially.** pckt is GPL-3.0 but Flutter/Dart, so no code can be reused; its model (`MerchantRules(id, pattern unique, categoryId FK)`, `Category.seedName`, `Transaction.categoryLocked`, `setCategory(txnId, categoryId, learnPattern)`, `renameMerchant`, precedence learned → transfer → ATM → seed keywords) is directly borrowable as a design. Cashiro is AGPL-3.0: no code; its `MerchantMappingEntity(merchant_name PK → category)` and `CategoryMapping.RULES` ordered include/exclude with cached word-boundary regex are borrowable as ideas only. Buckwheat's own pieces (`MerchantCategoryMemory`, `SpendCategorizer`'s `\b(...)\b` compilation, `CategoryAssigner`, `SavedCategory`) are GPL and can be evolved directly. Net: borrow the behavior and data-model shape, rewrite in Kotlin, keep Buckwheat's string-based category model.

- **Implementation approach:**
  1. **Persistent merchant rules**: new `merchant_rules` table keyed by the existing `MerchantCategoryMemory.normalizeMerchant(comment)` output. Precedence: locked user rule > unlocked (AI/auto) rule > ordered keyword rules > built-in `SpendCategory` seed keywords > AI batch (NULL only) > OTHER display fallback. Persisted transaction categories still win for display, as today.
  2. **Lock flag**: add `category_locked` to `transactions` and `archived_transactions`. Set to 1 only when the **user** sets a category (editor save, bulk category dialog, category selector). AI and keyword assignments leave it 0.
  3. **Learn on user edit**: after `editSpent` reinserts a transaction whose category changed by a user action, `upsertMerchantRule(pattern, category, lockedByUser = true, source = USER)`; then backfill rows with the same normalized merchant and `(category IS NULL OR category_locked = 0)`, setting their category but keeping them unlocked. Show a snackbar with the affected count. Same hook in `setSpentCategoryBulk` (each edited merchant) and in `PendingCapturesViewModel.confirm` when the user explicitly picks a category.
  4. **AI never locks**: the AI path in `CategoryAssigner` may at most create `source = AI, lockedByUser = false` rules (or, simpler v1, create no rules at all); it can never overwrite a locked rule. `MerchantRuleResolver` ignores AI rules when a locked rule exists. If an AI category is later corrected by the user, the unlocked rule is replaced.
  5. **Ordered include/exclude keyword rules**: new child table (or JSON column) per category. Matching algorithm: group rows by category, order groups by their minimum position; a category matches when at least one INCLUDE keyword matches with word boundaries and no EXCLUDE keyword matches; first matching group wins. Reuse the exact regex approach already in `SpendCategorizer` (`Pattern.compile("\\b(...)\\b", CASE_INSENSITIVE)` with `Pattern.quote`). Multi-word keywords work naturally.
  6. **Seed identity**: add `seed_name` to `saved_categories` (built-in `SpendCategory` name it was created from, empty for user-only categories). Renaming a category updates only the display name; the seed keyword list keeps resolving to that category. A renamed built-in-derived category therefore keeps classifying.
  7. **Rename-all / delete re-home** (fixes the existing orphan behavior): in one Room transaction, update `saved_categories.name`, `transactions.category` and `archived_transactions.category` (old → new), `merchant_rules.category`, `bill_items.category`, F9 rule actions JSON (only if F9 exists), and migrate the category-cap/notified keys in Settings DataStore. Delete: re-home affected rows to `OTHER` (or NULL) with confirmation, delete merchant rules for the category, remove caps. Built-in enum categories stay protected (only `saved_categories` rows can be renamed/deleted).
  8. **Backfill performance**: Buckwheat already loads all transactions in several paths (`getAllNow`), so a full scan inside a transaction is acceptable at personal-finance scale. Keep it in `CategoryAssigner`-style background coroutine, not on the UI thread. No new index is strictly required; add `index_transactions_category_locked` only if profiling demands it.
  9. **Optional one-time "Learn from history"**: preview learned merchant→category pairs from existing history and let the user confirm (draft → confirm → execute), never auto-locking on migration.

- **File-level changes:**

| Path | Modify/New | What changes |
|---|---|---|
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/entities/MerchantRule.kt` | New | `merchant_rules` entity (`pattern`, `category`, `lockedByUser`, `source`, `hitCount`, timestamps) |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/entities/CategoryKeywordRule.kt` | New | `category_keyword_rules` (`category`, `keyword`, `kind`, `position`) |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/dao/MerchantRuleDao.kt` | New | Get all/by pattern, upsert, delete by category, observe |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/dao/CategoryKeywordRuleDao.kt` | New | Ordered rules per category, replace-all, delete by category |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/SavedCategory.kt` | Modify | Add `seed_name` column |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/Transaction.kt` | Modify | Add `categoryLocked` column |
| `app/src/main/java/com/danilkinkin/buckwheat/data/entities/ArchivedTransaction.kt` | Modify | Add `categoryLocked` column + mapping in `toTransaction()` |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/TransactionDao.kt` | Modify | Bulk set category (+lock) by normalized candidate list; lock-aware queries |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/BudgetPeriodDao.kt` | Modify | Bulk category update for archived rows |
| `app/src/main/java/com/danilkinkin/buckwheat/data/dao/SavedCategoryDao.kt` | Modify | Rename/delete helpers used inside the rename-all transaction |
| `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | 2 new entities, `version = 26` (or 27 after F9), `Migration25to26`, DAO accessors; **currently dirty (other session)** |
| `app/src/main/java/com/danilkinkin/buckwheat/di/AppModule.kt` | Modify | Provide the new DAOs |
| `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt` | Modify | Learn locked rule + backfill after user category edits; bulk path; rename-all Entry point |
| `app/src/main/java/com/danilkinkin/buckwheat/data/categories/MerchantCategoryMemory.kt` | Modify | Keep pure normalize/learn helpers; add resolution against persisted rules with lock precedence (or delegate to a new resolver) |
| `NEW app/src/main/java/com/danilkinkin/buckwheat/data/categories/MerchantRuleResolver.kt` | New | Pure precedence: locked rule → unlocked rule → ordered keywords → seed keywords; backfill selection predicate |
| `app/src/main/java/com/danilkinkin/buckwheat/data/categories/SpendCategorizer.kt` | Modify | Keyword classification becomes ordered include/exclude groups fed from DAO + enum seeds instead of only the enum map |
| `app/src/main/java/com/danilkinkin/buckwheat/data/categories/CategoryAssigner.kt` | Modify | Use resolver, never overwrite locked rows, optionally persist AI-sourced unlocked rules |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoriesManagementViewModel.kt` | Modify | Rename-all/delete re-home transactions + rules + caps; keyword rule editing |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoriesManagementSheet.kt` | Modify | Rename confirmation with affected count, delete re-home confirmation, keyword editor, merchant-rules list |
| `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoryCapsViewModel.kt` | Modify | Cap key migration on rename (or reuse a shared rename use case) |
| `app/src/main/java/com/danilkinkin/buckwheat/di/SettingsRepository.kt` | Modify | Helper to rename/remove cap + notified keys atomically |
| `app/src/main/java/com/danilkinkin/buckwheat/editor/category/CategorySelectorSheet.kt` | Modify | Hint/checkbox "future <merchant> spends use this" (default on, with undo snackbar) |
| `app/src/main/java/com/danilkinkin/buckwheat/history/History.kt` | Modify | Bulk category dialog learns a locked rule per merchant and reports the backfill count |
| `app/src/main/res/values/strings.xml` | Modify | Rename-all/delete confirmations, keyword editor, learned/undo snackbar, merchant rules list |
| `app/src/main/java/com/danilkinkin/buckwheat/di/BackupRepository.kt` | Modify | Back up/restore `merchant_rules`, `category_keyword_rules`, `seed_name`, `category_locked`; **currently dirty (other session)** |
| `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` | Modify | New backup sections/defaults for old backups |
| `app/src/test/java/com/danilkinkin/buckwheat/data/categories/MerchantCategoryMemoryTest.kt` | Modify | Lock precedence, persisted-rule resolution, no AI lock |
| `app/src/test/java/com/danilkinkin/buckwheat/data/categories/SpendCategorizerTest.kt` | Modify | Ordered include/exclude, word boundaries, seed-keyword retention after rename |
| `NEW app/src/test/java/com/danilkinkin/buckwheat/data/categories/MerchantRuleResolverTest.kt` | New | Precedence and backfill predicate |
| `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt` | Modify | v25→v26 migration test (columns + tables + preserved rows) |
| `NEW app/schemas/com.danilkinkin.buckwheat.di.DatabaseModule/26.json` | New (generated) | Exported schema |

- **Data model/migration:**
  ```sql
  ALTER TABLE transactions          ADD COLUMN category_locked INTEGER NOT NULL DEFAULT 0;
  ALTER TABLE archived_transactions ADD COLUMN category_locked INTEGER NOT NULL DEFAULT 0;
  ALTER TABLE saved_categories      ADD COLUMN seed_name TEXT NOT NULL DEFAULT '';

  CREATE TABLE merchant_rules (
    id             INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    pattern        TEXT NOT NULL,          -- MerchantCategoryMemory.normalizeMerchant(comment)
    category       TEXT NOT NULL,          -- SpendCategory.name or custom category name
    locked_by_user INTEGER NOT NULL DEFAULT 0,
    source         TEXT NOT NULL DEFAULT 'USER',  -- USER | AI | AUTO | IMPORT
    hit_count      INTEGER NOT NULL DEFAULT 0,
    created_at     INTEGER NOT NULL,
    updated_at     INTEGER NOT NULL
  );
  CREATE UNIQUE INDEX index_merchant_rules_pattern ON merchant_rules(pattern);

  CREATE TABLE category_keyword_rules (
    id         INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    category   TEXT NOT NULL,
    keyword    TEXT NOT NULL,              -- stored lowercase
    kind       TEXT NOT NULL,              -- INCLUDE | EXCLUDE
    position   INTEGER NOT NULL,
    created_at INTEGER NOT NULL
  );
  CREATE INDEX index_category_keyword_rules_category_position
    ON category_keyword_rules(category, position);
  ```
  No data rewrite in the migration; defaults keep every existing row valid. `seed_name` is empty for all existing saved categories (a one-time best-effort match by name could fill it for built-ins, but is optional). Category caps remain keyed by name in Settings DataStore and are migrated by the rename use case, not by Room. If F9 lands first, this becomes v26→v27; sequence the two features explicitly and never ship two concurrent migration edits in the same dirty `DatabaseModule.kt`.

- **UI changes:**
  - Categories sheet row: show seed keyword count / learned merchant rule count; rename opens a confirmation that states "N transactions, M archived rows, K merchant rules and the category cap will be updated"; delete confirmation offers re-home to Other.
  - Per category: keyword rule editor (ordered list, INCLUDE/EXCLUDE toggle, add/remove/reorder, word-boundary hint) and a merchant rules list (pattern, category, locked badge, delete/reset).
  - Editor category sheet: a small "Remember for <merchant>" toggle (default on) and an undo snackbar after backfill ("FOOD applied to 12 Starbucks spends · Undo").
  - Bulk category dialog in History: same snackbar with a count.
  - No layout restructure; everything is a row/sheet in the existing pattern.

- **Tests:**
  - Pure resolver: normalization (`STARBUCKS--Coffee!!` → `starbucks coffee`), locked beats unlocked, unlocked beats keyword, keyword include/exclude ordering, word-boundary ("eat" must not match "great"), seed keyword survives rename, backfill predicate skips locked rows and fills NULL/auto rows.
  - `SpendCategorizerTest` additions: custom category keyword rules, exclusion veto, first matching group wins.
  - Rename-all (Robolectric/in-memory Room): transactions + archived + merchant rules + bill items + caps keys all move; old name no longer reappears; seed keywords still classify after rename.
  - Delete re-home: transactions point to Other/null, rules and caps are gone.
  - AI discipline: AI-created rule is unlocked and cannot override a locked rule; a later user edit replaces it.
  - `DatabaseMigrationTest`: v25 → v26 validates schema and preserves rows; defaults are 0/''.
  - Backup round-trip: new tables/columns survive export/restore; old backups still restore.

- **Effort:** **M (2–3 days)**. Risk: **MEDIUM**.
  Main risks: (1) category identity is a free-form string, so rename/delete touches many tables and the Settings cap map; (2) `merchant_rules` keyed on normalized comment can over-match generic one-word comments ("tea", "rent") — mitigate with a minimum pattern length / user-visible rule list and per-rule delete; (3) backfill on archived rows must stay in a background transaction and not fight the scheduler; (4) AI provenance must be enforced in one place or AI categories become de-facto locked; (5) `DatabaseModule.kt`/`BackupRepository.kt` are dirty from another session, so migration/backup work must wait; (6) Room schema export + migration test add to the one-heavy-job test budget.

- **Dependencies/blockers:**
  - Other session's uncommitted work in `di/DatabaseModule.kt`, `di/BackupRepository.kt`, `data/entities/Account.kt`, etc. Any DB or backup edit is blocked until that lands or is coordinated.
  - Decision on automatic learning UX (silent learn + undo vs explicit toggle).
  - If F9 is also adopted, agree on category identity first: F10's rename-all must update F9 rule action JSON, so F10 should land first or both must share a rename use case.
  - No new permissions or dependencies are needed; everything uses existing Room/DataStore/org.json.

---

# Integration feasibility 4 — Budgets (F11) and Recurring/subscriptions (F12)

Read-only analysis of Buckwheat at `D:\Just-try\buckwheat` (GPL-3.0).
No file was edited, no Gradle task was run, no build or test was executed in this session.

Sources used from `REPO_BORROW_ANALYSIS.md` (grepped, not read linearly):

- pckt budgets: lines 483–491 (`budget_math.dart`, `budget_providers.dart`).
- pckt recurring detector: lines 493–499 (`recurring_detector.dart`).
- Cashiro budgets: lines 1151–1152 (`features/budgets/`, `BudgetWithSpending`).
- Cashiro subscriptions/mandates: lines 1196–1197 (`SubscriptionRepository`, `SubscriptionUtils`).
- Cross-repo matrix rows 8–9: lines 69–70.
- Ranked borrow lists: pckt #9–#10 lines 611–616; Cashiro #9–#10 lines 1305–1306.
- Data-model sections: pckt lines 209–233 (`Budgets`, `RawMessages`), Cashiro lines 818–896 (`BudgetEntity`, `BudgetCategoryLimitEntity`, `SubscriptionEntity`).

Licence position (REPO_BORROW_ANALYSIS §3): pckt is GPL-3.0 (same family as Buckwheat, but Dart → reimplement in Kotlin with provenance note); Cashiro is AGPL-3.0 (ideas/architecture only, never copy source into a GPL app); Buckwheat stays GPL-3.0.

Working-tree note: `git status --short` shows other-session changes in
`app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt`,
`app/src/main/java/com/danilkinkin/buckwheat/data/entities/Account.kt`,
`app/src/main/java/com/danilkinkin/buckwheat/di/BackupRepository.kt`,
`app/src/main/java/com/danilkinkin/buckwheat/accounts/AccountBalances.kt`,
`app/src/main/java/com/danilkinkin/buckwheat/editor/account/AccountSelector.kt`,
`app/src/main/java/com/danilkinkin/buckwheat/settings/AccountsSheet.kt`, and
`app/src/test/java/com/danilkinkin/buckwheat/accounts/AccountBalancesTest.kt`.
Those files were read only; any migration work that must touch `DatabaseModule.kt` has to be coordinated with that session.

---

## Current Buckwheat baseline (verified in the tree)

### Budgets

| Area | What exists today | Path |
|---|---|---|
| Active budget state | One active period in `budgetDataStore`: `budget`, `spent`, `dailyBudget`, `spentFromDailyBudget`, `lastChangeDailyBudgetDate`, `startPeriodDate`, `finishPeriodDate`, `finishPeriodActualDate`, `currency` | `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt` |
| Budget engine / pace math | `whatBudgetForDay`, `howMuchBudgetRest`, `howMuchNotSpent`, `nextDayBudget`, `howMuchSaved` | `app/src/main/java/com/danilkinkin/buckwheat/di/BudgetCalculator.kt` |
| Active-period editing | Wallet sheet: budget amount, start/finish date, presets from last period, suggested budget chip, account picker (multi-account mode) | `app/src/main/java/com/danilkinkin/buckwheat/wallet/Wallet.kt`, `BudgetConstructor.kt`, `BudgetSummary.kt`, `DefaultRecalcBudgetChooser.kt` |
| Archived periods | `budget_periods` (`budget`, `start_date`, `finish_date`, `actual_finish_date`, `currency_code`, `total_spent`, `is_imported`) + `archived_transactions` | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/BudgetPeriod.kt`, `data/dao/BudgetPeriodDao.kt` |
| Per-category limits | "Category caps" map `category → amount` in `settingsDataStore`, progress measured against current period, 80%/100% notifications, announced bucket persisted per category | `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoryCapsSheet.kt`, `CategoryCapsViewModel.kt`, `di/CategoryCapTracker.kt`, `data/categories/CategoryCap.kt`, `notifications/CategoryCapNotifier.kt` |
| Budget cards | Whole budget, rest/spent, spends-vs-budget, calendar, forecast, history and period report | `app/src/main/java/com/danilkinkin/buckwheat/analytics/WholeBudgetCard.kt`, `RestAndSpentBudgetCard.kt`, `SpendsBudgetCard.kt`, `SpendsCalendar.kt`, `report/PeriodReport.kt` |
| Savings | Separate `savings_goals` table with target/current/deadline/completed; goal allocations are written as SPENT transactions | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/SavingsGoal.kt`, `data/dao/SavingsGoalDao.kt`, `settings/GoalsSheet.kt`, `GoalsViewModel.kt` |
| Budget backup | Budget prefs, periods, archived rows, goals are serialized | `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt`, `di/BackupRepository.kt` |
| Budget tests | Pace tests through the repository, period normalization, category-cap codecs/math | `app/src/test/java/com/danilkinkin/buckwheat/di/SpendsRepositoryBudgetTest.kt`, `data/BudgetPeriodTest.kt`, `data/categories/CategoryCapsTest.kt` |

### Recurring / subscriptions

| Area | What exists today | Path |
|---|---|---|
| Template | `recurring_templates`: `amount`, `comment`, `day_of_month`, `enabled`, `id` | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/RecurringTemplate.kt` |
| DAO | list, due-on-day, update, delete | `app/src/main/java/com/danilkinkin/buckwheat/data/dao/RecurringDao.kt` |
| Detector | Monthly-only heuristic: ≥3 distinct days, last ≤45 days, median gap 27–33, ≥80% gaps in 24–35, amounts within ±15% of median, median day-of-month, max 5 suggestions | `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringSuggestions.kt` |
| Due reminder | Daily one-shot `setWindow` alarm, re-arms itself, lists templates due today, filters ones already recorded | `app/src/main/java/com/danilkinkin/buckwheat/notifications/RecurringPaymentAlertScheduler.kt`, `RecurringPaymentAlertReceiver.kt`, `RecurringDueDedup.kt`, `RecurringDueContent.kt` |
| Auto-apply | OFF / ASK / SILENT, backfills every day since `lastRecurringAppliedDate`, day-31 clamped to month end | `app/src/main/java/com/danilkinkin/buckwheat/data/SpendsViewModel.kt` (`processDueRecurringPayments`) |
| Confirmation UI | Queued charges sheet in ASK mode | `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringChargeConfirmSheet.kt` |
| Management UI | Template cards, suggestions, create/edit/delete, auto-apply chips | `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringPaymentsSheet.kt`, `RecurringPaymentsViewModel.kt` |
| Reservation | Recurring due in next 7 days is reserved in "safe to spend" | `app/src/main/java/com/danilkinkin/buckwheat/analytics/SafeToSpend.kt` |
| Pattern insights | Template forecast (next 3 monthly dates, annual total), comment-based recurring charge detector (≥3 months, ±10%), subscription price-change insight | `app/src/main/java/com/danilkinkin/buckwheat/patterns/PatternEngine.kt`, `PatternData.kt`, `PatternsViewModel.kt`, `analytics/insights/BuildInsightInputs.kt` |
| Capture | Notification parser extracts amount/type/merchant/currency/account last-4 only; raw text discarded | `app/src/main/java/com/danilkinkin/buckwheat/capture/MoneyNotificationParser.kt`, `CaptureIngestor.kt`, `MoneyNotificationListenerService.kt` |
| Backup | `RecurringTemplate` is serialized | `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` |
| Recurring tests | Detector, due dedup/content, auto-apply mode, sheet UI, confirm sheet | `app/src/test/java/com/danilkinkin/buckwheat/settings/RecurringSuggestionsTest.kt`, `RecurringPaymentsSheetTest.kt`, `RecurringChargeConfirmSheetTest.kt`, `notifications/RecurringDueDedupTest.kt`, `RecurringDueContentTest.kt`, `di/RecurringAutoApplyModeTest.kt` |

---

### F11. Budgets (pckt #9, Cashiro #9, priority P1)

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes for the pace, alert, recommended-daily and currency-pause parts; only partially for Cashiro's full budget scoping.
  Buckwheat already has the hard part of a budget engine: one active period with counters, a daily allowance, historical period rows, category caps with an 80/100 level model, and several analytics cards. pckt's `budget_math.dart` ideas map almost one-to-one onto `BudgetCalculator` + `CategoryCap.kt`.
  The mismatch is structural: Cashiro models a list of `BudgetEntity` rows (`periodType`, `trackType`, `budgetType`, `accountIds`) and derives spending per budget, while Buckwheat has a singleton active budget in DataStore plus archived rows. Adopting `BudgetEntity` wholesale would rewrite `SpendsRepository.addSpent/editSpent/removeSpent`, `BudgetCalculator`, `Wallet` and the archive path. Product rules also say the editor/keyboard/cards are core and should be touched minimally, so the scoping fields should be introduced incrementally, not as a new engine.
  Account scoping is only meaningful when the opt-in multi-account mode is on (`multiAccountEnabledStoreKey`, default off). Savings budgeting overlaps with goals, which already write SPENT rows on allocation. Track type ("added only" vs "all transactions") is not defined well enough in the source to justify a behaviour change.

- **Can we borrow the whole thing?**
  Partially.
  - pckt (GPL-3.0): the algorithm and UX can be ported, but it is Dart/Flutter; no code is reusable. Buckwheat is also GPL-3.0, so a Kotlin reimplementation with a provenance comment is licence-clean.
  - Cashiro (AGPL-3.0): do not copy source. Only the data-model shape (`BudgetEntity`, `BudgetCategoryLimitEntity`, `BudgetWithSpending.recommendedDailySpending`) and algorithms are borrowable as ideas.
  - The "whole thing" does not fit because Buckwheat's active budget is a singleton in DataStore with counters, not a list of Room budget rows. The recommended path is to adapt pckt's pace/alert ideas now and add scoping metadata around the existing engine later.

- **Implementation approach:**

  **Phase 1 — pace, alerts, currency pause, recommended daily (M).**
  1. Add a pure `BudgetPace` helper:
     - `daysLeftInclusive(today, finish) = ChronoUnit.DAYS.between(today, finish) + 1`, on `LocalDate` (calendar days; pckt deliberately uses UTC dates so DST cannot shave a day). Buckwheat's `util/countDays` currently derives days from epoch milliseconds (`ceil(millis / DAY)`), which is DST-fragile.
     - `recommendedDailySpend(remaining, daysLeft) = remaining / max(1, daysLeft)`; zero when remaining ≤ 0 or the period is over. This is pckt's `perDayLeftMinor` and Cashiro's `recommendedDailySpending`.
     - `budgetLevel(ratio)` = `OVER` when ratio > 1, `WARNING` when ratio ≥ 0.8, else `OK`.
     - `alertIdsToMark(oldLevel, newLevel)` = the 80 and 100 ids reached; when a jump goes straight past 100, mark both but notify only 100 (pckt `alertIdsToMark`).
  2. Add `BudgetAlertTracker` modelled on `CategoryCapTracker`:
     - progress = `(spent + spentFromDailyBudget) / budget`.
     - ledger in `settingsDataStore`: `budgetAlertNotified = "80@<periodStartEpochDay>;100@<periodStartEpochDay>"`.
     - **persist the reached ids before posting** the notification (pckt's crash-safety rule). Note: the existing `CategoryCapTracker` currently calls `CategoryCapNotifier.notify(...)` and only then `setCategoryCapNotified(...)`, so it does not yet follow record-before-send; fix that in the same slice if touching it.
     - prune ledger entries whose period key is not the current period.
     - mutex around read/notify/write (the existing category-cap mutex pattern); no 2-second debounce is needed because Buckwheat is event-driven on `addSpent`, not a reactive provider.
  3. Call the tracker from the same places as category caps: `SpendsRepository.addSpent` after the counter update, `editSpent` (check new, resync old), `removeSpent`/out-of-period branch (resync), and `setBudget`/`changeBudget` (clear/rebuild ledger).
  4. Add `BudgetAlertNotifier` (80% / 100% titles, MainActivity `PendingIntent`, channel `budget_alerts`) and register the channel in `Application.createNotificationChannel()`. Add an opt-in toggle in `NotificationsSheet` next to the other budget alerts.
  5. Currency binding/pause:
     - add `budgetCurrency` to `budgetDataStore`, written by `setBudget`/`changeBudget` from the current `currency` value.
     - `isBudgetPaused = budgetCurrency.isNotBlank() && budgetCurrency != currentCurrency`.
     - While paused: skip alert checks and daily redistribution prompts, show a banner in `Wallet`/`BudgetSummary` and in analytics, and offer "Re-apply budget in <currency>" (opens `Wallet` with `forceChange = true`). Never convert amounts automatically.
     - Legacy installs without the key are not paused.
     - pckt hard-skips a budget whose currency no longer matches the home currency. For Buckwheat a softer warning plus explicit re-apply is safer, because display currency is a general setting; recommend pause only when the currency code changes, not for symbol/custom-currency formatting.
  6. Surface `recommendedDailySpend` in `BudgetSummary` / `RestAndSpentBudgetCard` next to the existing days-left card, and in `PastPeriodsSheet`/`PeriodDetailSheet` for finished periods.
  7. Replace `countDays` inside `BudgetCalculator` with the calendar-day helper; keep `countDays` elsewhere until verified.

  **Phase 2 — scoping (L).**
  8. Add scope metadata to the active period in DataStore (`periodPreset`, `budgetType`, `trackType`, `accountIds`) and copy it into `BudgetPeriod` rows on archive. Period presets (DAILY/WEEKLY/MONTHLY/YEARLY/CUSTOM) are UI presets over the existing start/finish range; the engine stays range-based.
  9. Per-category limits stay on the existing caps map in phase 1. If per-plan history is needed, add a `budget_category_limits` table (see data model).
  10. Account filter: when `accountIds` is non-empty, `addSpent` should not update budget counters for rows on other accounts (reuse the existing out-of-period branch shape: insert the row, run category logic, return). The archive path and `total_spent` must then also respect scope, otherwise out-of-scope rows pollute the period's analytics and lifetime balances. This is the riskiest sub-feature and needs an explicit `counted_in_budget` flag if pursued.
  11. Savings budget type: goal allocations are currently plain SPENT rows identified only by a comment (`→ goal`). A reliable implementation needs a `goal_id` (or savings marker) on `Transaction`, excluded from the expense budget and counted by the savings budget. Defer until that marker exists.
  12. Track type ("added only" vs "all transactions") is ambiguous in the source; defer until the product meaning is defined.
  13. Month pruning: prune only the alert ledger (pckt prunes other months' alert keys). Do **not** prune `budget_periods`/archived rows: they feed analytics, pattern history and lifetime account balances (`archivedAccountMoneyTotalsNow`). If import month buckets must be pruned, make it opt-in and exclude rows referenced by balances.

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/di/BudgetCalculator.kt` | Modify | Calendar-day math; expose recommended daily; keep existing formulas. |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt` | Modify | `budgetCurrency` on set/change; pause check; call budget alert tracker on add/edit/remove; clear ledger on new budget. |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/SettingsRepository.kt` | Modify | `budgetAlertNotifiedStoreKey` (+ codec), opt-in alert toggle key; optionally move category caps later. |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/CategoryCapTracker.kt` | Modify | Record-before-send fix; optionally reuse shared threshold helper. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/budget/BudgetPace.kt` | New | Pure days-left, recommended daily, level and alert-id functions. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/budget/BudgetAlertTracker.kt` | New | Once-per-threshold ledger keyed by period; persist before notify. |
  | `app/src/main/java/com/danilkinkin/buckwheat/notifications/BudgetAlertNotifier.kt` | New | 80%/100% notifications, channel `budget_alerts`. |
  | `app/src/main/java/com/danilkinkin/buckwheat/Application.kt` | Modify | Register the new notification channel. |
  | `app/src/main/java/com/danilkinkin/buckwheat/wallet/BudgetSummary.kt` | Modify | Recommended daily, paused banner, re-apply action. |
  | `app/src/main/java/com/danilkinkin/buckwheat/wallet/BudgetConstructor.kt` | Modify | Period preset chips; account multi-select when multi-account is on (phase 2). |
  | `app/src/main/java/com/danilkinkin/buckwheat/wallet/Wallet.kt` | Modify | Re-apply flow, paused state, pass scope to set/change. |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/WholeBudgetCard.kt` | Modify | Warning/over state at 80/100 and paused badge. |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/RestAndSpentBudgetCard.kt` | Modify | Recommended daily line. |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/Analytics.kt` | Modify | Paused banner; wire the new budget metrics. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/NotificationsSheet.kt` | Modify | Add the overall budget alert toggle. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoryCapsSheet.kt` | Modify | Show caps as part of the budget plan; per-plan caps only in phase 2. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoryCapsViewModel.kt` | Modify | Same. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/PastPeriodsSheet.kt` | Modify | Scope/currency badges on period cards. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/PeriodDetailSheet.kt` | Modify | Recommended daily and scope details for past periods. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/BudgetPeriod.kt` | Modify | Phase 2 scope columns. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/dao/BudgetPeriodDao.kt` | Modify | Phase 2 prune/lookup queries and optional limit table access. |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | v25→v26 migration for phase 2 fields. **Currently dirty: coordinate before touching.** |
  | `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` | Modify | Serialize/parse new `BudgetPeriod` fields with defaults. |
  | `app/src/main/res/values/strings.xml` | Modify | Alert, paused, re-apply, recommended-daily, preset and scope strings. |

- **Data model/migration:**
  - Phase 1 (no Room migration):
    - `budgetDataStore`: `budgetCurrency: String` (ISO code or custom value; absent = legacy, not paused).
    - `settingsDataStore`: `budgetAlertNotified: String` in the form `"80@<periodStartEpochDay>;100@<periodStartEpochDay>"`; optional `budgetAlertsEnabled: Boolean`.
  - Phase 2 (`budget_periods`):
    - `period_type TEXT NOT NULL DEFAULT 'CUSTOM'` (`DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`, `CUSTOM`).
    - `track_type TEXT NOT NULL DEFAULT 'ALL'`.
    - `budget_type TEXT NOT NULL DEFAULT 'EXPENSE'` (`EXPENSE`, `SAVINGS`).
    - `account_ids TEXT NOT NULL DEFAULT ''` (CSV of `accounts.id`; empty = all).
    - `paused INTEGER NOT NULL DEFAULT 0`.
    - Index `index_budget_periods_start_date ON budget_periods(start_date)` (lookup/prune).
  - If per-plan category limits are added:
    - `budget_category_limits`: `id INTEGER PRIMARY KEY AUTOINCREMENT`, `period_id INTEGER NOT NULL`, `category TEXT NOT NULL`, `limit_amount TEXT NOT NULL`, `currency_code TEXT NOT NULL DEFAULT ''`, FK `period_id → budget_periods(id) ON DELETE CASCADE`, unique `(period_id, category)`, index on `period_id`.
  - If account scoping affects archives: `archived_transactions.counted_in_budget INTEGER NOT NULL DEFAULT 1`, plus the same on `transactions` for the active period.
  - Migration: one `AutoMigration25to26` when every change is a defaulted column; a manual migration otherwise (e.g. backfilling `counted_in_budget` or period scope from archived currency). `DatabaseModule.kt` is currently owned by another session.
  - Backup: `BackupData.BudgetPeriod` codec must add the new fields with defaults. `BACKUP_VERSION` is 1 and `parseBackupData` rejects any other version; keep version 1 and defaulted fields so old backups still restore, or teach the parser to accept version 1 while writing version 2.

- **UI changes:**
  - Wallet/Budget summary: paused banner with "Re-apply in <currency>", recommended daily amount, days left.
  - Budget constructor: period preset chips (day/week/month/year/custom) that only prefill dates; account multi-select when multi-account is enabled; optional expense/savings toggle later.
  - Category caps sheet: keep the current list; later group under the active plan and show plan currency.
  - Analytics: 80% warning / over-budget state on the budget cards, paused badge, recommended daily.
  - Past periods / period detail: currency and scope badges; recommended daily for finished periods.
  - Notifications settings: opt-in overall budget alerts.
  - No navigation restructure: everything stays inside existing sheets.

- **Tests:**
  - `BudgetPaceTest` (new, pure JVM): DST boundary days-left, period over, recommended daily zero/negative, level at 79.99/80/99.99/100/250, alert-id jump 0→100 marks both.
  - `BudgetAlertTrackerTest` (new, Robolectric DataStore): once per threshold, new period re-arms, old-period keys pruned, persisted-before-notify semantics.
  - `SpendsRepositoryBudgetTest` (extend): currency pause, alert trigger after `addSpent`, ledger cleared by `setBudget`.
  - `BudgetPeriodTest` (extend): scope normalization and period presets.
  - `CategoryCapsTest` (extend if the shared threshold helper changes).
  - `DatabaseMigrationTest` (extend): v25→v26 validates and preserves a period.
  - `BackupDataTest` (extend): new fields round-trip and old JSON parses.

- **Effort:** Phase 1 **M** (1–3 days); full scoping **L** (1–2 weeks).
  Risk: **medium-high** overall, low-medium for phase 1.
  Main risks: counter drift / double counting in `addSpent`/`editSpent`/`removeSpent`; account-scoped spends breaking archive and lifetime balances; savings budgets double counting goal allocations; migration conflicting with the other session's `DatabaseModule.kt` changes; backup incompatibility; user confusion if a currency switch pauses the budget.

- **Dependencies/blockers:**
  - `DatabaseModule.kt` is currently modified by another session; any v26 migration must wait or be coordinated.
  - Multi-account setting/`Account` entity (also dirty) for account scoping.
  - A reliable goal-allocation marker on transactions before a savings budget type can work.
  - Product decision on pause semantics (hard pause vs warning + re-apply) and on track-type meaning.
  - `POST_NOTIFICATIONS` permission for the new alert channel.
  - Existing category caps live in `settingsDataStore`; per-plan caps need a decision on migration vs keeping global caps.

---

### F12. Recurring/subscriptions (pckt #10, Cashiro #10, priority P1)

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes, with a staged scope. Buckwheat already has the full monthly recurring loop: template entity, detector, due reminder, dedup, OFF/ASK/SILENT auto-apply, safe-to-spend reservation and pattern forecasts.
  The delta is mostly intelligence, not plumbing:
  - the detector only understands monthly cadence and a strict 80% gap fit;
  - there is no subscription lifecycle (`nextPaymentDate`, `lastPaidDate`, hidden/active);
  - there is no normalized monthly cost or overdue flag;
  - charge matching is exact amount + exact comment;
  - there is no mandate parsing or identity by mandate number.
  pckt's detector generalizes cleanly to weekly/monthly/quarterly with a cadence table and is a pure function, matching Buckwheat's test style. Cashiro's mandate pipeline is valuable for Indian auto-debits but depends on notification text metadata; Buckwheat's privacy rules say raw notification text is never stored or logged, and the current parser output is limited to amount/merchant/type/currency/account hint. Mandate reference handling therefore needs a privacy decision (see below), while the transaction-history detector can be done without it.

- **Can we borrow the whole thing?**
  Partially.
  - pckt (GPL-3.0): the detector algorithm (median ±20%, cadence windows, ≥60% gap fit, stale cutoff, monthly cost, overdue) is borrowable as an idea and can be reimplemented in Kotlin. It is Dart, so no code reuse.
  - Cashiro (AGPL-3.0): never copy code. The identity rule (mandate number else merchant+amount), ±5% tolerance and "reactivate only when the next date moves forward" are small algorithms that can be reimplemented. Its `SubscriptionEntity` includes `sms_body`, which Buckwheat must not store.
  - The "whole thing" is not advisable: per-bank mandate parsers are a large surface and Buckwheat only sees notifications, not SMS bodies.

- **Implementation approach:**

  **Stage 1 — cadence model + detector upgrade (S–M).**
  1. Add a pure `RecurringCadence` model:
     - `WEEKLY(expectedGap = 7, window = 5..9, averagePeriodDays = 7)`.
     - `MONTHLY(30, 25..36, 30.4)`.
     - `QUARTERLY(91, 80..100, 91.25)`.
     - `SEMI_ANNUAL(182, 165..200, 182.5)`.
     - `ANNUAL(365, 330..400, 365.25)`.
     - `CUSTOM(days)`.
     - `fitGaps(gaps)` accepts a cadence when ≥2 gaps fit and ≥60% of gaps fit (pckt).
     - `monthlyEquivalent(amount, cadence) = amount * 30.4 / averagePeriodDays`.
     - `nextOccurrence(anchor, cadence, after)` with month-end clamping (generalize the existing `SafeToSpend.nextDueDate` rule).
     - `isStale(lastSeen, cadence, today)` = missed more than two cycles.
     - `isOverdue(nextDate, today)`.
  2. Rewrite `RecurringSuggestions.detect`:
     - keep grouping by `MerchantCategoryMemory.normalizeMerchant`;
     - require ≥3 distinct days;
     - median amount, keep payments within ±20% of median (pckt) instead of the current all-within-±15% rule;
     - compute gaps, try every cadence, pick the best fit (most fitted gaps, then smallest |median gap − expected gap|);
     - stale cutoff per cadence, not a fixed 45 days;
     - output `cadence`, `typicalAmount`, `occurrences`, `lastDate`, `nextDate`, `monthlyCost`, `isOverdue`, and `dayOfMonth` only for monthly;
     - existing templates still suppress by normalized comment.
  3. Show cadence, monthly cost and overdue badge in the suggestions card.

  **Stage 2 — subscription lifecycle + due processing (M).**
  4. Extend `RecurringTemplate` rather than adding a parallel entity (it is already used by backup, patterns, safe-to-spend, the receiver and the VM):
     - `cadence`, `anchorDate`, `nextPaymentDate`, `lastPaidDate`, `state`, `source`, `mandateKey`, optional `category`.
     - Keep `enabled` as the user pause; `state` is the automatic lifecycle (`ACTIVE`/`HIDDEN`). Effective active = `enabled && state == ACTIVE`.
     - `dayOfMonth` remains for monthly; for other cadences use `anchorDate`.
     - Lazy backfill: when `nextPaymentDate` is null, derive it from `dayOfMonth`/`anchorDate` and today.
  5. DAO additions: `getActive()`, `getDueOnOrBefore(date)`, `findByMandateKey`, `findByMerchant(comment)`.
  6. Replace the day-of-month loop in `SpendsViewModel.processDueRecurringPayments` with per-template occurrence expansion between `lastRecurringAppliedDate` and today, using `nextOccurrence`; advance `nextPaymentDate` when an occurrence is queued/charged so it cannot double-charge. Keep the existing DataStore marker and OFF/ASK/SILENT semantics.
  7. Generalize `RecurringPaymentAlertReceiver` to list due and overdue templates; generalize `RecurringDueDedup` to normalized comment + amount within ±5% and the due window; keep `RecurringDueContent` formatting with cadence/overdue labels.
  8. On a recorded charge: update `lastPaidDate`, advance `nextPaymentDate`, set state `ACTIVE`.
  9. `SafeToSpend`: generalize `nextDueDate` and sum all occurrences inside the 7-day horizon (a weekly subscription can occur twice).
  10. Patterns/insights: carry cadence and monthly equivalent into `PatternRecurringTemplate`; `recurringTemplateForecasts` uses `monthlyEquivalent * 12` for annual; the subscription price-change insight should use the ±5% tolerance to avoid noise.

  **Stage 3 — mandate detection from notification text (M–L, gated by privacy review).**
  11. Extend `MoneyNotificationParser` with a `MandateInfo` result separate from money movement:
      - cue detection: "mandate", "UMN", "SI", "standing instruction", "e-mandate", "auto debit", "will be debited on", "next debit";
      - extract the mandate reference and next debit date, and the maximum amount when the text says "up to Rs X";
      - mandate-setup notifications must **not** become pending spends (the current spend cues would otherwise classify "auto-debit ... will be debited" as a spend).
  12. Privacy: raw text stays in memory. The current product rule allows storing only parsed amount/merchant/type/currency/account hint. Recommended adaptation: store a salted SHA-256 `mandateKey` (not the raw UMN) plus `nextDate`/`billingCycle` metadata, or keep the matching in memory and persist nothing. This needs explicit approval before implementation.
  13. If approved, `CaptureIngestor` calls a `SubscriptionMatcher` on mandate setup (never records a charge), and `PendingCapturesViewModel.confirm`/`SpendsRepository.addSpent` calls it for confirmed charges.
  14. `SubscriptionMatcher`:
      - identity: exact `mandateKey` first, else normalized merchant + amount within ±5% (`abs(a-b) <= b * 0.05`);
      - on a mandate update for a `HIDDEN` row: reactivate only when the new next date is strictly later than the stored one **and** in the future (Cashiro's rule); never move the next date backwards;
      - on a matching charge: advance `nextPaymentDate` until it is in the future, set `lastPaidDate`, state `ACTIVE`;
      - ambiguity: prefer ACTIVE, then latest `lastPaidDate`, then smallest amount delta.
  15. Billing-cycle helpers: `calculateNextPaymentDate(cadence, from)` advancing until future, and `monthlyEquivalent(cadence, amount)`.

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/RecurringTemplate.kt` | Modify | Cadence, anchor/next/last dates, state, source, mandate key, optional category. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/dao/RecurringDao.kt` | Modify | Active/due queries, mandate and merchant lookups, lifecycle updates. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/recurring/RecurringCadence.kt` | New | Cadence table, gap fit, next occurrence, stale/overdue, monthly equivalent. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/recurring/SubscriptionMatcher.kt` | New | Identity, ±5% tolerance, reactivation rule, next-date advance. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringSuggestions.kt` | Modify | Multi-cadence detector with ±20%, ≥60%, stale, monthly cost, overdue. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringPaymentsViewModel.kt` | Modify | New suggestion fields; cadence-aware add/update; state actions. |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringPaymentsSheet.kt` | Modify | Cadence selector, next date, monthly cost, overdue/hidden badges. |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/SpendsViewModel.kt` | Modify | Generalize `processDueRecurringPayments` to cadence occurrences and next dates. |
  | `app/src/main/java/com/danilkinkin/buckwheat/notifications/RecurringPaymentAlertReceiver.kt` | Modify | Due-or-overdue list, cadence-aware dedup. |
  | `app/src/main/java/com/danilkinkin/buckwheat/notifications/RecurringDueDedup.kt` | Modify | Normalized merchant + ±5% amount matching. |
  | `app/src/main/java/com/danilkinkin/buckwheat/notifications/RecurringDueContent.kt` | Modify | Cadence and overdue text. |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/SafeToSpend.kt` | Modify | Generalized next due date and multiple occurrences in the horizon. |
  | `app/src/main/java/com/danilkinkin/buckwheat/patterns/PatternData.kt` | Modify | `PatternRecurringTemplate` gains cadence/monthly equivalent. |
  | `app/src/main/java/com/danilkinkin/buckwheat/patterns/PatternEngine.kt` | Modify | Forecast annual total from monthly equivalent. |
  | `app/src/main/java/com/danilkinkin/buckwheat/patterns/PatternsViewModel.kt` | Modify | Map cadence fields into patterns. |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/insights/BuildInsightInputs.kt` | Modify | ±5% price-change tolerance. |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/MoneyNotificationParser.kt` | Modify | Mandate-setup classification and mandate metadata (stage 3, privacy-gated). |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Call the matcher on mandate setup (stage 3). |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt` | Modify | Call the matcher on confirmed charges (stage 3). |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | v25→v26 migration for recurring columns/index. **Currently dirty: coordinate.** |
  | `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt` | Modify | Serialize/parse new `RecurringTemplate` fields with defaults. |
  | `app/src/main/res/values/strings.xml` | Modify | Cadence, monthly cost, overdue, hidden, mandate strings. |

- **Data model/migration:**
  - `recurring_templates` additions (all defaulted so existing rows stay monthly/active):
    - `cadence TEXT NOT NULL DEFAULT 'MONTHLY'`.
    - `anchor_date INTEGER` (nullable; first known due date).
    - `next_payment_date INTEGER` (nullable; lazy-derived when absent).
    - `last_paid_date INTEGER` (nullable).
    - `state TEXT NOT NULL DEFAULT 'ACTIVE'` (`ACTIVE`, `HIDDEN`).
    - `source TEXT NOT NULL DEFAULT 'MANUAL'` (`MANUAL`, `DETECTED`, `MANDATE`).
    - `mandate_key TEXT` (nullable; only if the privacy decision allows).
    - `category TEXT` (nullable).
    - Index `index_recurring_templates_state_next_payment_date ON recurring_templates(state, next_payment_date)`.
  - Optional transaction link (phase 2): `transactions.recurring_id INTEGER` and `archived_transactions.recurring_id INTEGER`, index on `recurring_id`; or skip and keep matching derived.
  - `pending_captures` additions only if mandate metadata is persisted: `mandate_key TEXT`, `mandate_next_date INTEGER`, `billing_cycle TEXT` (stage 3, gated).
  - DB version 25→26. A single migration can carry both F11 and F12 columns. Room `AutoMigration` is enough for defaulted columns; a manual migration is needed for any backfill (for example `next_payment_date` from `day_of_month`, or `state` from `enabled`).
  - Backup: `RecurringTemplate.toJson()/toRecurringTemplate()` must add fields with defaults; old backups must keep parsing (`optString`/`optInt` defaults).

- **UI changes:**
  - Recurring payments sheet: cadence chip row, day-of-month only for monthly, next charge date, monthly cost, overdue badge, hidden/active state, mandate badge.
  - Suggestions: cadence label, normalized monthly cost, overdue marker.
  - Due notification: list due and overdue, not only today's day-of-month.
  - Pattern insights: monthly equivalent and annual total for every cadence.
  - No new navigation: stays inside `RECURRING_PAYMENTS_SHEET` and `RECURRING_CHARGE_CONFIRM_SHEET`.

- **Tests:**
  - `RecurringCadenceTest` (new, pure JVM): weekly/monthly/quarterly windows, ≥60% fit with ≥2 gaps, stale cutoff, monthly equivalent, month-end clamp, overdue.
  - `SubscriptionMatcherTest` (new): mandate identity first, merchant+amount within ±5%, outside tolerance no match, hidden reactivates only on a forward future date, same/older date stays hidden, charge advances the next date.
  - `RecurringSuggestionsTest` (extend): quarterly series, ±20% boundary, 60% gap fit, cadence-specific stale, monthly cost, overdue.
  - `RecurringDueDedupTest` (extend): ±5% amount and normalized comment.
  - `RecurringDueContentTest` (extend): cadence and overdue text.
  - `SafeToSpendTest` (extend): weekly cadence twice in a 7-day horizon.
  - `PatternEngineTest` (extend): annual forecast from monthly equivalent.
  - `MoneyNotificationParserTest` (extend, stage 3): mandate setup does not create a spend; mandate metadata extracted; OTP/failed/request still rejected.
  - `DatabaseMigrationTest` (extend): v25→v26 validates and preserves a monthly template.
  - `BackupDataTest` (extend): new recurring fields round-trip; old JSON parses.
  - `RecurringPaymentsSheetTest` / `RecurringChargeConfirmSheetTest` (extend): cadence UI and confirm flow.

- **Effort:** **L** (1–2 weeks) total; stage 1 is S–M (half day to 2 days), stage 2 is M (2–4 days), stage 3 is M–L (3–6 days plus privacy review).
  Risk: **medium**.
  Main risks: date math at month ends/DST; double charging in auto-apply; false-positive subscriptions from merchant normalization; mandate false positives and privacy-rule violation; migration ripples through backup, patterns, safe-to-spend and tests; `DatabaseModule.kt` conflict with another session.

- **Dependencies/blockers:**
  - `DatabaseModule.kt` is currently modified by another session; migration must be coordinated.
  - Explicit privacy/product approval for storing mandate metadata (or accept merchant+amount matching only).
  - Real notification fixtures from Indian banks for mandate cues; without them, mandate detection should stay heuristic and opt-in.
  - `RecurringTemplate` is consumed by backup, patterns, `SafeToSpend`, the receiver and the VM, so every field addition must be updated everywhere.
  - Existing `dayOfMonth` UI/behaviour must stay backward-compatible for monthly users.

---

## Summary

| Feature | Verdict | Effort | Key risk |
|---|---|---|---|
| F11 Budgets | ADAPT | M phase 1, L full | Counter/archive correctness when adding scoping; migration conflict |
| F12 Recurring/subscriptions | ADAPT | L (S–M detector, M lifecycle, M–L mandate) | Date math/double charging; mandate privacy and false positives |

---

# Integration Feasibility: F13–F17 (AI grounding, keyboard, review UX, design system, settings)

Read-only code analysis of Buckwheat at `D:\Just-try\buckwheat` (GPL-3.0).
No file was edited, no Gradle task was run. The working tree had other-session changes
(`accounts/AccountBalances.kt`, `data/entities/Account.kt`, `di/BackupRepository.kt`,
`di/DatabaseModule.kt`, `editor/account/AccountSelector.kt`, `settings/AccountsSheet.kt`,
`app/src/test/.../accounts/AccountBalancesTest.kt`, untracked balance-snapshot files and
`REPO_BORROW_ANALYSIS.md`); those were left untouched and only read where needed.

Sources consulted: `REPO_BORROW_ANALYSIS.md` sections 1–7 (TL;DR, baseline, license
guardrails, borrow matrix), pckt §4.9 (LLM fallback parser), pckt §5 (UI/design system),
pckt Tier A/B lists (#6/#7/#8/#11/#15–#17/#19/#22–#25), Cashiro §6 (UI/UX), §7.6 (AI),
§11 ranked borrow list (#11, #19, #23). The analysis file has no F13–F17 labels; features
were mapped by keyword.

## Baseline facts verified in code

- Modules: `:app`, `:llm` (engine + model catalog), `:ocr`. UI is Jetpack Compose Material 3
  (`compose = 1.13.1`, `composeMaterial3 = 1.3.2`), Room database version **25**,
  `@Database` in `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt`.
- No navigation restructure exists or is allowed: the app is one `MainScreen` with an
  `Editor` top sheet, `History` below, and a stack of independent bottom sheets
  (`home/BottomSheets.kt`, each `BottomSheetWrapper` is its own `ModalBottomSheetLayout`).
- Custom keyboard is the core amount input: `keyboard/Keyboard.kt` (39 KB),
  `KeyboardViewModel.kt`, `rememberAppKeyboard.kt`, `KeyboardButton.kt`, plus
  `editor/EditableTextWithLabel.kt` and `editor/CurrentSpendEditor.kt`.
- Grounded AI already exists in `agent/` + `ai/` + `llm/`.

---

### F13. AI grounding/tooling (pckt #6/#7/#8, Cashiro #19) — priority P1

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes, and most of the idea is already implemented. Buckwheat's product rule is "grounded AI:
  DB facts + NumberGuard + prompt caps; any AI write = draft → confirm → execute". Verified
  existing pieces:
  - `agent/tools/AnswerTemplates.kt` `NumberGuard`: every number in model prose must already
    exist in the `FactSheet` (or chart), with label-proximity checks (budget vs spent vs
    remaining vs projected vs income vs average/day vs total balance), named
    category/merchant/account total checks, sign-sensitive rounding tolerance
    (`maxOf(0.51, |candidate| * 0.0005)`), and sentence-prefix validation for streaming.
  - `agent/AgentOrchestrator.kt`: deterministic intent routing first; the model classifier is
    limited to read-only intents (`READ_ONLY_INTENTS`); date slots never come from the model;
    `PromptFactCap` caps facts JSON at 4200 chars while keeping valid JSON; history is capped
    (4 turns × 220 chars); output 256 tokens; timeouts.
  - `agent/tools/IntentParser` (`IntentRouter.kt`): strict `parseIntentKey`, explicit relative
    date phrases only, locale-tolerant money parse.
  - Confirm-before-write: `agent/settings/ChatViewModel.kt` builds `PendingTransactionDraft` /
    `PendingDeleteDraft` and writes only from the explicit Add/Delete tap (`confirmDraft`,
    `confirmDelete`), with undo (`undoDraft`, `undoDelete`).
  - Per-turn KV reset: `llm/.../engine/LocalLlmEngine.kt` `generate()` creates a new
    `Conversation` per call and always closes it ("reusing one across turns leaks recurrent
    state on the current LiteRT-LM release").
  - Category names from AI are validated against `SpendCategory` (`data/categories/SpendCategorizer.kt`
    `parseCategoryResponse`), and AI only fills rows with a null category
    (`data/categories/CategoryAssigner.kt`).
  Delta (what is missing):
  - No plausibility cap on amounts entering agent drafts or voice parsing;
    `IntentRouter.parseMoneyAmount` accepts any positive `BigDecimal`. Only
    `capture/MoneyNotificationParser.kt` caps at `999999999999`.
  - Direction/category-kind consistency is not enforced: the draft card shows spend-category
    chips even when Income is selected, and `confirmDraft` persists `category` for INCOME rows
    too (`category = draft.category.takeIf { it.isNotBlank() }`).
  - `confirmDraft` does not validate a category against the saved custom categories
    (`SavedCategoryDao`), only against the enum used by the chip row.
  - AI can effectively "lock rules": `MerchantCategoryMemory.learn` (in
    `data/categories/MerchantCategoryMemory.kt`) learns from **all** persisted categories,
    including AI-assigned ones (its own comment says "user (or keyword/AI assignment)"), and
    `CategoryAssigner` persists AI categories permanently. pckt's "AI never locks a merchant
    rule" invariant is therefore not fully held.
  - `PromptFactCap` guarantees valid JSON but does not explicitly protect totals from being
    dropped, and there are no `*_formatted` twins for arrays.
  - GPU→CPU fallback: `AgentBackend` is AUTO/CPU/GPU, AUTO maps to CPU, GPU is an explicit
    opt-in; a failed GPU load ends in `EngineState.Error` with no CPU retry.

- **Can we borrow the whole thing?**
  Partially. pckt is GPL-3.0 Flutter/Dart: direct code reuse is impossible; porting logic to
  Kotlin keeps GPL obligations and requires attribution. Cashiro is AGPL-3.0: ideas only, never
  code. Buckwheat is GPL-3.0. The validation checklist (cap, category/direction, AI-never-locks,
  confirm-before-write, budgeting) can be reimplemented in our own Kotlin; NumberGuard already
  covers the source-literal rule more strongly than pckt (it validates against tool facts, not
  just the prompt text).

- **Implementation approach:**
  1. Extract a pure draft validator `DraftValidation` used by `ChatViewModel.confirmDraft`:
     amount parse > 0 and <= `AmountLimits.MAX_MONEY` (new shared `util/AmountLimits.kt`,
     value `999999999999` matching the capture parser); date ISO parse; category must be empty
     for INCOME or a member of built-in + saved custom categories; comment length cap.
  2. In `ChatScreen.PendingDraftCard`, hide category chips when Income is selected and show a
     hint; surface field errors from the existing `draftError`.
  3. Category provenance: add a `category_source` column (USER / OFFLINE / AI / LEARNED) to
     transactions (and archived transactions) so `MerchantCategoryMemory.learn` only learns
     from USER rows. This is a Room migration (see Data model). If migration cost is too high,
     a lighter interim: exclude AI-assigned uids from learning via a persisted uid set, and
     document the limitation.
  4. `PromptFactCap`: add a protected-key set (`totalSpent`, `totalIncome`, `budget`,
     `remaining`, `spent`, `totalBalance`, `projectedTotal`, `dailyBudget`) that is never
     dropped, and shrink arrays before fields (already the order). Add a formatted twin for
     transaction arrays if the model needs amounts in prose.
  5. GPU→CPU fallback in `LocalLlmEngine.loadLocked`: catch `Throwable` (rethrow
     `CancellationException`), close the failed engine, retry with `Backend.CPU()` when the
     preference was GPU, and report the actual backend in `EngineState.Ready`. Note the
     existing comment: a GPU *driver crash* kills the process, so this only covers init/JNI
     failures, which is still the common case.
  6. Surface the effective backend in `LocalAiSettingsScreen` ("GPU unavailable, using CPU").

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/util/AmountLimits.kt` | New | Shared `MAX_MONEY` (and optional `isPlausible`) |
  | `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/DraftValidation.kt` | New | Pure draft validation (amount cap, date, category/direction) |
  | `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/ChatViewModel.kt` | Modify | Use `DraftValidation` in `confirmDraft`; block income+category |
  | `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/ChatScreen.kt` | Modify | Hide category chips for Income, show validation hint |
  | `app/src/main/java/com/danilkinkin/buckwheat/agent/AgentOrchestrator.kt` | Modify | Protected totals in `PromptFactCap` |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/categories/MerchantCategoryMemory.kt` | Modify | `learn` accepts only user-confirmed categories |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/Transaction.kt` | Modify | `categorySource` column (only if provenance migration is done) |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/ArchivedTransaction.kt` | Modify | Same column for archived rows |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | Version bump + migration for `category_source` |
  | `llm/src/main/java/com/danilkinkin/buckwheat/agent/engine/LocalLlmEngine.kt` | Modify | GPU→CPU retry on load failure |
  | `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/LocalAiSettingsScreen.kt` | Modify | Effective-backend hint |
  | `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/LocalAiViewModel.kt` | Modify | Expose actual backend when available |
  | `app/src/test/java/com/danilkinkin/buckwheat/agent/PromptFactCapTest.kt` | Modify | Totals survive truncation |
  | `app/src/test/java/com/danilkinkin/buckwheat/agent/settings/DraftValidationTest.kt` | New | Cap, date, category/direction cases |
  | `app/src/test/java/com/danilkinkin/buckwheat/data/categories/MerchantCategoryMemoryTest.kt` | Modify | AI-sourced rows are not learned |

- **Data model/migration:**
  Relevant only for the `category_source` provenance piece: Room DB v25 → v26, `ALTER TABLE
  transactions ADD COLUMN category_source TEXT`, same for `archived_transactions`, plus a
  manual/AutoMigration entry in `DatabaseModule`. If F15 is implemented in the same release,
  ship one shared 25 → 26 migration containing both features' columns.

- **UI changes.**
  Draft card: category chips hidden for Income, inline validation error. Local AI settings:
  "using CPU" hint when GPU fell back. No new screens.

- **Tests.**
  `DraftValidationTest` (pure): zero/negative/over-cap amounts, invalid date, income with
  category, unknown category. `PromptFactCapTest`: protected totals kept while arrays shrink.
  `MerchantCategoryMemoryTest`: AI-sourced categories excluded. GPU fallback cannot be tested
  on the JVM (LiteRT native); verify on the emulator/device manually (blocked in this session:
  no builds).

- **Effort:** M (about 1–2 days) · risk: medium.
  Main risks: the `category_source` migration touches core transaction tables; GPU fallback
  cannot catch native crashes and needs device verification; product decision needed on
  whether AI-assigned categories may feed merchant memory at all.

- **Dependencies/blockers.**
  F15 shares the DB migration. GPU verification needs the emulator/device and a build (not run
  here). The `MerchantCategoryMemory` change needs a product decision. No external library.

---

### F14. Keyboard/amount input (pckt #11, Cashiro #11) — priority P2

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes, with a strict "opt-in" constraint: the custom keyboard is core UX and must keep its
  current default layout. Verified existing pieces:
  - Regroup-as-you-type display: `util/visualTransformationAsCurrency.kt` uses `numberFormat`
    (locale grouping) for the amount field; raw value stays ungrouped.
  - Leading-zero strip and 2-decimal limit: `tryConvertStringToNumber` drops leading zeros,
    keeps the first dot, truncates the fraction to 2 digits.
  - Selection at end: `base/TextFieldWithPaddings.kt` resets selection to `TextRange(value.length)`
    on external value changes; the keypad appends.
  - Dynamic font size: `calcAdaptiveFont` (40–80 sp) in `TextFieldWithPaddings`.
  - Animated counter: `base/AnimatedNumber.kt` exists (used by `editor/toolbar/restBudgetPill/ValueLabel.kt`
    and `patterns/PatternsSheet.kt`) but not by the editor amount.
  Delta:
  - No inline math (`+ - * / % ()`), no live result line, no operator keys.
  - Fraction digits are hardcoded to 2, not per-currency (JPY 0, KWD 3).
  - No max whole-digit guard; the dot key stays active when a dot already exists.
  - Selection is not force-held at the end when the user taps inside the field.

- **Can we borrow the whole thing?**
  Partially. pckt's formatter is Dart under GPL-3.0 (reimplement, attribute); Cashiro's
  `SimpleMathEvaluator` and `AmountInput` are AGPL-3.0 (ideas only, never code). The
  expression evaluator is a standard shunting-yard algorithm and can be written from scratch.

- **Implementation approach:**
  1. `AmountExpression` (pure): normalize the locale divider to `.`; tokenize numbers,
     `+ - * / % ( )`; implicit `*` before `(`; shunting-yard to RPN; evaluate with
     `BigDecimal`/`DECIMAL64`; `%` as postfix `/100`; reject division by zero, negatives,
     result > `MAX_MONEY`, expression length > 60, nesting > 3; round to the currency's
     fraction digits, HALF_UP.
  2. Keyboard calculator mode: keep the default keypad unchanged; add a small "=" toggle. When
     active, show an operator row and a live result line (`= 123.45`, animated with
     `AnimatedNumber`); digits/operators edit a local expression string; `=` commits the
     evaluated value through the existing `rawSpentValue` path and exits the mode. Backspace
     edits the expression; the normal apply/delete column stays untouched.
  3. Thread `maxFractionDigits` through `tryConvertStringToNumber`, `fixedNumberString` and
     `visualTransformationAsCurrency`, derived from `ExtendCurrency` (`Currency.defaultFractionDigits`
     for FROM_LIST, else 2). Update `CurrentSpendEditor`, `EditableTextWithLabel`, `Keyboard`.
  4. Whole-digit cap (12 digits, shared with F13's `AmountLimits`), dot-key no-op when a dot is
     already present, and force selection to end in `TextFieldWithPaddings.onValueChange`.

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/keyboard/AmountExpression.kt` | New | Tokenizer, shunting-yard, BigDecimal evaluation |
  | `app/src/main/java/com/danilkinkin/buckwheat/keyboard/Keyboard.kt` | Modify | Calculator toggle, operator row, live result line, dispatch |
  | `app/src/main/java/com/danilkinkin/buckwheat/keyboard/KeyboardViewModel.kt` | Modify | New `KeyboardAction`s (operator/paren/percent/equals/clear) |
  | `app/src/main/java/com/danilkinkin/buckwheat/keyboard/rememberAppKeyboard.kt` | Modify | Dispatcher signature if actions gain values |
  | `app/src/main/java/com/danilkinkin/buckwheat/util/visualTransformationAsCurrency.kt` | Modify | `maxFractionDigits`, whole-digit cap, dot guard |
  | `app/src/main/java/com/danilkinkin/buckwheat/editor/CurrentSpendEditor.kt` | Modify | Pass currency fraction digits; expression commit |
  | `app/src/main/java/com/danilkinkin/buckwheat/editor/EditableTextWithLabel.kt` | Modify | Pass fraction digits; selection-at-end |
  | `app/src/main/java/com/danilkinkin/buckwheat/base/TextFieldWithPaddings.kt` | Modify | Enforce selection at end |
  | `app/src/main/java/com/danilkinkin/buckwheat/base/AnimatedNumber.kt` | Modify (reuse) | Optional style param for the result line |
  | `app/src/main/res/values/strings.xml` | Modify | Key content descriptions, "= result", error text |
  | `app/src/test/java/com/danilkinkin/buckwheat/keyboard/AmountExpressionTest.kt` | New | Precedence, parens, percent, div-by-zero, caps, rounding |
  | `app/src/test/java/com/danilkinkin/buckwheat/util/NumberFormatTest.kt` | Modify | Currency fraction digits, leading zeros, dot guard |

- **Data model/migration:** none.

- **UI changes.**
  Optional calculator mode on the existing keypad (operators, `=`, live result line), dot key
  disabled when already present, per-currency decimal behavior. Default keypad and apply/delete
  flow unchanged.

- **Tests.**
  Pure `AmountExpressionTest`; formatter tests for `tryConvertStringToNumber` (JPY/KWD/2-dp,
  extra dots, 12-digit cap); existing `NumberFormatTest` extended. Keyboard layout is manual/visual
  verification.

- **Effort:** M (1–3 days) · risk: medium.
  Main risks: touching the core keyboard; expression-mode state can desync from `rawSpentValue`;
  locale decimal divider; product decision on `%` semantics (percent vs modulo) and whether
  operators belong on the main keypad.

- **Dependencies/blockers.**
  Reuses `util/AmountLimits.kt` from F13. Needs a product/design decision on the calculator
  affordance. Strings must be localized.

---

### F15. Review UX (pckt #15/#16/#17, Cashiro #7/#23) — priority P2

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Partially, and privacy rules shape it heavily. Verified existing pieces:
  - `capture/PendingCapturesSheet.kt`: per-capture card with editable amount/merchant, account
    chips (only when multi-account is on), category chips for spends, Confirm/Discard, empty text.
  - `capture/PendingCapturesViewModel.kt`: captures/count/accounts flows, 30-day cleanup,
    double-tap guard, confirm inserts a Transaction then deletes the capture, discard deletes.
  - `data/entities/PendingCapture.kt`: package, amount, type, merchant, currency, detectedAt,
    unique `dedup_key`, accountId. **No status, reason, confidence or link to the created
    transaction.**
  - `capture/CaptureIngestor.kt`: toggle gate, parser, ±2 min semantic dedup, last-4 account
    match, insert + notify. `capture/MoneyNotificationListenerService.kt` drops non-money and
    unparsed notifications.
  - Settings shows the pending count next to the capture row (`settings/Settings.kt`).
  - History has search and amount filters (`settings/SearchHistorySheet.kt`) and bulk selection.
  Delta:
  - No needs-review flag/banner/filter; no merge panel; no source-evidence card; no inspect
    log with status chips/reason pills; no unrecognized inbox.
  - Provenance is lost: confirming a capture deletes it, so the transaction cannot show where
    it came from.
  - Raw notification text must never be stored, so "source evidence" can only be metadata.

- **Can we borrow the whole thing?**
  Partially. The pckt/Cashiro flows rely on storing raw messages/SMS bodies, which Buckwheat's
  product rules forbid. Borrow the lifecycle and UX shape, not the evidence model. pckt is
  GPL-3.0 (Dart, reimplement), Cashiro is AGPL-3.0 (ideas only).

- **Implementation approach:**
  1. Extend `PendingCapture` with `status` (PENDING / NEEDS_REVIEW / READY / CONFIRMED / MERGED /
     DISCARDED), `reason` (nullable enum string), `confidence` (0–100), `matchedTransactionUid`
     (nullable), `processedAt`. Keep only parsed fields.
  2. `CaptureReview` (pure): `assess(parsed, accountMatched, multiAccountEnabled)` → confidence +
     reasons. Heuristics: base 70; +15 account matched; −20 merchant was a fallback/generic;
     −15 multiple amount candidates; −5 unknown currency; status NEEDS_REVIEW below 60 or when a
     hard reason exists. Parser exposes the signals (it already knows whether the merchant came
     from a title fallback and whether several amount candidates existed).
  3. `matchCandidates(capture, transactions)` (pure): amount exact +40 (within 1 % +25), type +15,
     merchant token overlap up to +25, same day +20 / 1–3 days +10, same account +10,
     dedup-key/reference overlap +20; show at ≥70, preselect Merge at ≥90.
  4. Pending sheet: filter chips (All / Needs review / Ready), status chip + reason pill per row,
     evidence card (package display alias, timestamp, parsed fields, account hint, short dedup
     hash), merge panel (Keep both / Merge with field comparison). Merge updates the existing
     transaction's category/account/blank comment, marks the capture MERGED. Keep both confirms it.
  5. Needs-review banner: a compact item at the top of the History `LazyColumn` (no nav change)
     showing "N captures need review", tapping opens the pending sheet.
  6. Inspect log: retain processed captures (parsed fields only) for the retention window and add
     a `CAPTURE_LOG_SHEET` with status chips and reason pills. Unrecognized inbox: **do not store
     raw text**; a privacy-safe variant is per-package/per-reason counters ("N unreadable
     notifications from HDFC in the last 7 days") plus a text-free diagnostics copy. Any richer
     inbox needs explicit user approval because it would store data beyond the parsed money fields.

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/data/entities/PendingCapture.kt` | Modify | status, reason, confidence, matchedTransactionUid, processedAt |
  | `app/src/main/java/com/danilkinkin/buckwheat/data/dao/PendingCaptureDao.kt` | Modify | pending-only queries, status counts, processed retention, candidate lookup |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/DatabaseModule.kt` | Modify | DB v25 → v26 migration for the new columns |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureReview.kt` | New | Pure confidence/reason/match scoring |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/MoneyNotificationParser.kt` | Modify | `ParsedCapture` carries assessment signals |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Persist status/reason/confidence |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt` | Modify | Filters, merge, mark processed, retention |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesSheet.kt` | Modify | Filter chips, evidence card, merge panel, status/reason UI |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureLogSheet.kt` | New | Inspect log with chips/pills |
  | `app/src/main/java/com/danilkinkin/buckwheat/history/History.kt` | Modify | Needs-review banner item |
  | `app/src/main/java/com/danilkinkin/buckwheat/home/BottomSheets.kt` | Modify | Register the capture log sheet |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/Settings.kt` | Modify | Capture stats + log entry |
  | `app/src/main/res/values/strings.xml` | Modify | Status/reason labels, merge copy, banner |
  | `app/src/test/java/com/danilkinkin/buckwheat/capture/CaptureReviewTest.kt` | New | Confidence, reasons, match scoring |
  | `app/src/test/java/com/danilkinkin/buckwheat/capture/MoneyNotificationParserTest.kt` | Modify | Assessment signals per parse case |
  | `app/src/test/java/com/danilkinkin/buckwheat/capture/CaptureIngestorTest.kt` | Modify | Persisted status/reason |

- **Data model/migration:**
  Yes. `pending_captures` gains `status TEXT NOT NULL DEFAULT 'PENDING'`, `reason TEXT`,
  `confidence INTEGER NOT NULL DEFAULT 100`, `matched_transaction_uid INTEGER`,
  `processed_at INTEGER`; index on `status`. Room v25 → v26 manual migration in
  `DatabaseModule` (the project has no `fallbackToDestructiveMigration`, so every step must be
  covered). If F13 ships its `category_source` migration in the same release, one combined
  migration.

- **UI changes.**
  Pending captures sheet (filters, chips/pills, evidence card, merge panel), a needs-review
  banner in History, a capture log sheet, and capture-stat rows in Settings. No new tab, no nav
  restructure.

- **Tests.**
  Pure `CaptureReviewTest` (assessment and merge scoring). Parser and ingestor tests extended.
  DAO/migration needs a Room instrumentation test (not run here). UI flows need a device.

- **Effort:** M for the core review UX (status/reason/filter/evidence/banner) · L if the merge
  panel, processed log retention and unrecognized-inbox counters are included. Risk: medium.
  Main risks: Room migration on core capture data; privacy sign-off for retained metadata;
  merge semantics (which fields win); keeping the pending count and notifications correct.

- **Dependencies/blockers.**
  F17 stats depend on this. The unrecognized inbox is blocked on an explicit privacy/product
  decision. Migration must be written by hand and tested.

---

### F16. Design system (pckt #19/#23/#24/#25, Cashiro design inventory) — priority P3

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Yes as polish; much already exists. Verified:
  - `ui/Theme.kt`: Material 3 light/dark schemes from a seed, optional dynamic color on
    Android 12+. `ui/Appearance.kt` + `settings/AppearancePanel.kt` already expose accent,
    font, text size and spacing.
  - `ui/Typography.kt`: Manrope, scaled sizes, and tabular figures (`fontFeatureSettings = "tnum"`)
    on `displayLarge`, `displayMedium`, `titleLarge`, `titleMedium`.
  - `analytics/categoriesChart/`: donut with minimum sweep angle, `baseColors` (7 hues)
    harmonized to the primary at render time, category chips, cap battery chips.
  - `analytics/Analytics.kt`: a full dashboard of budget, forecast, min/max, count, calendar,
    category donut, tag chart, trend, insights cards.
  - `base/EmptyState.kt`: tonal icon disc, headline, description, action. Not gradient.
  - Period browsing exists only through `settings/PastPeriodsSheet.kt` + `PeriodDetailSheet.kt`;
    there is no in-page month switcher.
  Delta:
  - The categorical palette is not validated for CVD/contrast, and per-render harmonization
    can shift hues (validation must run on the final colors or harmonization must be limited).
  - No semantic income/expense aliases; only `colorGood/colorNotGood/colorBad/colorSuccess`.
  - Tabular figures are missing from body/label money styles.
  - Empty states have no gradient icon disc.
  - Dashboard has no hero card with daily strip; the tag donut is not top-5 + "Everything else";
    no month switcher shared between dashboard and insights.

- **Can we borrow the whole thing?**
  Partially. Never copy Cashiro's palette code, assets or design docs implementation
  (AGPL-3.0); pckt's palette is Dart/GPL-3.0 (reimplement). Hex values as *data* are facts, but
  we should derive and validate our own palette. Compose APIs (`SharedTransitionLayout`,
  `Brush`) are generic.

- **Implementation approach:**
  1. `ui/CategoryPalette.kt`: move `baseColors` there, define fixed order + neutral catch-all,
     stop hue-shifting for categorical colors (keep only light/dark tone adjustment). Validate
     in `CategoryPaletteTest`: WCAG contrast ≥ 3:1 against surface; CIEDE2000 ΔE ≥ 10 between
     adjacent hues and ≥ 6 for all pairs; simulate protanopia/deuteranopia/tritanopia and repeat.
  2. `ui/Color.kt`: add `colorIncome`/`colorExpense` aliases (harmonized good/bad) and use them
     where both directions render (pending captures, statement import review, analytics net).
  3. `ui/Typography.kt`: `val TextStyle.tabularFigures` helper; apply to money Text styles
     (body/label included).
  4. `base/EmptyState.kt`: `StateIcon` accepts an optional `Brush`; default stays tonal, callers
     opt into a linear gradient. Apply to `history/NoSpends.kt`, pending captures, insights.
  5. `analytics/HeroSummaryCard.kt`: gradient card with `AnimatedNumber` spent value, income /
     per-day / count pills and a mini daily bar strip (group spends by day locally; do not
     depend on `agent/tools`). Insert at the top of `Analytics.kt`.
  6. Donut top-5 + "Everything else" helper (pure, tested) used by `CategoriesChartCard`.
  7. Month switcher phase 1: a header row in Analytics listing completed periods from
     `budgetPeriods`; tapping opens the existing `PeriodDetailSheet`. Phase 2 (optional) threads
     a selected period into `AiInsightViewModel`, which already loads all spends and periods.

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/ui/CategoryPalette.kt` | New | Validated categorical palette + neutral |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/categoriesChart/CategoriesChart.kt` | Modify | Use palette; top-5 + other |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/categoriesChart/SpendCategoriesCard.kt` | Modify | Use palette |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/categoriesChart/DonutChart.kt` | Modify | Unchanged math; accept neutral rest slice |
  | `app/src/main/java/com/danilkinkin/buckwheat/history/TimelineRow.kt` | Modify | Palette import; income/expense amount colors |
  | `app/src/main/java/com/danilkinkin/buckwheat/widget/category/CategoryWidgetData.kt` | Modify | Palette import |
  | `app/src/main/java/com/danilkinkin/buckwheat/widget/category/CategoryWidget.kt` | Modify | Palette import |
  | `app/src/main/java/com/danilkinkin/buckwheat/ui/Color.kt` | Modify | `colorIncome`/`colorExpense` aliases |
  | `app/src/main/java/com/danilkinkin/buckwheat/ui/Typography.kt` | Modify | `tabularFigures` helper |
  | `app/src/main/java/com/danilkinkin/buckwheat/base/EmptyState.kt` | Modify | Optional gradient icon disc |
  | `app/src/main/java/com/danilkinkin/buckwheat/history/NoSpends.kt` | Modify | Gradient empty state |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesSheet.kt` | Modify | Gradient empty state |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/HeroSummaryCard.kt` | New | Hero card with daily strip |
  | `app/src/main/java/com/danilkinkin/buckwheat/analytics/Analytics.kt` | Modify | Hero card + month switcher header |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/PeriodDetailSheet.kt` | Modify | Optional direct open from Analytics |
  | `app/src/main/res/values/strings.xml` | Modify | Switcher and hero strings |
  | `app/src/test/java/com/danilkinkin/buckwheat/ui/CategoryPaletteTest.kt` | New | Contrast, ΔE, CVD checks |
  | `app/src/test/java/com/danilkinkin/buckwheat/analytics/categoriesChart/DonutChartTest.kt` | Modify | Top-5 + other mapping |
  | `app/src/test/java/com/danilkinkin/buckwheat/ui/AppearanceTest.kt` | Modify | If appearance tokens change |

- **Data model/migration:** none.

- **UI changes.**
  Palette hues (fixed, validated), income/expense amount colors, gradient empty-state icons,
  hero summary card, donut top-5 + other, month switcher header in Analytics.

- **Tests.**
  `CategoryPaletteTest` (pure color math), `DonutChartTest` top-5+other, existing analytics tests
  stay green. Visual checks on device.

- **Effort:** M (1–3 days) · risk: low.
  Main risks: harmonization invalidating the palette; taste/design sign-off; donut "other"
  aggregation changing drill-down expectations.

- **Dependencies/blockers.**
  Design sign-off on hues and the month-switcher scope. F15's review banner may compete for
  space at the top of History. No library changes (Compose already has `Brush`).

---

### F17. Settings inventory (pckt #22, Cashiro #23) — priority P3

- **Verdict:** ADAPT

- **Does it suit Buckwheat?**
  Partially. Verified existing:
  - `settings/Settings.kt` + `settings/SettingsGroup.kt`: collapsible, searchable grouped settings
    with `TextRow`/`ButtonRow`, sections Preferences, Budget, Tracking, Capture, AI, Data.
  - Capture group already has the master toggle, listener status text, a link to system
    notification-listener settings, a disclaimer, and a pending-captures row with a count
    (`settings/NotificationAutoCaptureSetting.kt`, `settings/Settings.kt`).
  - Home widgets are launcher app widgets (Glance) pinned via `settings/TryWidget.kt`; there is
    no in-app widget list to reorder/hide.
  - No scan-period dialog exists because notification capture is a live listener; the pending
    retention is a hardcoded 30 days (`PendingCapturesViewModel`).
  - No shared-element transitions anywhere (only `animateContentSize` in one sheet).
  Delta:
  - No single "source card" with parse stats and Connect/Sync/Inspect/Disconnect.
  - No retention/scan-period control.
  - No widget reorder/hide (the launcher owns widget placement; the in-app analog would be
    Analytics card order).
  - No shared-element transitions.

- **Can we borrow the whole thing?**
  Partially. Menu structure and card shapes are ideas (pckt GPL Dart, Cashiro AGPL). Never copy
  Cashiro code. Shared-element transitions use the generic Compose API.

- **Implementation approach:**
  1. `CaptureSourceCard` in the Capture settings group: source icon/name ("Payment
     notifications"), listener status, stat pills (parsed / merged / discarded) from F15's
     retained rows or DataStore counters, actions Connect (open system listener settings),
     Recheck access ("Sync now" has no meaning for a live listener), Inspect (open capture log),
     Disconnect (turn the toggle off).
  2. Retention dialog: "Keep capture history for 7 / 30 / 90 days", persisted as
     `captureRetentionDaysStoreKey` in `SettingsRepository`, consumed by
     `PendingCapturesViewModel` cleanup and processed-log pruning.
  3. Widget reorder/hide: not applicable to launcher widgets. If F16 itemizes Analytics cards,
     add a DataStore-backed order/hidden set and a reorder sheet; otherwise DEFER this sub-item.
  4. Shared-element transitions: the sheet host is a set of independent `ModalBottomSheetLayout`s
     with no `AnimatedContent` scope, so a true shared element would require wrapping the app in
     `SharedTransitionLayout` and restructuring sheet switching. DEFER; use `animateContentSize`
     / `AnimatedContent` inside the capture card → log sheet instead.

- **File-level changes:**

  | Path | Modify/New | What changes |
  |---|---|---|
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/CaptureSourceCard.kt` | New | Source card with stats and actions |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/Settings.kt` | Modify | Host the card + retention row |
  | `app/src/main/java/com/danilkinkin/buckwheat/di/SettingsRepository.kt` | Modify | `captureRetentionDaysStoreKey` + accessors |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt` | Modify | Retention-driven cleanup |
  | `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt` | Modify | Counters if not derived from F15 statuses |
  | `app/src/main/java/com/danilkinkin/buckwheat/settings/NotificationAutoCaptureSetting.kt` | Modify | Link to the source card/log |
  | `app/src/main/java/com/danilkinkin/buckwheat/home/BottomSheets.kt` | Modify | Register the log/retention sheet if separate |
  | `app/src/main/res/values/strings.xml` | Modify | Source card, stats, retention labels |
  | `app/src/test/java/com/danilkinkin/buckwheat/settings/CaptureStatsTest.kt` | New | Pure stat formatting/aggregation |
  | `app/src/test/java/com/danilkinkin/buckwheat/settings/CompactLayoutTest.kt` | Modify | If settings rows change |

- **Data model/migration:**
  One DataStore int key for retention (no Room change). If capture counters are persisted
  instead of derived from F15, add a small serialized string key (per package: parsed/merged/
  discarded) in DataStore.

- **UI changes.**
  Capture source card with stat pills and actions, retention selector, optional Analytics card
  reorder (deferred), no shared-element work for now.

- **Tests.**
  Pure stat aggregation/formatting test. Settings layout tests extended. DataStore accessors are
  covered indirectly by existing settings tests.

- **Effort:** M (1–3 days) · risk: low–medium.
  Main risks: parse stats depend on F15; "Connect/Disconnect" wording vs. the real system permission;
  reorder scope creep; shared transitions blocked by the sheet architecture.

- **Dependencies/blockers.**
  Depends on F15 for statuses/stats. Widget reorder and shared-element transitions are deferred
  pending a product decision and a sheet-host refactor.

---

## Cross-feature notes

- **Shared DB migration:** F13 (category provenance) and F15 (capture review columns) both bump
  Room v25. If both land together, write one 25 → 26 migration in `di/DatabaseModule.kt`.
- **Shared amount limits:** F13 introduces `util/AmountLimits.kt`; F14 reuses it.
- **Stats dependency:** F17's source-card stats come from F15's retained capture rows.
- **No builds/tests were run** in this analysis (read-only task); all "tests" sections describe
  what must be written or extended.
- **License discipline:** pckt GPL-3.0 Dart → reimplement Kotlin with attribution; Cashiro
  AGPL-3.0 → ideas only, never code or assets.
