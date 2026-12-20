# Buckwheat - One-Month Code Review

**Window:** last month of commits - 2026-12-06 (`788c3cca`, first) through 2026-12-20 (`e4407105`, HEAD), plus the uncommitted working tree on top of HEAD.
**Repo:** `D:\Just-try\buckwheat` (branch `master`). All paths below are relative to the repo root.
**Date of review:** 2026-12-20.
**Nature:** static, read-only review. Per the owner's instruction, **no code was compiled, no tests were run and no emulator was started** - the machine is shared and must not take extra load.

## 0. How this review was produced (and how far to trust it)

- Eight read-only review agents each covered one area: rules and categorization, capture and parser, backup and security, data/DB and recurring, settings/accounts wiring, analytics and UI, AI/chat/OCR/import, build/CI/infrastructure.
- Each agent read the full files in its area (not only diffs), cross-checked DAOs, migrations, call sites and tests, and reasoned from the code.
- I personally re-verified five high-impact claims inline before writing them down (marked `[verified inline]`): the rule-edit `copy()` bug, the recurring charging loop, the backup receipt-path traversal, the app-lock smart-timeout bypass, and the timestamp-free capture dedup key.
- Everything is **static reasoning**. Nothing here proves a runtime failure. Claims that depend on runtime behavior (races, platform nuances, native crashes) are marked `[runtime check]`. Treat them as strong suspicions, not measured facts.
- The working tree was being edited by another session while the review ran (the DB version even moved from 30 to 31 mid-review). Findings are identified by file and code, not by line number - line numbers are a snapshot and may drift.

**Confidence tags**

| Tag | Meaning |
|---|---|
| `[verified inline]` | I re-read the code myself and confirmed the mechanism. |
| `[static]` | Confirmed by reading code only; no execution. |
| `[runtime check]` | Depends on device/CI behavior; needs a run to confirm. |

**Severity legend**

- **P1** - wrong money, lost data, security/privacy bypass, crash in a core flow. Fix before shipping.
- **P2** - wrong behavior, wrong UI state, data-quality drift, broken tooling. Fix soon.
- **P3** - minor inconsistency or latent issue.

**Totals:** 112 reported entries; after merging cross-area duplicates and the recurring-payment family, about **105 distinct findings - 14 P1, ~89 P2, 2 P3**.

## 1. Executive summary

The month is large and mostly healthy: the commit log shows a coherent product push (local AI agent, notification capture, multi-account, statement import, recurring suggestions, encrypted backups, rules engine, UI refresh). The verified-working lists in each section are long, and several risky areas (AI grounding, parser security, capture privacy) are genuinely well built.

The P1s cluster in five themes:

1. **Recurring payments are charged on day-of-month, not on their stored cadence** - weekly/yearly templates charge monthly. Found independently by three reviewers. (`DA-01`)
2. **Two code paths bypass the budget/rule pipeline** - chat-confirmed spends and goal allocations write rows without updating counters, and rule edits silently no-op because `copy()` drops body-property ids. (`AI-01`, `RU-01`, `RU-16`)
3. **Unchecked input becomes trusted state** - a restored backup can point `receiptImagePath` anywhere in app-private storage (deleted on cleanup), and restored preference types can poison DataStore. The app lock can also be cleared by the smart timeout when returning from the lock screen. (`BK-01`, `BK-02`, `BK-03`)
4. **Capture can silently lose or misbook money** - the timestamp-free dedup key plus a unique index drops genuine repeat payments; foreign-currency notifications are booked at face value in the base currency; European number formats are misparsed. (`CA-01`, `CA-02`, `CA-03`)
5. **New CI/e2e automation cannot run as committed** - `./gradlew` without exec bit, a Windows path separator under Linux `pwsh`, and an adb driver that rejects a parameter the runner passes. The OpenCode fix workflow also installs an unverified CLI package. (`CI-01`..`CI-04`)

Top risks at a glance:

| ID | Area | One-line |
|---|---|---|
| DA-01 | Recurring | Cadence stored and displayed but ignored when charging; `nextPaymentDate` never advances. |
| AI-01 | Chat | Confirmed chat draft inserts directly into the DAO, skipping counters/rules; undo hard-deletes. |
| RU-01 | Rules | Editing a rule updates zero rows (id reset by `copy()`) and still reports success. |
| RU-02 | Rules | Background category assignment can overwrite a category the user just locked (AI round-trip race). |
| BK-01 | Backup | Restored `receiptImagePath` is unvalidated and later used in `File(filesDir, path).delete()`. |
| BK-02 | App lock | Smart timeout unlocks the app when returning from the lock screen within the timeout window. |
| CA-01 | Capture | `dedup_key` has no time component but a unique index; a second identical payment is silently dropped. |
| CA-02 | Capture | Foreign-currency captures are confirmed at face value in the budget currency. |
| CA-03 | Capture | `€1.234,56` parses as 1.234; `€12,50` as 1250; `Rs 1 234.00` as 1. |
| AI-02 | Bill scan | No error boundary around OCR/LLM scan; engine failures crash the process instead of showing the error stage. |
| CI-01 | CI/e2e | `e2e.yml` calls `./gradlew` on Linux without chmod; the flow runner passes `-SessionId` to a driver that rejects it. |

## 2. Systemic patterns

These are the root causes behind many individual findings. Fixing a pattern is worth more than fixing one symptom.

### X-1. `copy()` on entities with body-property ids

Kotlin `data class copy()` only copies constructor properties. Entities that declare `var id`/`var uid` in the class body silently lose it on `copy()`. The codebase already documents the trap in `rules/RuleModels.kt:102` and works around it in `backup/BackupMerge.kt:331`, but new call sites keep reintroducing it: `RU-01` (rule edit), `RU-04` (category rename), `RU-03` (edit path audit), and `RU-09` (undo signature). **Action:** make ids constructor properties or audit every `.copy(` on Room entities.

### X-2. The recurring-payment model is split-brain

Cadence is stored, displayed and priced in the UI, but the charging loop, the alert receiver, the insights and safe-to-spend each re-derive "due" differently - most from `dayOfMonth` only. `RecurringDao.getDueOnOrBefore`/`recordPayment` (the cadence-aware pipeline) exist but have **zero call sites**. `nextPaymentDate` is written only when a template is created or edited, never after a charge. See `DA-01` (with `ST-01`, `ST-02`, `ST-11`, `UI-03`, `UI-09` as satellites).

### X-3. Budget counters have one legitimate writer, many unofficial ones

`spent` / `spentFromDailyBudget` / `dailyBudget` are maintained only inside `SpendsRepository.addSpentInternal` and `removeSpent`. Chat confirmation (`AI-01`), goal allocation (`RU-16`) and batch undo (`DA-03`, `DA-04`) write rows or counters around that path, so counters drift until the next process start (`reconcileCounters`). **Action:** make the counter update part of the same transaction as every row write, or forbid direct DAO writes from ViewModels.

### X-4. Money stored as TEXT and compared as TEXT

`BigDecimal` is persisted with `toPlainString()` and queried with `amount = :amount`. `'100.0'` and `'100.00'` are different strings in SQLite, so dedup and window queries miss. See `CA-04` (and the same root in `CA-01`). **Action:** normalize scale at the boundary or store minor units as INTEGER.

### X-5. Restored backup data is treated as trusted

Files, preference values and ids from a backup are inserted without re-validation beyond basic schema checks: `receiptImagePath` becomes a filesystem path (`BK-01`), preference key types poison DataStore (`BK-03`), duplicate uids collide across tables (`BK-10`), and device-local tables survive REPLACE (`BK-13`). Treat a backup as adversarial input.

### X-6. Lock/lifecycle state lives in memory, not in persisted state

App lock (`BK-02`), category lock during async assignment (`RU-02`), pending-capture confirmation (`CA-09`) and recurring confirm on rotation (`ST-11`) all decide based on state that can change - or disappear - between the check and the write. Persist the decision or make the write conditional in SQL.

### X-7. Heavy work on the main thread

Account-balance computation over all history (`DA-07`), receipt staging/decoding/compressing (`AI-08`) and preview decodes run on Main. On the documented low-end target this is jank/ANR territory.

### X-8. Windows-first scripts, Linux CI

The e2e framework was written and tested on this Windows machine, then wired into an Ubuntu runner: path separators, parameter contracts and chmod all break (`CI-01`..`CI-03`). PowerShell parameter binding is strict, so untested call sites fail immediately.

### X-9. Rule semantics are ambiguous, not just buggy

`priority` is labelled "lower runs first" but the engine is last-writer-wins, so a low number is weak for actions yet strong for BLOCK (`RU-13`). Blank condition values match everything (`RU-10`). `CONTAINS` is a raw substring in templates but word-bounded in the keyword path (`RU-11`). Decide the contract before fixing individual sites.

### X-10. Stale docs and comments mislead the next agent

`README.md` still says platform 36 while the build needs 37.2 (`CI-11`); `SMART_BILL_BREAKDOWN_PLAN.md` targets Room v24 while the DB is at 31 (`CI-12`); Kotlin-2.2 comments remain under Kotlin 2.5 (`CI-16`); the e2e README says no CI workflow exists while `e2e.yml` does (`CI-09`). Stale text is how wrong assumptions propagate.

## 3. Rules engine and categorization

**Scope:** `rules/**`, `data/categories/MerchantRuleResolver.kt`, `CategoryAssigner.kt`, `MerchantCategoryMemory.kt`, `SpendCategorizer.kt`, the rule DAOs/entities, `settings/RulesManagementSheet.kt` + `RulesManagementViewModel.kt`, rule/category tests, rule application points in `di/SpendsRepository.kt`, migrations 27→28→29.

### 3.0 Working (verified by reading the code)

- `RuleEngine.evaluate` is pure and deterministic: active rules only, ordered `priority ASC, id ASC`; conditions are ANDed; actions run in declaration order; `BLOCK` is terminal for the rule and all later rules and is still audited; a zero-condition rule never matches. The engine uses no regex, so no ReDoS surface exists there.
- Keyword matching quotes with `Pattern.quote` before compiling - user keywords cannot inject regex. The `ConcurrentHashMap` pattern cache is safe for concurrent use.
- `MerchantRuleResolver.resolve` implements documented precedence: merchant rule (locked before unlocked, USER > AI > AUTO > IMPORT) → ordered keyword groups → seed keyword groups; blank/short merchants and blank categories are refused.
- `keywordGroups` dedupes keywords, drops exclude-only groups; `MerchantRuleResolverTest` asserts real behavior (precedence, exclusion veto, word boundaries, seed rename, backfill).
- `RuleEngineTest` asserts real semantics: operator matrix, ordering, last-writer-wins, tag dedupe, BLOCK audit, inactive rules, empty conditions, malformed JSON.
- `CategoryAssigner` is only driven by `CategoryAssignmentScheduler` (single-flight `AtomicBoolean` + dirty flag), so two passes never overlap.
- `Migration27to28`/`Migration28to29` DDL matches entity columns, defaults and index names; `DatabaseMigrationTest` exercises the new tables (but see `DA-05` for missing schema JSONs).

### 3.1 Issues

#### RU-01 [P1] Editing an existing rule silently discards every change
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/RulesManagementViewModel.kt:64-74`, `data/entities/TransactionRule.kt:53`, `data/dao/RuleDao.kt:35-36`
- **What:** `saveRule` builds `existing.copy(...)` and passes it to `ruleDao.update(...)`.
- **Why it's wrong:** `TransactionRule.id` is a body property (`@PrimaryKey(autoGenerate = true) var id: Long = 0`), and `copy()` resets body properties to their initializer. The copy has `id = 0`, so Room runs `UPDATE rules ... WHERE id = 0`, affecting zero rows. `RuleDao.update` returns `Unit`, so nothing fails and the UI still shows "Rule saved".
- **Evidence:** the codebase already documents the trap - `rules/RuleModels.kt:102` ("uid is a body property, so copy() resets it") - and works around it in `backup/BackupMerge.kt:331` (`rule.copy().also { it.id = ruleAllocator.allocate() }`).
- **Fix:** `ruleDao.update(existing.copy(...).also { it.id = existing.id })`; better, make `id` a constructor property and have `update` return `Int` so 0 rows can be reported.
- **Confidence:** `[verified inline]`

#### RU-02 [P1] Background assignment can overwrite a category the user locked while the AI call was in flight
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/categories/CategoryAssigner.kt:84,96-98,122-124,132-134`, `data/dao/TransactionDao.kt:142-143`, `data/dao/BudgetPeriodDao.kt:66-67`
- **What:** the pass snapshots rows with `!it.categoryLocked`, then writes with `updateCategory(uid, ...)`, which has no lock guard. The AI pass writes only after `categorizeSpendsWithAi` returns (a network round-trip).
- **Why it's wrong:** the "locked rows are never touched" guarantee holds only at read time. If the user sets a category while the AI call is in flight, the AI result overwrites the value but leaves `category_locked = 1` - the UI then shows the AI value as the user's locked choice.
- **Evidence:** the backfill queries do guard (`AND category_locked = 0`, `TransactionDao.kt:154`), which shows the intended pattern.
- **Fix:** add `AND category_locked = 0` to assignment updates (or a guarded query) and check affected rows; re-read after the AI call.
- **Confidence:** `[static]`

#### RU-03 [P2] Rule audit is never recorded for the edit path (no undo)
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:1052-1069`, `keyboard/Keyboard.kt:905-916,149-160`, `rules/RuleModels.kt:103-110`, `data/entities/Transaction.kt:74-75`
- **What:** `editSpent` records applications only `if (transaction.uid != 0)`, but `transaction.uid` is always 0 there.
- **Why it's wrong:** callers build `edited.copy(...)`; `uid` is a body property, so `copy()` resets it. `editSpentInternal` assigns the new uid only to its own parameter copy. Result: `RuleApplication` rows are skipped for every rule-driven edit, and `newTransaction.uid = transaction.uid` writes 0 back to the caller.
- **Fix:** return the inserted uid from `editSpentInternal` and pass it to `recordRuleApplications` and to the caller.
- **Confidence:** `[static]`

#### RU-04 [P2] Category rename reports automation rules updated but never persists them
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:1642-1652`
- **What:** `renameAutomationCategory` calls `db.ruleDao().update(rule.copy(actionsJson = ..., updatedAt = ...))` and increments `updated`.
- **Why it's wrong:** the same `copy()`-drops-`id` bug (`RU-01`). The UPDATE hits id 0, nothing changes, yet the rename dialog claims N rules were migrated. `SET_CATEGORY` actions keep pointing at the deleted category name.
- **Fix:** `.also { it.id = rule.id }` before `update`, and count only when rows > 0.
- **Confidence:** `[static]` (same mechanism as RU-01, verified inline)

#### RU-05 [P2] `REMOVE_TAG` rewrites the comment even when the tag is absent
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/rules/RuleModels.kt:296-302`, `rules/RuleEngine.kt:66-72`
- **What:** `removeTag` always splits and rejoins the comment; only the token filter differs.
- **Why it's wrong:** when no tag matches, the rejoined string still collapses repeated whitespace/tabs/newlines. The engine compares against the original, records a bogus `comment` change and persists the reformatted text. `appendTag` has the early return that `removeTag` lacks.
- **Fix:** return `comment` unchanged when no token matched (case-insensitively).
- **Confidence:** `[static]`

#### RU-06 [P2] Word-boundary keyword matching fails for non-ASCII and punctuation-edged keywords
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/categories/SpendCategorizer.kt:32-41`
- **What:** `Pattern.compile("\\b(" + quote(keyword) + ")\\b", CASE_INSENSITIVE)`.
- **Why it's wrong:** Java `\b`/`\w` are ASCII-only unless `UNICODE_CHARACTER_CLASS` is set, and `CASE_INSENSITIVE` without `UNICODE_CASE` folds only ASCII. A Cyrillic keyword ("кафе") can never match because "к" is not a word character in the default class. Keywords starting/ending with non-word chars ("#42", "c++", "24/7") also never match because the required boundary does not exist.
- **Evidence:** the app ships a Russian UI and `normalizeMerchant` deliberately supports `\p{L}`, so non-ASCII input is expected elsewhere.
- **Fix:** `Pattern.UNICODE_CASE or Pattern.UNICODE_CHARACTER_CLASS`, or explicit lookarounds `(?<![\p{L}\p{N}])...`/`(?![\p{L}\p{N}])` (which also fixes punctuation-edged keywords).
- **Confidence:** `[static]`

#### RU-07 [P2] Cross-category keyword precedence is not user-controllable
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/categories/MerchantRuleResolver.kt:79-99`, `SpendCategorizer.kt:45-54`, `settings/CategoriesManagementViewModel.kt:167,189-201`
- **What:** a group's rank is `rows.minOf { position }` (include *and* exclude rows); `matchOrderedKeywords` sorts by `(position, category name)`.
- **Why it's wrong:** positions are per-category (every category starts at 0; `moveKeyword` reindexes only within one category), so groups from different categories almost always tie and fall back to alphabetical category name. A user cannot make "TRAVEL before FOOD", and adding an EXCLUDE at position 0 can promote a category above its INCLUDE order.
- **Fix:** rank from INCLUDE rows only and give groups one global order (category-level position or DAO id order).
- **Confidence:** `[static]`

#### RU-08 [P2] Merchant backfill rewrites INCOME/TRANSFER rows, not just spends
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/dao/TransactionDao.kt:151-155`, `di/SpendsRepository.kt:1226-1249`, `data/dao/BudgetPeriodDao.kt:72-76`
- **What:** `getUnlockedForBackfill` has no type filter; `backfillMerchant` filters only on normalized comment and differing category.
- **Why it's wrong:** categorizing a spend from merchant X also rewrites every unlocked INCOME/TRANSFER row whose comment normalizes to X (refunds, salary), moving money rows into a spend category. Archived rows have the same problem.
- **Fix:** filter `type = 'SPENT'` (SQL or in `backfillMerchant`) for both tables; consider excluding budget markers.
- **Confidence:** `[static]`

#### RU-09 [P2] Undo signature ignores category/account/lock, so undo can revert a later user choice
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/rules/RuleModels.kt:96-99`, `settings/RulesManagementViewModel.kt:132-155`
- **What:** `signature()` is `type|value|date|merchant`.
- **Why it's wrong:** after a rule set a category, the user can change it (which locks the row); the signature still matches, so undo restores the rule's `before` category over the explicit choice and leaves `categoryLocked = true` pinned to the reverted value. Account changes are invisible too.
- **Fix:** include category/account in the signature, refuse undo when the row is locked, and record/restore the lock flag.
- **Confidence:** `[static]`

#### RU-10 [P2] Blank condition values match everything; blank `SET_CATEGORY` clears categories
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/rules/RuleModels.kt:250-255`, `rules/RuleEngine.kt:24-28,50-55`, `settings/RulesManagementSheet.kt:451-485,490,548-554`
- **What:** `CONTAINS`/`STARTS_WITH`/`ENDS_WITH` with `value = ""` return true (`String.contains("")` is true); `SET_CATEGORY` with a blank value writes `null`.
- **Why it's wrong:** the engine explicitly refuses an empty condition list to avoid automating every transaction, but a single `COMMENT CONTAINS ""` does exactly that. The editor defaults to `COMMENT CONTAINS ""` and `SET_CATEGORY ""` with Save enabled - a two-tap rule can wipe every category.
- **Fix:** treat blank expected values as non-matching for text operators; reject/disable blank `SET_CATEGORY` (or add an explicit "clear category" action).
- **Confidence:** `[static]`

#### RU-11 [P2] Templates use substring `CONTAINS` on short keywords and over-match
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/rules/RuleTemplates.kt:74-91`, `rules/RuleModels.kt:252`
- **What:** rent/fuel/emi/atm templates use `COMMENT CONTAINS "<word>"`.
- **Why it's wrong:** `CONTAINS` is a raw substring test: "emi" matches "premium", "terminal", "chemical"; "atm" matches "atmosphere"; "rent" matches "parent"/"current". Templates are inactive by default, but one enable step turns them loose.
- **Fix:** add a word-boundary operator, normalize to `MERCHANT EQUALS`, or use longer phrases.
- **Confidence:** `[static]`

#### RU-12 [P2] A blocked edit records non-blocked rule rows with a uid, offering undo for changes never applied
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:1054-1057`, `rules/RuleEngine.kt:95-100`, `settings/RulesManagementSheet.kt:380-387`
- **What:** on BLOCK, `recordRuleApplications(evaluation, oldTransaction.uid)` writes one row per matched rule; only the blocking rule gets `blocked = true`.
- **Why it's wrong:** earlier rules get `blocked = false` + non-null `transactionUid`, so the audit shows an undo button although the save was refused and their changes discarded. Undo then restores `before` values computed against a state that never existed.
- **Fix:** mark every draft of a blocked evaluation as blocked, or record the audit with `transactionUid = null` when blocked.
- **Confidence:** `[static]`

#### RU-13 [P2] Priority semantics are inverted relative to the label: the highest priority number wins
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/rules/RuleEngine.kt:36-38,40-101`, `test/.../RuleEngineTest.kt:139-159`, `settings/RulesManagementSheet.kt:317,1129`
- **What:** rules run `priority ASC` and later rules overwrite earlier fields (last writer wins).
- **Why it's wrong:** the UI says "Priority (lower runs first)", and users read a low number as "stronger". In practice a low-number rule is overridden by every later rule, while a low-number BLOCK stops everything. Two opposite meanings coexist: a catch-all at 1000 always beats a specific rule at 10. The test comment "the higher-priority rule ran last" shows the ambiguity.
- **Fix:** decide the contract (lowest wins via first-match, or highest wins), then align label, engine and tests. Product decision needed.
- **Confidence:** `[static]`

#### RU-14 [P2] `seed_name` preservation is dormant: nothing sets it when creating a category
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoriesManagementViewModel.kt:79-87`, `data/categories/MerchantRuleResolver.kt:101-106`, `data/categories/CategoryAssigner.kt:51-61`, `backup/BackupData.kt:446-452`
- **What:** rename-preserves-seed-keywords depends on `saved_categories.seed_name`, but `addCategory` inserts `SavedCategory(name, emoji)` with the default `""`.
- **Why it's wrong:** a user-created category can never inherit a seed keyword list, so the documented "rename never loses classification" only happens after a backup restore. Extra edge: `it.name !in seededNames` is case-sensitive while `SpendCategory.fromStored` is not, so a lowercase stored seed duplicates the group.
- **Fix:** set `seedName` when a category is derived from a built-in; compare seed names case-insensitively.
- **Confidence:** `[static]`

#### RU-15 [P2] `DAY_OF_WEEK` accepts names for `EQUALS`/`IN` but numbers only for comparisons
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/rules/RuleModels.kt:79-94,122-130`, `test/.../RuleEngineTest.kt:96-107`
- **What:** `stringValue` is "MONDAY"... while `numericValue` is 1..7; `EQUALS` uses the string form, `LESS_THAN` etc. the numeric form.
- **Why it's wrong:** `EQUALS "1"` never matches while `GREATER_OR_EQUAL "1"` always does. The test `dayOfWeekMatchesNameOrNumber` only exercises name-EQUALS and number-comparison - the inconsistency is untested and the name overstates coverage.
- **Fix:** for `EQUALS`/`IN` fall back to numeric comparison when the operand parses as a number (as `equalsValue` does for amounts), and add tests.
- **Confidence:** `[static]`

#### RU-16 [P2] Goal allocation ignores a BLOCK result, leaving budgets/goals updated without a spend row
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/GoalsViewModel.kt:95-117`, `di/SpendsRepository.kt:414-424,727-738`, `agent/settings/ChatViewModel.kt:516`
- **What:** `allocateLocked` updates the goal and then calls `spendsRepository.addSpent(...)` without checking `RuleApplyResult.blocked`; same in `allocateLeftoverToNearestGoal` and `ChatViewModel.undoDelete`.
- **Why it's wrong:** a BLOCK rule refuses the insert but the goal amount is already persisted - budget and goal drift with no feedback. The audit row for a block has `transactionUid = null`, so nothing is visible in history either.
- **Fix:** check `blocked` before mutating (or roll back) and surface `rules_blocked_message`.
- **Confidence:** `[static]`

### 3.2 Test-quality notes

- `RuleEngineTest` and `MerchantRuleResolverTest` are genuine behavior tests; `SpendCategorizerTest` covers group order, exclusion and word boundaries.
- Gaps that would have caught the bugs above: no test for `saveRule` edit (id loss), no DAO/backup test for rule `update`, no `REMOVE_TAG` with an absent tag, no blank-value `CONTAINS`, no non-ASCII keyword case, no multi-type merchant backfill, no undo-after-user-lock case.
- `dayOfWeekMatchesNameOrNumber` (`RuleEngineTest.kt:96`) only tests a name for `EQUALS` and a number for a comparison - rename or extend it.
- `templatesDecodeAndRoundTrip` only checks JSON round-trip, not matching semantics.

## 4. Capture and parser

**Scope:** `capture/**`, `parser/src/main/**` (notification parser, statement parser, dedup, corpus), `PendingCapture*` entities/DAOs, `Capture*` policies, related tests.

### 4.0 Working (verified by reading the code)

- Central toggle defaults OFF and is checked before any notification text is read (`SettingsRepository.isNotificationAutoCaptureEnabled()`, listener gate `MoneyNotificationListenerService.kt:45-47`, ingestor re-check `CaptureIngestor.kt:81`).
- Source allowlist is applied in the listener before text extraction; the manifest requests no SMS permissions.
- Raw notification text is never persisted or logged: `PendingCapture` stores parsed fields only, `CaptureRejection` stores package/reason/time/key only, and there are no `Log` calls in `capture/**` or `parser/src/main`.
- Sensitive/failed/request/future/mandate/statement/promo rejections run before amount selection; grouped 4×4 card numbers are rejected.
- Balance amounts are filtered from amount candidacy, including balance-before/after/sandwich cases (tested).
- OTP/secret rejections leave no rejection row.
- Fingerprint = truncated HMAC-SHA256 with a per-install 32-byte `SecureRandom` salt; salt decode validates length and hex.
- Capture notification is `VISIBILITY_SECRET` with an immutable `PendingIntent`.
- Reference/semantic dedup queries only consider open rows for the reference path; terminal statuses are consistent.
- Statement closing balance is additive: table balance column, footer rows without dates, text-line closing markers, opening balance excluded (`StatementClosingBalanceTest`).

### 4.1 Issues

#### CA-01 [P1] Timestamp-free dedup key permanently blocks genuine repeated payments
- **Where:** `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/dedup/CaptureFingerprint.kt:37-54`, `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt:183-191`, `app/src/main/java/com/danilkinkin/buckwheat/data/dao/PendingCaptureDao.kt:23-24`
- **What:** `dedup_key` has no time component, is unique in the entity, and is inserted with `OnConflictStrategy.IGNORE`.
- **Why it's wrong:** the ±2 min semantic window is checked before insert, but it cannot override the unique index. Two genuinely identical payments 5 minutes apart (two identical coffees) produce the same key: `insert` returns -1, the existing row is open, and `ingest` returns false. The second payment is silently lost. The key's own KDoc says the caller pairs it with a time window so identical payments are not collapsed, and `CaptureIngestorTest.sameAlertAfterWindowStored` expects a second row at +5 min - statically both ingests build the same key, so either the test fails or the mechanism differs from the code as read.
- **Evidence:** `append(packageName)|append(amount.toPlainString())|append(type.name)|...|append(bodyFingerprint)` with no time; `if (insertedId == -1L) { ... return false }`.
- **Fix:** include a coarse time bucket in the key, or on conflict compare `existing.detectedAt` with the incoming time and insert a fresh row when outside the window; alternatively drop the unique index and rely on window + tombstone lookup.
- **Confidence:** `[verified inline: timestamp-free key and IGNORE insert]` `[static: uniqueness]` `[runtime check: the +5 min test]`

#### CA-02 [P1] Foreign-currency captures are confirmed at face value in the base currency
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesSheet.kt:68,415,463`, `capture/PendingCapturesViewModel.kt:97-104`
- **What:** the parser records `currencyCode` and the ingestor stores it, but the review UI formats with the global budget currency, and confirm creates a `Transaction` with no currency information.
- **Why it's wrong:** a "$12.50" notification is displayed as a bare `12.50` (pending row) or "₹12.50" (merge/resolved rows) and booked as 12.50 in the user's INR account. `Transaction` has no currency field; only `Account` does. `ParserCorpus.kt:167` claims conversion happens in `:app`, but no conversion exists, and `BudgetCurrency.kt:9-11` states amounts are never converted automatically.
- **Evidence:** `currencyCode = parsed.currencyCode` is only read by dedup (`CaptureIngestor.kt:176,232-248`); `value = amount` in the created transaction.
- **Fix:** display `capture.currencyCode`, and either convert with an explicit rate, require an account in that currency, or block confirmation when the parsed currency differs from the selected account's.
- **Confidence:** `[static]`

#### CA-03 [P1] Locale number formats are misparsed (decimal comma, space grouping)
- **Where:** `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt:131-136,288`
- **What:** `amountBody` only understands `.` as a decimal separator, and `pickAmount` strips every comma as a thousands separator.
- **Why it's wrong:** for supported `€`/`£` symbols: `€1.234,56 debited` → 1.234 (1000× low), `€12,50` → 1250 (100× high), `Rs 1 234.00` → 1. The app supports multiple currencies, so these are real inputs.
- **Evidence:** `""" [0-9][0-9,]*(?:\.[0-9]{1,2})?"""` and `m.groupValues[3].replace(",", "")`.
- **Fix:** detect the decimal separator (last separator followed by 1-2 digits), treat other separators/spaces as grouping, reject ambiguous forms instead of guessing.
- **Confidence:** `[static]`

#### CA-04 [P2] Amount equality is string equality, so differently-scaled amounts break dedup
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/dao/PendingCaptureDao.kt:26-40,71-84`, `di/RoomConverters.kt:16`, `CaptureFingerprint.kt:46`
- **What:** `pending_captures.amount` is TEXT (`BigDecimal.toPlainString()`), compared with `amount = :amount`.
- **Why it's wrong:** `'1000'` ≠ `'1000.00'` in SQLite text comparison. A reposted payment with different decimal formatting misses both `findRecentByReference` and `countRecentSameAmountMerchant`, and `stableDedupKey` also differs - a duplicate pending row is inserted and can be confirmed twice.
- **Fix:** canonicalize scale (e.g. `setScale(2, HALF_EVEN)`) at parse/ingest before keys, storage and queries; or store minor units as INTEGER.
- **Confidence:** `[static]`

#### CA-05 [P2] Account hint can be a year or amount, not a masked last-4
- **Where:** `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt:354-369`
- **What:** after any `account`/`ending` keyword, the first standalone 4-digit group in a 40-char window is taken as the account hint.
- **Why it's wrong:** `"Rs.500 debited from your account on 12.01.2026"` yields hint "2026". In multi-account mode this can preselect a wrong account, and `CaptureIngestor.resolveDuplicate` passes it as `accountLast4`, so a real transaction on another account gets the -0.5 mismatch penalty and may never be flagged.
- **Fix:** require digits close to the keyword and not part of a date/number; prefer explicit forms (`xx`, `****`, `ending`, `last 4`).
- **Confidence:** `[static]`

#### CA-06 [P2] Full account/card digit runs can be persisted as merchant or reference
- **Where:** `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt:379-388,448`
- **What:** merchant patterns capture arbitrary alphanumeric runs; the bare 12-digit reference fallback accepts any 12-digit run when the text mentions "upi".
- **Why it's wrong:** `"Rs.500 credited from 123456789012 HDFC BANK"` stores `123456789012 HDFC BANK` as `merchant`; `"Rs.500 debited via UPI. A/c 123456789012"` stores the account number as `reference`. The parser contract says only masked last-4 hints are kept, never full account numbers.
- **Fix:** reject/trim merchant values containing 6+ consecutive digits unless masked; require a reference label (ref/rrn/utr/txn id) for the 12-digit fallback.
- **Confidence:** `[static]`

#### CA-07 [P2] Retention prunes tombstones by capture time, not resolution time
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/dao/PendingCaptureDao.kt:161-167`, `capture/CaptureRetention.kt:24-33`
- **What:** terminal rows are deleted when `detected_at < cutoff`, though retention is documented as applying to resolved captures.
- **Why it's wrong:** a capture detected 40 days ago but confirmed today is deleted on the next prune, removing the tombstone that prevents a re-post from resurfacing, and losing capture-log provenance. A row resolved while the sheet is open can vanish on the next ViewModel creation.
- **Fix:** prune on `COALESCE(resolved_at, detected_at)` (and index it), or on `resolved_at` only.
- **Confidence:** `[static]`

#### CA-08 [P2] Concurrent ingests race between dedup lookup and insert
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/capture/MoneyNotificationListenerService.kt:36-80`, `capture/CaptureIngestor.kt:143-183`
- **What:** every notification launches an unbounded coroutine on `Dispatchers.IO`; dedup lookups and insert are not serialized or transactional.
- **Why it's wrong:** two notifications for the same payment can both see "no existing row" before either inserts, producing duplicate pending captures that the user may confirm twice. Same for the insert-conflict/findByDedupKey sequence.
- **Fix:** serialize ingest with a `Mutex`, or wrap dedup checks + insert in a Room `@Transaction`.
- **Confidence:** `[static]`

#### CA-09 [P2] Confirm/discard race and non-atomic resolution can double-book or lose a capture
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/capture/PendingCapturesViewModel.kt:82-139`, `data/dao/PendingCaptureDao.kt:105-118`
- **What:** confirm inserts the transaction, then marks the capture CONFIRMED; `markConfirmed` has no status predicate; `discard()` can run concurrently; `confirmingIds` is an in-memory per-ViewModel guard.
- **Why it's wrong:** discard-then-confirm leaves a created transaction with the capture marked CONFIRMED (or a DISMISSED capture with an orphan transaction). Process death between insert and mark allows a second confirm → duplicate transaction. Two sheet instances have separate guards.
- **Fix:** atomically claim the row first (`UPDATE ... SET status='CONFIRMING' WHERE id=:id AND status IN (...)`, require 1 row), then insert, then finalize; restore on failure.
- **Confidence:** `[static]`

#### CA-10 [P2] Synthetic budget-marker rows are offered as duplicate/merge candidates
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/capture/CaptureIngestor.kt:288-291`, `capture/CaptureReviewUi.kt:68-90`
- **What:** `getAllNowInRange` returns budget-marker INCOME rows; the matcher and merge panel treat them as normal transactions.
- **Why it's wrong:** a marker is INCOME with value = period budget, blank comment, dated at period start. An INCOME capture of the same amount within 5 minutes scores `0.15 + 0.45 - 0.1 = 0.5`, is flagged NEEDS_REVIEW, and the panel offers the synthetic row; merging writes the merchant into the marker and tombstones the capture. `getById` can also return soft-deleted linked rows.
- **Fix:** filter `!it.isBudgetMarker` and verify the linked row is not soft-deleted in candidate queries.
- **Confidence:** `[static]`

#### CA-11 [P2] Generic "never share" boilerplate rejects legitimate debit alerts
- **Where:** `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/MoneyNotificationParser.kt:42-45,172`
- **What:** any occurrence of `do not share`/`never share` rejects the notification as `OTP_OR_SECRET`.
- **Why it's wrong:** many bank debit alerts append "Never share your OTP/PIN with anyone". The real transaction is dropped, and because `OTP_OR_SECRET` suppresses rejection persistence, it leaves no trace in the capture log.
- **Fix:** require an actual OTP context (OTP/verification code near a digit code) instead of a generic disclaimer.
- **Confidence:** `[static]`

## 5. Backup, restore and security

**Scope:** `backup/**` (`BackupCrypto`, `BackupData`, `BackupFormat`, `BackupMerge`, `BackupSanitizer`, `BillImageStore` interaction), `di/BackupRepository.kt`, `AppLock*`, manifest and platform-backup XML, related tests.

### 5.0 Working (verified by reading the code)

- `BackupCrypto` uses AES-256-GCM with a fresh random 16-byte salt and 12-byte IV per encryption, PBKDF2-HMAC-SHA256, 128-bit tag; wrong password and tampering fail through the AEAD tag (`BackupCryptoTest`). No IV reuse path exists.
- Container parsing rejects newer `formatVersion`/`schemaVersion` before touching storage, verifies the checksum before decoding, still accepts legacy v1, and only treats post-format-2 tables as optional.
- Cross-table validation is substantially improved: duplicate/negative ids, transaction→account, archived→period, bill→parent (live+archived), bill item→bill, duplicate bill parent, duplicate tag/category names, duplicate merchant patterns.
- Tombstones are neither exported nor restored.
- Sensitive preferences are excluded from export and refused on restore: AI keys, provider URL, HF token, app-lock keys.
- DB restore runs in one Room transaction with deferred FKs; preferences are snapshotted and rolled back on caught failure.
- Platform backup: `allowBackup="false"` plus `backup_rules.xml`/`data_extraction_rules.xml` excluding database, both DataStores and shared prefs.
- Manifest components: no newly exported component without a system-only action/permission; FileProvider is `exported="false"`; the listener is protected by `BIND_NOTIFICATION_LISTENER_SERVICE`.
- App lock: PIN stored as salted PBKDF2 hash (never in backups); biometric unlock is bound to a user-auth Keystore key invalidated on enrollment change; lock state is recomputed on process start; `isInitialized` gates rendering (`AppLockViewModel.kt:57-98`, `MainActivity.kt:238-250`).

### 5.1 Issues

#### BK-01 [P1] Restored `receiptImagePath` is unvalidated and becomes a filesystem path
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupData.kt:624` (inserted at `di/BackupRepository.kt:242-243,291`), `billbreakdown/data/BillImageStore.kt:93-100`, `di/SpendsRepository.kt:1527-1529`
- **What:** `toBillDetail()` accepts any string for `receiptImagePath`; REPLACE/MERGE insert it verbatim.
- **Why it's wrong:** `BillImageStore.resolve/delete` do `File(context.filesDir, relativePath)` with no containment check, and `purgeDeletedTransactions` does `File(context.filesDir, path).delete()`. A crafted backup with `"receiptImagePath":"../databases/buckwheat.db"` (or `datastore/settings.preferences_pb`) deletes app-private data when the bill/parent is deleted, and the same path is opened as the "receipt".
- **Evidence:** `BillRepository.deleteBill` → `imageStore.delete`; no path check in `validateBackup`.
- **Fix:** validate on parse (`null` or `^bills/[A-Za-z0-9._-]+$`) and canonicalize in `BillImageStore`/purge (`file.canonicalFile.toPath().startsWith(filesDir.canonicalFile.toPath())`) before read/delete.
- **Confidence:** `[verified inline: no containment check]` `[static: unvalidated restore path]`

#### BK-02 [P1] Smart timeout clears the lock when returning from the lock screen
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/AppLockViewModel.kt:100-125`, `MainActivity.kt:152-164`
- **What:** `onStop` always arms the lock and stores `lastBackgroundTime`; `onStart` runs `checkSmartTimeout`, which sets `isLocked = false` whenever elapsed < timeout (default on, 30 s) - without knowing whether the app was unlocked when it left.
- **Why it's wrong:** locked screen → Home → reopen within 30 s → unlocked with no PIN/biometric. The same can happen after process death within the window (refresh locks, then onStart clears) and during an active lockout.
- **Evidence:** no "was locked" state is kept; the only condition is `smartEnabled && elapsed < timeout`.
- **Fix:** persist whether the session was locked at `onStop` and apply the smart timeout only when it was not; also skip while `lockoutUntilMillis > now`.
- **Confidence:** `[verified inline: both methods]`

#### BK-03 [P2] Restored preference types are trusted, poisoning DataStore into a crash loop
- **Where:** `di/BackupRepository.kt:493-508`, `Application.kt:55-60`, `ui/Appearance.kt:48-56`
- **What:** `applyBackupMap` builds `Preferences.Key` from the type recorded in the file; only four money-string keys are type-checked.
- **Why it's wrong:** DataStore keys are name-based and reads are unchecked casts. A file with `"roundValues":{"type":"Int","value":1}` makes startup read a Boolean key → `ClassCastException` on every launch; `"theme"` as Int breaks `Appearance.read`. REPLACE clears the old value first, so the bad value persists.
- **Evidence:** `moneyStringBackupKeys` covers only budget/spent/dailyBudget/spentFromDailyBudget; no key→type registry exists.
- **Fix:** validate against a known key→type registry (drop/coerce mismatches), or read every preference defensively with `runCatching` + default.
- **Confidence:** `[static]`

#### BK-04 [P2] Capture fingerprint salt is exported in FULL backups
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/SettingsRepository.kt:86`, `di/BackupRepository.kt:449-464`
- **What:** `captureFingerprintSalt` is documented as never exported, but `asBackupMap` only filters `isSensitiveBackupKey` and the salt is not listed.
- **Why it's wrong:** it is HMAC key material for capture dedup. FULL backups get copied/shared, and restoring a foreign salt silently breaks dedup against existing pending captures.
- **Fix:** add it to `isSensitiveBackupKey`, or update the contract if exporting is intended.
- **Confidence:** `[static]`

#### BK-05 [P2] Restore is not atomic across preferences and the database
- **Where:** `di/BackupRepository.kt:164-196`
- **What:** preferences are committed first, then the DB is wiped/reinserted in a separate transaction; rollback runs only on a caught exception.
- **Why it's wrong:** process death in between leaves the backup's preferences over the old DB. In REPLACE this also deletes app-lock keys, disabling the lock while the old data remains.
- **Fix:** apply preferences after DB commit (or write a "restore pending" marker and recover on next start); at minimum restore the app-lock snapshot first on next launch.
- **Confidence:** `[static]`

#### BK-06 [P2] MERGE silently drops legitimate duplicate rows
- **Where:** `backup/BackupMerge.kt:183-228`
- **What:** dedupe indices are one-entry-per-natural-key maps/sets updated as rows insert; two identical rows in the backup collapse (second maps to the first and is skipped).
- **Why it's wrong:** MERGE into an empty database restores fewer transactions/archived rows than the file contains, reported only as "Partial"/duplicates.
- **Fix:** consume matches one-to-one (remove the key when matched) so N identical backup rows map to N local rows; insert extras.
- **Confidence:** `[static]`

#### BK-07 [P2] MERGE overwrites scalar state preferences from the backup
- **Where:** `di/BackupRepository.kt:145-154,170,190`
- **What:** for MERGE, `payload = backup` (no selection) and `applyBackupMap` writes every exported key: budget, spent, dailyBudget, period start/finish, currency, `lastUsedAccountId`, theme...
- **Why it's wrong:** rows are merged into this device's data, but the current period counters/dates are replaced by the other device's values; `lastUsedAccountId` is not remapped through `MergePlan.idMaps`. Counters stay wrong until the next process start (`reconcileCounters`).
- **Fix:** in MERGE skip device-state keys (or reconcile immediately and remap account ids); only REPLACE should take preferences wholesale.
- **Confidence:** `[static]`

#### BK-08 [P2] ANONYMOUS mode leaks category names through bill items, recurring templates and seed names
- **Where:** `backup/BackupSanitizer.kt:78-91`
- **What:** transaction/archived categories become placeholders, but `billItems.category`, `recurringTemplates.category` and `savedCategories.seedName` are copied unchanged.
- **Why it's wrong:** the mode promises to "replace account, category and tag names with placeholders" (`backup_mode_anonymous_desc`); "Medical" or a custom name still identifies spending.
- **Fix:** route those fields through the same placeholder map and mask `seedName`.
- **Confidence:** `[static]`

#### BK-09 [P2] A table present with the wrong JSON type is silently treated as empty
- **Where:** `backup/BackupData.kt:237,250-288`
- **What:** `array()` uses `optJSONArray` and returns null both when the key is absent and when it is not an array; the missing-table check only tests `root.has`.
- **Why it's wrong:** a v2 file with `"transactions": {...}` (or a corrupted legacy file without checksum) parses as zero transactions; REPLACE then wipes the local table and restores nothing.
- **Fix:** mirror `objectSection`: if `root.has(key) && optJSONArray(key) == null` → validation issue.
- **Confidence:** `[static]`

#### BK-10 [P2] Live and archived transactions share one uid namespace during validation
- **Where:** `backup/BackupData.kt:746-749`, `backup/BackupMerge.kt:236-238`, `di/BackupRepository.kt:96-101`
- **What:** `transactionIds` is the union of both uid lists; ids are checked for duplicates only within each list.
- **Why it's wrong:** both tables autoincrement from 1, so collisions are normal. A bill parent id existing in both spaces is accepted and merge resolves it live-first, attaching the bill to the wrong transaction. The export filter uses the same ambiguity to keep a bill whose real parent is deleted.
- **Fix:** reject cross-table uid collisions, or add a parent-kind discriminator to `bill_details`.
- **Confidence:** `[static]` `[runtime check: concrete user-visible case]`

#### BK-11 [P2] Weak KDF parameters and no password policy for encrypted backups
- **Where:** `backup/BackupCrypto.kt:19,45-50`, `settings/BackupRestoreSetting.kt:96,188`
- **What:** PBKDF2-HMAC-SHA256 with 120k iterations (OWASP recommends ~600k) and any non-blank password, including one character.
- **Why it's wrong:** a shared encrypted backup is cheap to brute-force offline; a typo is unrecoverable because there is no confirmation field.
- **Fix:** version KDF parameters in the container, raise iterations, enforce a minimum length and add a confirmation field.
- **Confidence:** `[static]`

#### BK-12 [P2] Receipt images are not excluded from device transfer
- **Where:** `app/src/main/res/xml/data_extraction_rules.xml:22-32`, `backup_rules.xml:11-21`
- **What:** only `database`, `file/datastore/` and `sharedpref` are excluded; `files/bills/*.jpg` receipts and `cache/bills` are not.
- **Why it's wrong:** if `allowBackup=false` does not suppress D2D migration on Android 12+ (platform nuance), private receipt images migrate unencrypted.
- **Fix:** exclude the whole `file` domain (or at least `bills/`) and `cache` from `device-transfer`.
- **Confidence:** `[static]` `[runtime check: device-transfer behavior]`

#### BK-13 [P2] REPLACE leaves device-local tables that reference recycled ids
- **Where:** `di/BackupRepository.kt:208-224`, `data/entities/BalanceSnapshot.kt:15-18`, `backup/BackupData.kt:121-124`
- **What:** `balance_snapshots`, `pending_captures` and agent tables are not cleared while accounts/transactions are wiped and reinserted with ids from the file. `balance_snapshots` is explicitly excluded from the payload.
- **Why it's wrong:** after restoring an older backup on the same device, stale snapshots (usually same account ids) survive. `AccountBalances.calculate` absorbs every movement at or before a snapshot date, so restored history is silently ignored and balances collapse to old checkpoint values. Pending captures can reference accounts that no longer exist.
- **Fix:** clear or remap per-account device-local tables inside the REPLACE transaction.
- **Confidence:** `[static]`

#### BK-14 [P2] "Remove PIN" does not ask for the current PIN
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/AppLockSetting.kt:351-375`
- **What:** the remove dialog's confirm button calls `setPinHash(null)`/`setEnabled(false)` directly, while the change dialog requires the current PIN.
- **Why it's wrong:** anyone holding an already-unlocked session can permanently disable the lock without knowing the PIN (pre-existing, not introduced by this window).
- **Fix:** require the current PIN/biometric before removing the lock.
- **Confidence:** `[static]`

## 6. Data, DB and recurring payments

**Scope:** `data/**` (entities, DAOs, `RoomConverters`, `recurring/**`, `db/**`), `di/DatabaseModule.kt`, `di/AppModule.kt`, migrations 4→31, backup interplay with the DB, related tests.

### 6.0 Working (verified by reading the code)

- Migration chain covers every step 4→31 with no destructive fallback (`di/AppModule.kt:53-56`). Fresh installs seed the Cash account in `onCreate`; upgrades get it from `AutoMigration19to20`.
- New-table DDL matches entity metadata: `pending_captures.status`, soft-delete columns + index, `rules`/`rule_applications`, unique `merchant_rules.pattern`, `category_keyword_rules`, v30 recurring columns and the `(state,next_payment_date)` index. Each `@ColumnInfo(defaultValue=...)` was compared to its ALTER.
- Soft-delete contract is consistent: every normal read filters `is_deleted = 0`; only `getById`, `getAllDeletedNow`, `getDeletedBefore`, `purgeByUids`, `restoreById` see tombstones; `TransactionDaoSoftDeleteTest` exercises it against real Room.
- Money stays `BigDecimal` end-to-end, stored as TEXT via `toPlainString()`.
- Month-end date math is anchor-based and correct: `plusMonthsClamped` always recomputes from the anchor (`RecurringCadenceTest.monthEndAnchorClampsWithoutDrifting`).
- Backup rejects future schema versions, and recurring rows round-trip every field with safe defaults for old files.
- DB recovery renames db + `-wal` + `-shm` aside and rolls back partial renames; schema mismatches stay non-recoverable.
- `purgeDeletedTransactions` re-checks each tombstone inside the transaction and deletes receipt files only after commit.

### 6.1 Issues

#### DA-01 [P1] Recurring charge pipeline ignores cadence and `next_payment_date`
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/SpendsViewModel.kt:586`, `data/dao/RecurringDao.kt:32-37,47-51`, `data/entities/RecurringTemplate.kt:62-67`, `notifications/RecurringPaymentAlertReceiver.kt:65`, `settings/RecurringPaymentsViewModel.kt:69,81-96`, `settings/RecurringPaymentsSheet.kt:501-503,726`
- **What:** due payments are decided purely by day-of-month: `enabledTemplates.filter { minOf(it.dayOfMonth, maxDay) == currentDayOfMonth }`. The UI and suggestions create Weekly/Quarterly/SemiAnnual/Annual/Custom templates, and `cadence` is persisted - but the charging loop, the alert receiver and the display never consult it.
- **Why it's wrong:**
  - A WEEKLY template charges once a month (≈4× under-charged); an ANNUAL template charges 12× a year (12× over-charged). Money is recorded on the wrong schedule.
  - `RecurringDao.getDueOnOrBefore` and `recordPayment` - the cadence-aware pipeline - have **zero call sites in main**. `next_payment_date` and `last_paid_date` never advance.
  - `resolvedNextPaymentDate` returns a stored past date forever, so the card shows "Overdue by N days" permanently, `SafeToSpend.nextDueDate` clamps it to today on every run, and editing the day-of-month has no visible effect (the stored date wins).
  - The daily alert (`getDueOnDay(dayOfMonth)`) matches raw `day_of_month`, so a day-31 template never alerts in February even though the charge loop clamps it to Feb 28/29; weekly/quarterly templates alert monthly.
  - Satellite findings: insights upcoming bills ignore cadence and lifecycle state (`UI-03`), `SafeToSpend` crashes on `dayOfMonth = 0` from restored backups (`UI-09`), and suggestion anchors can drift from the real bill day (`ST-01`).
- **Evidence:** the filter above; `RecurringDao` grep shows the two methods defined but never called; `nextPaymentDate` writes exist only in the ViewModel create/edit and backup restore.
- **Fix:** drive the loop from `getDueOnOrBefore(today)` and call `recordPayment(id, today, cadence.nextOccurrence(anchor, today))` after each charge, inside the same transaction; keep day-of-month only for legacy rows with no next date. Derive the alert receiver and display from the same source. Clamp `dayOfMonth` wherever it is used in date math.
- **Confidence:** `[verified inline: filter + no call sites]` `[static: the rest]`

#### DA-02 [P2] `restoreById` can "restore" a row that was never deleted
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/dao/TransactionDao.kt:126-127`, `di/SpendsRepository.kt:1431-1441,1517-1530`, `test/.../FakeTransactionDao.kt:87-93`
- **What:** `UPDATE transactions SET is_deleted = 0, deleted_at = NULL WHERE uid = :uid` has no `AND is_deleted = 1`.
- **Why it's wrong:** undo paths use the affected-row count to decide whether to write back the budget-counter snapshot. A second undo (or undo after reinsert) reports success and overwrites counters with a stale snapshot. The fake DAO models the stricter check, so unit tests cannot catch the difference.
- **Fix:** add `AND is_deleted = 1`.
- **Confidence:** `[static]`

#### DA-03 [P2] Undo writes back a whole counter snapshot, clobbering later changes
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:1431-1441,1517-1530`
- **What:** `restoreCounters` writes `spent`, `spentFromDailyBudget`, `dailyBudget`, `overspendNotified` verbatim from before the removal.
- **Why it's wrong:** any spend added between remove and undo is erased from counters; if a day-change fold ran (`setDailyBudget` moves `spentFromDailyBudget` into `spent` and resets `dailyBudget`), the restore resurrects the previous day's split and daily budget - exactly the fold the comment claims the snapshot protects against. `reconcileCounters()` only fixes it after a restart.
- **Fix:** undo by applying the inverse delta through the same fold-aware branch as `removeSpent`, or rebase the snapshot against current values with a version marker.
- **Confidence:** `[static]`

#### DA-04 [P2] Bulk removal does not notice partial tombstone success
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:1443-1515`
- **What:** counters are adjusted once for all in-period rows, then `markDeletedByUids` is checked only with `if (marked == 0)`. A partial result still returns a `RemovedBatch` containing every row.
- **Why it's wrong:** counters drift for unmarked rows; undo then calls `restoreById` for all entries - and because `restoreById` returns 1 even for live rows (`DA-02`), it restores batch counters as if everything had been deleted, double-applying.
- **Fix:** compare `marked` with the in-period uid count; on mismatch restore the snapshot and rebuild the batch from actually marked rows.
- **Confidence:** `[static]`

#### DA-05 [P2] Migration tests target schema versions that do not exist in the repo
- **Where:** `app/src/test/java/com/danilkinkin/buckwheat/di/DatabaseMigrationTest.kt:246,271,324,375` vs `app/schemas/com.danilkinkin.buckwheat.di.DatabaseModule/`
- **What:** tests call `runMigrationsAndValidate(..., 27/28/30, ...)` but the schemas folder contains only `1.json`..`25.json`.
- **Why it's wrong:** `MigrationTestHelper` loads `<version>.json` from test assets. Room only exports the schema of the version being compiled, so 26..30 can never be regenerated now that the DB is at 31; `git log --all` shows they were never committed. A clean checkout cannot run these tests.
- **Fix:** commit the historical schema JSONs, or retarget the tests to a single `25 -> current` chain that validates the final schema.
- **Confidence:** `[static]` `[runtime check: tests not run]`

#### DA-06 [P2] MERGE restore resurrects locally deleted transactions
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/backup/BackupMerge.kt:179-204`
- **What:** `transactionIndex` is built from `existing.transactions` only; `existing.deletedTransactions` is used only for id allocation.
- **Why it's wrong:** the tombstone still has the same natural key, so a backup copy of a transaction the user deleted locally is not matched and is inserted as a new live row - contradicting the "never merge a tombstone back" intent applied to backup-side tombstones nearby.
- **Fix:** add existing tombstones to the merge index and skip matches.
- **Confidence:** `[static]`

#### DA-07 [P2] Account-balance computation runs on the main thread
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:171-177`, `data/SpendsViewModel.kt:127`
- **What:** `getAccountBalances()` is a `combine` of four DAO flows, collected with `stateIn(viewModelScope, ...)` (Main.immediate). The combine transform - `AccountBalances.calculate` over every live and archived row plus the archived-copy multiset match - runs in the collector context.
- **Why it's wrong:** O(all history) BigDecimal work and map building on the UI thread for every DB change; large histories will jank.
- **Fix:** `.flowOn(Dispatchers.Default)` before `stateIn` (same for `getAllTags`/`suggestedBudget` transforms).
- **Confidence:** `[static]` `[runtime check: impact]`

#### DA-08 [P3] `notification_key` cannot replace a row as documented
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/data/entities/CaptureRejection.kt:37-39`, `data/dao/CaptureRejectionDao.kt:12-13`
- **What:** the comment says an updated notification can replace the row, but there is no unique index on `notification_key` and the DAO only has a plain `@Insert`.
- **Why it's wrong:** a notification update inserts a second rejection row; the inbox duplicates entries.
- **Fix:** unique index + `@Insert(onConflict = REPLACE)` (or an upsert keyed by `notification_key`).
- **Confidence:** `[static]`

#### DA-09 [P3] Category rename/delete ignore `recurring_templates.category`
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/di/SpendsRepository.kt:1658-1730`
- **What:** `renameCategoryEverywhere`, `deleteCategoryEverywhere` and `categoryUsage` update transactions, archived rows, merchant/keyword rules, bill items and automation rules - but not `recurring_templates.category` (added in v30).
- **Why it's wrong:** rename/delete leaves recurring templates pointing at the old name, and usage preview undercounts. Latent today because `addTemplate` never sets `category`.
- **Fix:** add a `RecurringDao` rename/clear query and include the count in `CategoryMaintenanceResult`.
- **Confidence:** `[static]`

> Cross-area duplicates are documented once: pending-capture retention by `detected_at` → `CA-07`; TEXT amount comparison → `CA-04`; stale balance snapshots after REPLACE → `BK-13`; recurring cadence → this `DA-01`.

## 7. Settings, accounts and wiring

**Scope:** `settings/**`, `accounts/**`, `data/SpendsViewModel.kt`, `di/AppModule.kt`, `di/DatabaseModule.kt` seeds, `editor/account/AccountSelector.kt`, manifest/permission touchpoints, related strings.

### 7.0 Working (verified by reading the code)

- Multi-account is opt-in and defaults OFF (`SettingsRepository.kt:331-333`), gated consistently in `Settings`, `History`, `Wallet`, `StatementImportSheet`, `PendingCapturesSheet`, `AccountSelector`, `CaptureIngestor`.
- One default-account rule everywhere; pinning is atomic; archiving the pinned account clears the flag; the last active account cannot be archived.
- Fresh-install seed matches the 19→20 migration and the pre-account backup restore; the seed omits only columns that have SQL defaults.
- DI providers in `AppModule.kt` cover every DAO injected through Hilt in the scoped ViewModels.
- Recurring-suggestion core math is sound and tested: inclusive ±20% tolerance, ≥3 stable days, ≥2 fitting gaps and ≥60% fit, cadence-specific stale cutoff, monthly equivalent `30.4 / averagePeriodDays`.
- `NotificationToggleSetting` observes DataStore instead of a one-shot read, so the switch cannot desync from the Disconnect action.
- String placeholders in scoped files match (count and type); no SMS permissions in the manifest.
- Note (smell only): `Settings.kt:76` constructs `SettingsRepository(context)` manually instead of injecting it - the class is stateless and DataStore is a process singleton, so it does not diverge today.

### 7.1 Issues

> The recurring-payment P1 found in this area is the same root as `DA-01` and is documented there once. The satellites below remain separate.

#### ST-01 [P2] Suggestion anchor can permanently drift from the real bill day
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringSuggestions.kt:78-99`, `settings/RecurringPaymentsSheet.kt:280-283`, `data/recurring/RecurringCadence.kt:81-90,102-109`
- **What:** `nextDate = cadence.nextOccurrence(firstDate, lastDate)` anchors on the first observed payment, while `dayOfMonth` is the median observed day.
- **Why it's wrong:** after a short-month clamp the two disagree (a 31st series starting Feb 28 predicts May 28 but reports day 31/30). The sheet persists both (`dayOfMonth = ... ?: nextDate.dayOfMonth`, `anchorDate = suggestion.nextDate`), and `plusMonthsClamped` always computes from the anchor - so the displayed next date and the charging day drift from the real bill day forever. `RecurringCadenceTest.monthEndAnchorClampsWithoutDrifting` only covers an anchor that is itself the 31st, not a clamped first observation.
- **Fix:** compute `nextDate` from a day-of-month anchor (clamped `YearMonth`), and pass that same anchor when adding the template.
- **Confidence:** `[static]`

#### ST-02 [P2] Create form closes silently when the template is rejected
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringPaymentsSheet.kt:120-136`, `settings/RecurringPaymentsViewModel.kt:55`
- **What:** the form closes and clears whenever amount/day/comment parse, regardless of whether `addTemplate` accepted the values.
- **Why it's wrong:** `dayText` is digit-filtered and capped at 2 chars, so "0" and "32".."99" parse; `addTemplate` rejects `dayOfMonth !in 1..31` or `amount <= 0` and returns silently. The user sees the form vanish with no template and no error. The edit dialog validates 1..31; the create form does not.
- **Fix:** validate `day in 1..31 && amount > ZERO` before closing, or return a Boolean and reset only on success.
- **Confidence:** `[static]`

#### ST-03 [P2] Suggestion "Add" has no in-flight guard - double tap creates two templates
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringPaymentsSheet.kt:275-288`, `settings/RecurringPaymentsViewModel.kt:75-79`
- **What:** the button stays enabled until the Room flow re-emits and the suggestion disappears.
- **Why it's wrong:** two inserts create two identical recurring templates that then charge twice. `toggleEnabled` has the same stale-copy pattern.
- **Fix:** track an "adding" set keyed by comment (or remove the suggestion locally) and disable until the flow updates; toggle from the latest DAO row.
- **Confidence:** `[static]`

#### ST-04 [P2] Account edit can prefill the opening balance and then rewrite it (race)
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/AccountsSheet.kt:122-145,710-717`
- **What:** `startEdit` reads `balances[account.id] ?: account.initialBalance`, but `LaunchedEffect(initialEditId, allAccounts)` does not key on `balances`.
- **Why it's wrong:** if the effect runs before balances emit, the form is prefilled with the opening balance; saving calls `initialForTargetBalance(target = prefilled, current = real balance, ...)`, which rewrites the opening balance so the computed balance equals the prefilled number. Renaming an account could silently reset its balance and absorb all history into the initial balance.
- **Mitigating factor:** no NavHost, so `hiltViewModel()` resolves to the activity owner and balances are usually loaded before Edit is tapped - but the race exists on first emission or a fast tap.
- **Fix:** key the effect on `balances` (consume only when it contains the id), or pass the known balance through `PathState`.
- **Confidence:** `[static]` `[runtime check]`

#### ST-05 [P2] Editing an account with a checkpoint lets the user change a balance field that does nothing
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/AccountsSheet.kt:631-687,710-717`, `accounts/AccountBalances.kt:54-62`, `res/values/strings_accounts.xml:4`
- **What:** the balance field is editable, but save only adjusts `initialBalance`.
- **Why it's wrong:** `AccountBalances.calculate` uses the latest snapshot as base and ignores `initialBalance` while a snapshot exists. The edit appears to succeed but changes nothing; if the checkpoint is later deleted the hidden change suddenly applies. The hint "the difference is saved as the account's starting balance" is then false.
- **Fix:** hide/disable the field when a checkpoint exists, create/replace a checkpoint instead, or warn that the checkpoint must be removed.
- **Confidence:** `[static]`

#### ST-06 [P2] `BigDecimal.setScale(2)` without rounding mode can throw on user-entered values
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/AccountsSheet.kt:649,913-919,1003`, `settings/AccountDetailSheet.kt:165,188-189,250,297,330`, `parser/.../StatementParser.kt:531-553`
- **What:** `setScale(2)` is called with no rounding mode on values that come from text fields.
- **Why it's wrong:** it defaults to `RoundingMode.UNNECESSARY` and throws `ArithmeticException` when the value has more than 2 decimals. The statement-amount parser does not normalize scale, so typing `10.999` in "Real balance" crashes when the checkpoint row composes.
- **Fix:** normalize at input (`setScale(2, HALF_UP)`) and use explicit rounding everywhere.
- **Confidence:** `[static]`

#### ST-07 [P2] Hardcoded English labels and unlocalized formatting
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/AccountDetailSheet.kt:284,347-352,164-165,170,186-189`, `settings/AccountsSheet.kt:418-419,958-959`
- **What:** transaction-type fallback labels are literal `"Income"`, `"Spend"`, `"Transfer"`, `"Budget"`; rows use literal `"?"`/`"→"`; amounts omit the account currency (`"$percent%"`, `"Available " + number`).
- **Why it's wrong:** violates the repo rule that UI text lives in `strings.xml`; non-English locales show English whenever `comment` is blank (transfers are created with an empty comment). Currency-less amounts are ambiguous.
- **Fix:** add `transaction_type_*` strings and a label helper; use `stringResource` formats with currency.
- **Confidence:** `[static]`

#### ST-08 [P2] Turning multi-account OFF keeps a previously selected account
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/editor/account/AccountSelector.kt:52-70`, `data/SpendsViewModel.kt:142-143`, `keyboard/Keyboard.kt:159,174`
- **What:** the `LaunchedEffect` returns early whenever `currentAccountId` is set, before applying the single-account rule.
- **Why it's wrong:** the comment says single-account mode always targets the default, and `SpendsViewModel` documents the same; with a chip selected, the keyboard still commits to that account.
- **Fix:** when `!multiAccountEnabled`, overwrite with the default id.
- **Confidence:** `[static]`

#### ST-09 [P2] Notification-access state is never rechecked after returning from system settings
- **Where**: `app/src/main/java/com/danilkinkin/buckwheat/settings/NotificationAutoCaptureSetting.kt:59-63,104-108`
- **What:** listener access is read once (`remember` + `LaunchedEffect(Unit)`), with no resume observer and no Recheck button (unlike `CaptureSourceCard`).
- **Why it's wrong:** the row sends the user to settings; on return it still shows "not granted" in error color until the composable leaves composition.
- **Fix:** observe `ON_RESUME` and re-run the check.
- **Confidence:** `[static]`

#### ST-10 [P2] Category rename/add closes the editor even when the change is rejected
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/CategoriesManagementSheet.kt:88-103,132-137`, `settings/CategoriesManagementViewModel.kt:79-99`
- **What:** `onSave` closes edit mode unconditionally after `requestRename`, though the rename is rejected for built-in/blank names (synchronously) or collisions (in the coroutine).
- **Why it's wrong:** the user's input is discarded with no feedback; they must re-enter edit mode and retype. Same for `addCategory`.
- **Fix:** validate before exiting and surface an inline error or snackbar.
- **Confidence:** `[static]`

#### ST-11 [P2] Rotating the charge-confirm sheet drops the day's queued recurring payments
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/settings/RecurringChargeConfirmSheet.kt:46-50`, `data/SpendsViewModel.kt:613-618`
- **What:** `DisposableEffect(Unit) { onDispose { skipRecurringCharges() } }` clears on any disposal, including a configuration change.
- **Why it's wrong:** the queue is in-memory only and `lastRecurringAppliedDate` was already advanced when it was queued, so a rotation silently loses the day's payments forever.
- **Fix:** clear only on explicit dismiss/back, or keep the queue in the ViewModel across configuration changes.
- **Confidence:** `[static]` `[runtime check]`

## 8. Analytics and UI

**Scope:** `analytics/**`, `accounts/AccountBalances.kt`, `keyboard/AmountExpression.kt`, `keyboard/Keyboard.kt` (calculator), `history/**`, `wallet/**`, `widget/**`, chart/hero composables, related tests.

### 8.0 Working (verified by reading the code)

- `AccountBalances`: snapshot absorption is per account (`dateTime <= snapshot.date`), transfer legs resolve source/destination independently, budget markers never move money, default-account resolution matches the documented rule, credit-card math guards `creditLimit.signum() > 0`, and net-worth splitting never guesses FX.
- `SafeToSpend`: `daysRemaining` clamped to ≥1, divide guarded by `remaining > 0`, the `guard < 64` loop is bounded.
- `AmountExpression`: division-by-zero checked before divide, negatives and `TOO_LARGE` handled after rounding, length/nesting caps, implicit multiplication and `%` postfix precedence correct; tests match the implementation.
- `SpendsChart`: empty-list crash fixed (`minByOrNull` + early return), marker matched by Room uid, integer-division alpha fixed, stale marker indices handled.
- `HeroSummaryCard`: bar normalization guarded by `maxBar > 0`, zero bars floored to a visible fraction, long ranges keep the most recent 31 days; test matches.
- `History`: row work moved to `produceState` + IO, bulk selection is uid-keyed and pruned; archived rows excluded from selection.
- `CategoryWidget`: percent text right-aligned with `measureText`, no overlap.
- Tests checked against implementation and consistent: `SpendForecastCalculatorTest`, `SpendTrendCalculatorTest`, `InsightRulesTest`, `SafeToSpendTest`, `CompareToLastPeriodTest`, `AccountBalancesTest`, `DonutChartTest` (grouping).

### 8.1 Issues

#### UI-01 [P2] Donut chart zero-total check is scale-sensitive and can crash
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/analytics/categoriesChart/DonutChart.kt:28-32`
- **What:** `if (total == BigDecimal.ZERO)` - `BigDecimal.equals` also compares scale.
- **Why it's wrong:** `BigDecimal("0.00") == BigDecimal.ZERO` is false, so an all-zero (or cancelling positive/negative) total reaches `it.amount.divide(total, 5, ...)`, which throws `ArithmeticException: Division by zero` inside `Canvas` drawing → crash. Amounts are Room BigDecimals with scale 2. `DonutChartTest.zeroTotalFallsBackToEqualSlices` only passes scale-0 zero, so it never exercises this.
- **Fix:** `total.signum() == 0` (and treat negative totals as empty/absolute).
- **Confidence:** `[static]`

#### UI-02 [P2] Same-elapsed-days comparison cutoff loses the last day
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/analytics/CompareToLastPeriodCard.kt:87-97`, `util/time.kt:23`
- **What:** `cutoff = previousStart.toLocalDate().plusDays(elapsed-1).toDate()` is midnight; rows filter with `!date.after(cutoff)`.
- **Why it's wrong:** with `elapsedDays = 3`, days 1-3 should be compared, but a SPENT at 10:00 on day 3 is after midnight and excluded - only ~2 days compared, so `previousSpentForPeriod` is near-zero. The test comment claims day 13 is inside the cutoff, but that row is INCOME; a SPENT there would fail.
- **Fix:** compare by local date (`<= previousStart.plusDays(elapsed-1)`) or use the exclusive bound `date < start.plusDays(elapsed)`.
- **Confidence:** `[static]`

#### UI-03 [P2] Upcoming-bills insight ignores cadence, lifecycle state and dates
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/analytics/insights/BuildInsightInputs.kt:103-129`, `analytics/SafeToSpend.kt:51-84`
- **What:** `upcomingBills` computes the next date from `dayOfMonth` only, filters `enabled`, and counts one occurrence.
- **Why it's wrong:** a quarterly/weekly template with a far `nextPaymentDate` is flagged when its day-of-month falls in the next 7 days; a HIDDEN template (`enabled && state == ACTIVE` is the app's rule) still warns; a weekly bill due twice counts once. `SafeToSpend.nextDueDate`/`upcomingRecurringTotal` already implement the correct logic.
- **Fix:** reuse `SafeToSpend`'s `isEffectivelyActive`/`cadenceSpec.dueOnOrAfter`, emit every occurrence in the horizon.
- **Confidence:** `[static]`

#### UI-04 [P2] Runway insight sums balances across currencies
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/analytics/insights/BuildInsightInputs.kt:81`
- **What:** `balance = accountBalances.values.fold(ZERO) { acc, v -> acc + v }`.
- **Why it's wrong:** balances are native amounts per account currency; adding INR and USD produces a meaningless total, so the runway insight is meaningless. `AccountBalances.netWorth` explicitly refuses this ("no FX rate is ever guessed").
- **Fix:** sum only accounts matching the display currency, or skip the insight when foreign-currency accounts exist.
- **Confidence:** `[static]`

#### UI-05 [P2] Archived-copy dedup breaks after editing an old transaction
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/accounts/AccountBalances.kt:97-121`
- **What:** an archived copy is skipped only when type+amount+date+comment+account ids exactly match an active row (multiset).
- **Why it's wrong:** active rows for archived periods remain in the table; editing an old row's comment/account/amount/date makes the key no longer match, so the archived copy is counted again and lifetime balance double-counts.
- **Fix:** dedupe by a stable identity (source uid stored on archive) or a coarser period+date+amount key.
- **Confidence:** `[static]`

#### UI-06 [P2] History long-press now only selects - row actions menu is unreachable
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/history/SpentItemActions.kt:94`, `history/History.kt:329`, `history/DayCard.kt:158,200`
- **What:** the `DropdownMenu` renders only `if (!selectionMode && onEnterSelection == null)`.
- **Why it's wrong:** `History` always passes a non-null `onEnterSelection`, so long-press enters bulk selection and the per-row menu never shows. `onCopy` and `onOpenBill` remain wired but unreachable; swipe only offers edit/delete.
- **Fix:** keep the menu on another gesture, or expose copy/bill in swipe actions or the selection bar.
- **Confidence:** `[static]`

#### UI-07 [P2] Prefix `%` is silently applied to the following number
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/keyboard/AmountExpression.kt:137-138,206-212`
- **What:** `%` is tokenized as an operator and evaluated as unary postfix.
- **Why it's wrong:** `%5` → tokens `[%, 5]` → RPN `[5, %]` → `0.05`, though the user typed it before the operand; `5 + %3` → `5.03`. Prefix `%` should be INVALID.
- **Fix:** track whether the previous token can end an operand; reject `%` otherwise.
- **Confidence:** `[static]`

#### UI-08 [P2] Calculator dot inserts `.` while the key shows the locale divider
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/keyboard/Keyboard.kt:423-427,816`
- **What:** the key is labelled `getFloatDivider()` but `appendExpressionDot()` always appends `"0."`/`"."`.
- **Why it's wrong:** with a `,` locale the expression shows `1.5` though the keypad shows `,`; the guard only checks `.`, so `1,5.` can be built and then fails tokenization after normalization.
- **Fix:** append the actual locale divider and check both separators.
- **Confidence:** `[static]`

#### UI-09 [P2] `SafeToSpend` does not coerce `dayOfMonth` before `withDayOfMonth`
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/analytics/SafeToSpend.kt:55-57,73`, `backup/BackupData.kt` (recurring `optInt`), `data/entities/RecurringTemplate.kt` (`resolvedNextPaymentDate` uses `coerceIn`)
- **What:** `today.withDayOfMonth(minOf(template.dayOfMonth, today.lengthOfMonth()))`.
- **Why it's wrong:** `dayOfMonth = 0` (e.g. a restored backup decoded with default 0) throws `DateTimeException` during composition of `SafeTodayText`. Backup rows are not re-validated.
- **Fix:** `coerceIn(1, lengthOfMonth)` in both places.
- **Confidence:** `[static]` `[runtime check: a 0 row must exist]`

#### UI-10 [P2] Back arrow is labelled "Cancel"
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/wallet/Wallet.kt:134`
- **What:** the `ic_arrow_back` button uses `contentDescription = stringResource(R.string.cancel)`.
- **Why it's wrong:** screen readers announce "Cancel" for navigation-back, misdescribing the action.
- **Fix:** use a back string (or `close` for close buttons).
- **Confidence:** `[static]`

#### UI-11 [P2] Category-spike percent can overflow `Int`
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/analytics/insights/InsightRules.kt:132` (guarded example at `:188-189`)
- **What:** `(spent - usual) * 100 / usual` converted with `.toInt()`.
- **Why it's wrong:** `BigDecimal.toInt()` truncates to the low 32 bits, so a tiny `usual` (0.01) with a moderate spend can wrap to a negative/arbitrary percent shown in the title. `savingsRate` explicitly guards the same conversion; this rule does not.
- **Fix:** clamp before narrowing (`.max(ZERO).min(BigDecimal(999)).toInt()`).
- **Confidence:** `[static]`

## 9. AI, chat, OCR and import

**Scope:** `agent/**`, `ai/**`, `billbreakdown/**`, `statementimport/**`, `llm/src/**`, `ocr/src/**`, statement-import parts of `parser/StatementParser.kt`, and their tests.

### 9.0 Working (verified by reading the code)

- **Grounding pipeline** (`AgentOrchestrator.kt`): intent and slots come only from the deterministic `IntentRouter`; the model may only classify into a read-only allowlist (`parseIntentKey` rejects prose, multi-key and write intents). All money/date facts are Kotlin-computed (`AgentTools`/`SpendAggregator`) and model prose must pass `NumberGuard` (per-number allowlist, label proximity, named entries, sign sensitivity, rounding-only tolerance) before display or persistence. Streaming uses `validatedPrefix`, so an unverified tail is never shown.
- **Prompt privacy** (`LocalPromptPrivacy.kt`): the local prompt carries a vocabulary-filtered question and key-filtered facts; `comment/query/name/merchant/address/location/account` become `[private]` recursively (tested). History is filtered the same way.
- **Prompt-injection posture:** the system prompt marks facts/comments/user text as data, classifier output is strictly parsed, and the model can never trigger a write - adds/deletes are deterministic `IntentRouter` matches confirmed by the user.
- **Cloud receipt vision** (`BillVisionAiParser` + `AiBackend.sendReceiptPreview`): only a masked JPEG (price crops + fixed role words, no names/background) leaves the device; the endpoint must be https without userinfo/query/fragment; consent is rebound to the exact config before posting; keys live in AES/GCM-encrypted prefs; no prompt/response bodies are logged (lengths/status only).
- **Model files** (`ModelDownloader`, `ModelStore`, `LocalModel`): pinned HF commit URLs with SHA-256 for both catalog models, atomic rename, Range resume guarded by saved ETag/Last-Modified + URL, 401/403/404 fail-fast, storage headroom check, OCR models never auto-download.
- **Bill persistence** (`BillRepository`, `BillDetail`): one bill per parent enforced by unique index, receipt persisted before the DB row and deleted on failure, `NEEDS_REVIEW` downgrade on item edits, orphan image pruning with 24 h grace.
- **OCR memory discipline on normal paths:** bounded decode (2000 px preprocessing, 3072 px scan), `enhanced`/`output`/page bitmaps recycled in `finally`, ML Kit recognizers closed on task completion, `scanReceipt` guards its recognizer with `NonCancellable`.
- **Statement import** (`StatementParser`): explicit sign / trailing Dr-Cr / debit-credit / type-column routing with regression tests, quote-aware delimiter sniffing, RFC-4180-ish splitter, Excel serial dates incl. 1904, comma-decimal and Indian grouping; the XLSX reader is XXE-hardened with per-entry/archive caps; the PDF writer sanitizes to ASCII so xref offsets stay valid.
- **Import dedupe** (`SpendsRepository.importTransactions`, statement mode): multiset day-key dedupe (type+amount+day+merchant) over active *and* archived rows, budget markers excluded - re-imports are idempotent while genuine same-day repeats survive.
- **Tests** exist for the risky pure logic: `NumberGuardTest`, `PromptFactCapTest`, `LocalPromptPrivacyTest`, `BillOcrParserTest`, `BillScanMergeTest`, `StatementParserTest`, `StatementPdfLineParserTest`, `ParserCorpusTest`, `ModelDownloaderTest`, `ModelSessionGateTest`, `XlsxRoundTripTest`, `PeriodReportTest`.

### 9.1 Issues

#### AI-01 [P1] Chat-confirmed transaction bypasses the budget/rule pipeline
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/ChatViewModel.kt:536-544,563`, `data/dao/TransactionDao.kt:104`, `di/SpendsRepository.kt:727,332`
- **What:** `confirmDraft()` inserts with `transactionDao.insertConfirmed(tx)` (a plain `@Insert`) and `undoDraft()` hard-deletes.
- **Why it's wrong:** `SpendsRepository.addSpent()` is the only path that runs the rule engine, schedules category assignment and updates `spent`/`spentFromDailyBudget`/`dailyBudget`. Those counters feed the home screen, safe-to-spend and the AI's own "how much is left" answers. A chat-added spend is therefore missing from every budget view. Worse, deleting it later through the normal path calls `removeSpent()`, which *does* decrement the counters - so add-then-delete inflates the remaining budget by the amount. The sibling `confirmDelete()` correctly uses `spendsRepository.removeSpent`.
- **Fix:** route the confirmed draft through `spendsRepository.addSpent(tx)` and undo via `removeSpent()` instead of `deleteByIdHard`.
- **Confidence:** `[static]`

#### AI-02 [P1] Bill scan has no error boundary - engine/OCR failures crash the app
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/ocr/BillLocalAiParser.kt:60`, `billbreakdown/ocr/BillReceiptScanner.kt:39`, `billbreakdown/BillBreakdownViewModel.kt:202-221`
- **What:** `withTimeoutOrNull { engine.generate(...).collect }` is not wrapped in try/catch, `recognizer.recognize(base)` has no catch, and `scanStaged` launches all of it without a try/catch.
- **Why it's wrong:** `engine.generate` can throw `IllegalStateException` from `ModelSessionGate` ("Local model changed before generation" / "Model is not loaded") and LiteRT/native errors (OOM, `UnsatisfiedLinkError`) - exactly the failures `AgentOrchestrator` catches as `Throwable`. An uncaught exception in `viewModelScope.launch` reaches the default handler and kills the process. The UI has a `BillStage.ERROR` for this, but it is never reached for thrown failures.
- **Fix:** `runCatching` around scan/parse in `scanStaged` (and inside `scan`), set `BillStage.ERROR` with a user message.
- **Confidence:** `[static]` `[runtime check: native failure trigger]`

#### AI-03 [P2] Tax branch runs before total branch - "Total incl. GST" is parsed as tax
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/ocr/BillOcrParser.kt:46-67,206`
- **What:** the `when` checks `TAX_REGEX` (matches `gst|vat|tax` anywhere) before `STRONG_TOTAL_REGEX`.
- **Why it's wrong:** `Total including GST 180.00` goes to `tax` and never sets `total`. For `Latte 180.00 / Total incl. GST 180.00` the draft ends with `taxTotal = 180`, a fallback total of 180 and an item/tax reconciliation mismatch (180 + 180 vs 180). "Taxable Amount" lines are counted as tax too.
- **Fix:** check `STRONG_TOTAL_REGEX` first, or exclude total/payable words from the tax branch.
- **Confidence:** `[static]`

#### AI-04 [P2] Identical consecutive item lines are silently dropped
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/ocr/BillOcrParser.kt:40-42`
- **What:** `if (line == previousLine) continue` skips every repeated OCR line.
- **Why it's wrong:** two identical rows ("Water 20.00" twice) lose the second item, so the item sum no longer matches the total and the user must add it back manually. No test covers repeated items.
- **Fix:** deduplicate only known OCR duplication (using document geometry) or keep repeats and let the user remove extras.
- **Confidence:** `[static]`

#### AI-05 [P2] Receipt text is truncated to 2000 chars by the engine, cutting off the total
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/ocr/BillLocalAiParser.kt:64`, `llm/src/main/java/com/danilkinkin/buckwheat/llm/LocalLlmEngine.kt:200,288`
- **What:** the parser sends `ocrText.take(4000)`, but `generate` applies `question.take(MAX_QUESTION_CHARS)` with `MAX_QUESTION_CHARS = 2000`.
- **Why it's wrong:** totals and tax lines sit at the end of a receipt; on a long receipt the model never sees them, so it cannot fill a missing total - the exact case this fallback exists for.
- **Fix:** raise the cap for this call or send a structured, tail-preserving slice (header + last N lines).
- **Confidence:** `[static]`

#### AI-06 [P2] Download state machine does not own the WorkManager job
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/LocalAiViewModel.kt:209,288`, `agent/models/ModelDownloader.kt:345-350`
- **What:** `downloadModel()` cancels only `downloadJob` (the WorkInfo observer); `cancelDownload()` cancels only the work id in the current in-memory `downloadState`, which is lost on process death.
- **Why it's wrong:** starting model B leaves model A's worker running (two concurrent heavy downloads, against the one-job host rule); the UI says "cancelled" while bytes keep downloading; a worker that finishes after process death is never re-observed, and the screen shows "not downloaded".
- **Fix:** one app-level download coordinator; cancel/replace by unique tag before enqueue; re-attach observation from `getWorkInfosByTagFlow` on init.
- **Confidence:** `[static]`

#### AI-07 [P2] SAF import can write the same `.part` file as a running download
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/LocalAiViewModel.kt:209`, `agent/models/ModelDownloader.kt:73,148`, `agent/settings/LocalAiSettingsScreen.kt:217`
- **What:** import cancels the observer, not the worker, then copies into `pendingFileFor(model)` - the same file the downloader appends to. The import button stays enabled during a download.
- **Why it's wrong:** interleaved/truncating writes corrupt the partial file; if import renames it first, the worker's open descriptor keeps appending to the verified model file, so `isInstalled` (exact length) flips false and a later load can race extra bytes. Checksums catch most cases only after corruption.
- **Fix:** serialize model-file writes (mutex or cancel-and-join), disable import while downloading.
- **Confidence:** `[static]`

#### AI-08 [P2] File and bitmap work on the main thread
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/BillBreakdownViewModel.kt:88,182`, `billbreakdown/data/BillImageStore.kt:50-82`, `billbreakdown/BillHistoryViewModel.kt:119`, `billbreakdown/BillItemSearchSheet.kt:449`, `billbreakdown/ReceiptPreviewDialog.kt:29`
- **What:** `onImagePicked` calls `imageStore.stage(uri)` (full-size copy) on Main; `save()` decodes/rescales/JPEG-compresses on Main; `clearReceipts` deletes all receipt files on Main; two composables decode JPEGs inside composition.
- **Why it's wrong:** multi-MB copies and bitmap work in frame-critical threads cause jank/ANR on the low-end target.
- **Fix:** `withContext(Dispatchers.IO)` for staging/persisting/clearing; decode previews via `produceState` off Main.
- **Confidence:** `[static]`

#### AI-09 [P2] Bitmap can be recycled while ML Kit still owns it on cancellation
- **Where:** `ocr/src/main/java/com/danilkinkin/buckwheat/statementimport/PdfStatementExtractor.kt:47`, `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/ocr/BillReceiptScanner.kt:74`
- **What:** the `finally` recycles the page bitmap on cancellation while the ML Kit task created from `InputImage.fromBitmap` may still be processing it.
- **Why it's wrong:** ML Kit requires the bitmap to stay valid until the task completes; early recycling can crash native code or yield garbage. `OcrRecognition.scanReceipt` already guards the same pattern with `NonCancellable`, these two paths do not.
- **Fix:** await or cancel-and-join the task before recycling, or use the `NonCancellable` pattern.
- **Confidence:** `[static]` `[runtime check: crash]`

#### AI-10 [P2] Financial amounts shown on the lock screen
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/agent/insights/InsightsWorker.kt:116`
- **What:** the weekly insight notification includes spend totals and merchant text with no `setVisibility`/`setPublicVersion`, on an `IMPORTANCE_DEFAULT` channel.
- **Why it's wrong:** the app ships an app lock, so amounts on the lock screen bypass that protection.
- **Fix:** `VISIBILITY_PRIVATE` with a neutral public version when the app lock (or a privacy setting) is on.
- **Confidence:** `[static]`

#### AI-11 [P2] Import errors unhandled; success reported even when nothing was imported
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/statementimport/StatementImportSheet.kt:274`, `statementimport/StatementImportViewModel.kt:235`
- **What:** the launch ignores the returned count and has no catch; `confirm()` can throw from Room and returns 0 when every row was deduplicated.
- **Why it's wrong:** a DB exception crashes the app; a 0-row import shows "imported" feedback and closes the sheet.
- **Fix:** `runCatching`; show success only when `inserted > 0`, otherwise "already imported"; close only after success.
- **Confidence:** `[static]`

#### AI-12 [P2] Closing-balance anchor: unreachable UI, sign loss, row-order and date assumptions
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/statementimport/StatementImportViewModel.kt:255-257`, `statementimport/StatementImportSheet.kt`, `parser/src/main/kotlin/com/danilkinkin/buckwheat/parser/StatementParser.kt:230-233,511-516`, `accounts/AccountBalances.kt:58-62`
- **What:** `saveClosingBalance` has no setter call site in `app/src/main`, so the feature is dead. If wired: the parser takes the *last* row's balance assuming oldest-first order; `parseStatementAmount` strips `Dr`/`Cr` without applying a sign, so an overdraft anchors positive; the anchor date uses `rows.maxOf { it.date }` of *selected* rows, which can precede the statement end.
- **Why it's wrong:** a wrong `BalanceSnapshot` supersedes all older history for that account, so the error is silent and large.
- **Fix:** add the opt-in UI, derive the anchor date from all rows or the statement's explicit end, apply Dr/Cr/`-` signs to balances, and only offer the anchor when row order is known or the footer value is used.
- **Confidence:** `[static]`

#### AI-13 [P2] The same image is OCR'd up to six times per scan
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/billbreakdown/ocr/BillReceiptScanner.kt:34-53`, `billbreakdown/ocr/BillVisionAiParser.kt:68-91`, `ocr/src/main/java/com/danilkinkin/buckwheat/ocr/OcrRecognition.kt:84-119`
- **What:** the scanner decodes/recognizes (twice when weak); then each vision provider (`geminiVision`, `homaieVision` on failure) calls `scanReceipt(uri)`, which decodes again and runs two more ML Kit passes just to rebuild bounding boxes for the mask.
- **Why it's wrong:** doubles/triples scan latency and peak memory (extra 3072 px decode) for identical output on the low-end target.
- **Fix:** pass the already-computed `OcrDocument`/bitmap into masking; build the masked JPEG once before trying providers.
- **Confidence:** `[static]`

#### AI-14 [P2] Biggest-spend comment is sent unredacted to the cloud AI
- **Where:** `app/src/main/java/com/danilkinkin/buckwheat/ai/AiInsight.kt:93-99,271-278`, `ai/AiInsightViewModel.kt:135`
- **What:** `buildAiInsightUserPrompt` interpolates `summary.biggestSpendComment` (raw transaction comment/merchant) into the prompt sent by `callAi`.
- **Why it's wrong:** the local agent deliberately withholds comments/merchants from the on-device model, yet this path sends them to a third-party endpoint; the receipt cloud path at least wraps text with `redactSensitiveText`. Pre-existing, outside this window's diff.
- **Fix:** redact the comment (or send only amount/category) before building the cloud prompt.
- **Confidence:** `[static]`

## 10. Build, CI and infrastructure

**Scope:** `build.gradle.kts`, `app/build.gradle.kts`, module build files, `gradle/libs.versions.toml`, `gradle.properties`, `gradle/wrapper`, `app/src/main/AndroidManifest.xml`, `app/proguard-rules.pro`, `app/src/main/res/xml/file_paths.xml`, `.github/workflows/**`, `scripts/**`, `scripts/e2e/**`, `.revyl/`, root docs touched this month.

### 10.0 Working (verified by reading the code)

- Toolchain versions are mutually consistent: Kotlin 2.5.0, KSP 2.3.15, AGP 9.5.3, Gradle 9.9.4 (wrapper with `distributionSha256Sum`), Compose 1.13.1/material3 1.3.2, Room 2.8.5, Hilt/Dagger 2.61 - all resolved from the local Gradle cache, so real builds have used them.
- No duplicate KSP processor registration (the second `ksp(libs.bundles.dagger.ksp)` was removed; the `hilt.ksp` bundle already contains `dagger-compiler`).
- Signing secrets are never in the repo: `keystore.properties`/`keystore/` gitignored, no history hits, `build.yml:69-86` fails fast if the GitHub secrets are missing.
- No secret material in this month's diff or untracked files (scanned for `sk-…`, `ghp_…`, `AKIA…`, `AIza…`, `xox…`, private-key and JWT patterns - no hits). `.revyl/` holds only project/app UUIDs; its session file is ignored.
- Manifest: `allowBackup="false"`, no `debuggable`/`usesCleartextTraffic`/legacy storage; the notification listener is protected by `BIND_NOTIFICATION_LISTENER_SERVICE`; FileProvider `exported="false"`; no SMS permissions.
- WorkManager workers stay keepable under R8 (the `work-runtime` AAR ships the consumer rule).
- ABI-split APK name is consistent: `app-x86_64-debug.apk` is used by `e2e.yml:48`, `temp-run.yml:217` and `.revyl/config.yaml:13`.
- All element references used by the five flows (`smoke`, `add-spend`, `data-verify`, `full-scenario`, `settings-walk`) exist in `scripts/e2e/framework/elements.json`.
- `gradle.properties` heap/worker caps match the 8 GB-machine rationale; the `MigrationTestHelper` test source-set schema wiring is present.

### 10.1 Issues

#### CI-01 [P1] `./gradlew` is not executable on the Linux e2e runner
- **Where:** `.github/workflows/e2e.yml:32`
- **What:** runs `./gradlew :app:assembleDebug` without making the wrapper executable.
- **Why it's wrong:** `gradlew` is committed as mode `100644`; on `ubuntu-latest` the checkout has no exec bit and `./gradlew` fails with "Permission denied". Every other workflow has an explicit chmod step.
- **Evidence:** `git ls-files -s gradlew` → `100644`; `build.yml:31-32`, `tests.yml:42-43`, `temp-run.yml:71-72`, `opencode-fix.yml:176-177` all `chmod +x gradlew`.
- **Fix:** add `- run: chmod +x gradlew` before the build (or call `sh gradlew`).
- **Confidence:** `[static]`

#### CI-02 [P1] Flow runner builds the driver path with a Windows separator, so Linux CI cannot load the driver
- **Where:** `scripts/e2e/framework/flow-runner.ps1:337,351`
- **What:** `Join-Path $FrameworkDir ("drivers\$Driver.ps1")`.
- **Why it's wrong:** `e2e.yml:49` runs this under `pwsh` on `ubuntu-latest`. On Unix `\` is not a separator, so the path is `<framework>/drivers\adb.ps1`; `Test-Path` fails and the script throws "driver file missing".
- **Fix:** `Join-Path (Join-Path $FrameworkDir 'drivers') "$Driver.ps1"`.
- **Confidence:** `[static]` `[runtime check on ubuntu]`

#### CI-03 [P1] adb driver rejects the `-SessionId` parameter the runner passes
- **Where:** `scripts/e2e/framework/flow-runner.ps1:354`, `scripts/e2e/framework/drivers/adb.ps1:7`, `drivers/revyl.ps1:22`
- **What:** `Initialize-Driver -Serial $Serial -SessionId $SessionId`, but adb's `Initialize-Driver` declares only `([string]$Serial)`.
- **Why it's wrong:** PowerShell fails parameter binding for an unknown named parameter, aborting every adb-driven flow before the try/finally - no report is written.
- **Fix:** add `[string]$SessionId = ''` to adb's driver (ignored) or pass driver-specific arguments.
- **Confidence:** `[static]`

#### CI-04 [P1] OpenCode fix workflow installs an unverified CLI package and unverified flags
- **Where:** `.github/workflows/opencode-fix.yml:204,248`
- **What:** `npm install --global @opencode/cli`, then `opencode run --standalone --auto --archived ...`.
- **Why it's wrong:** the CLI installed on this machine is the npm package `opencode-ai` (1.19.3), and no `@opencode/cli` metadata was found in the local npm cache. If the package or flags are wrong, the workflow dies at install or argument parsing and never opens a PR.
- **Evidence:** `opencode.ps1` invokes `node_modules/opencode-ai/bin/opencode.exe`; `rg '@opencode/cli'` over the npm cache index has no match; `--standalone`/`--archived` could not be confirmed as `run` flags.
- **Fix:** `npm i -g opencode-ai` (or the official installer) with documented flags only; verify with `opencode run --help` on the runner.
- **Confidence:** `[static]` `[runtime check against registry]`

#### CI-05 [P2] Untrusted issue text is fed to an agent that holds provider API keys
- **Where:** `.github/workflows/opencode-fix.yml:105-106,130,211-217`
- **What:** a bare `/opencode` comment turns the issue title/body (writable by anyone) into part of the prompt while provider keys are in the step environment.
- **Why it's wrong:** prompt injection can ask the agent to read env vars and exfiltrate them over the network. Only the commenter's association is trusted, not the issue author.
- **Fix:** require `/opencode <instruction>` (no issue-text fallback) or delimit issue text as untrusted data; expose only the selected provider's key.
- **Confidence:** `[static]`

#### CI-06 [P2] `:parser` unit tests never run in CI or in the test scripts
- **Where:** `.github/workflows/tests.yml:46`, `scripts/gradle-flow.ps1:229`, `.github/workflows/temp-run.yml:85,88`
- **What:** root `./gradlew testDebugUnitTest --continue`.
- **Why it's wrong:** `:parser` is a Kotlin/JVM module with a `test` task, not `testDebugUnitTest`, so its tests (including the new `StatementClosingBalanceTest`) are silently skipped.
- **Fix:** run `./gradlew test` (all modules) or add `:parser:test`; include `parser/build/test-results` in the report upload.
- **Confidence:** `[static]`

#### CI-07 [P2] Release summary promises an automatic build that cannot happen
- **Where:** `.github/workflows/release.yml:53-57`
- **What:** "the Build APK workflow will build and publish the release automatically."
- **Why it's wrong:** the tag is pushed with `GITHUB_TOKEN`, and GitHub does not trigger workflows from `GITHUB_TOKEN` events. `build.yml:9-11` documents exactly this and says to dispatch manually on the tag ref.
- **Fix:** reword the summary, or dispatch `build.yml --ref vX` from `release.yml` with `actions: write`.
- **Confidence:** `[static]`

#### CI-08 [P2] e2e workflow uses older action majors and JDK 21 while the rest of CI is on newer ones and JDK 17
- **Where:** `.github/workflows/e2e.yml:22,24,29,41,53`
- **What:** `checkout@v4`, `setup-java@v4` (JDK 21), `setup-gradle@v4`, `upload-artifact@v4`; other workflows use `checkout@v7`, `setup-java@v6` (JDK 17), `setup-gradle@v6`, `upload-artifact@v7`.
- **Why it's wrong:** not immediately fatal, but this is the only workflow on old majors and the only one on JDK 21 - two configurations to maintain, and the first to break on deprecations.
- **Fix:** align with the other workflows.
- **Confidence:** `[static]`

#### CI-09 [P2] e2e framework README says no CI workflow exists, but one was added
- **Where:** `scripts/e2e/framework/README.md:86-96`
- **What:** "(Not added as a workflow file yet - no workflow exists in this repo...)"
- **Why it's wrong:** stale doc written the same month as `e2e.yml`; its CI snippet also uses `powershell -File` while the workflow runs `pwsh` on Linux.
- **Fix:** update the CI section to describe `e2e.yml`.
- **Confidence:** `[static]`

#### CI-10 [P2] Flow-path fallback resolves against the wrong directory
- **Where:** `scripts/e2e/framework/flow-runner.ps1:319-321`
- **What:** `Join-Path (Split-Path $FrameworkDir -Parent) $Flow`.
- **Why it's wrong:** the documented `-Flow ..\flows\smoke.json` (relative to the framework dir) resolves to `scripts/flows/smoke.json`, not `scripts/e2e/flows`. It only works when CWD itself contains the flow.
- **Fix:** `Join-Path $FrameworkDir $Flow`.
- **Confidence:** `[static]`

#### CI-11 [P2] README build requirements are stale (`platform 36` vs `compileSdk 37.2`)
- **Where:** `README.md:22`, `app/build.gradle.kts:41-43`
- **What/why:** the toolchain moved to `compileSdk = 37` + `compileSdkMinor = 2` after that line was written; a fresh dev installing platform 36 cannot compile.
- **Fix:** say platform 37 (compileSdk 37.2).
- **Confidence:** `[static]`

#### CI-12 [P2] Plan docs are stale about the DB version and module layout
- **Where:** `SMART_BILL_BREAKDOWN_PLAN.md:215,787`, `REPO_BORROW_ANALYSIS.md:13,29`, `FEATURE_INTEGRATION_PLAN.md:118`
- **What:** the smart-bill plan targets Room v24 (`Migration23to24`, "DatabaseModule version 24") while the DB is at 31; the borrow analysis says parsers live in `:app` and modules are `:app/:ocr/:llm` though `:parser` exists; the integration plan says `25.json` is missing (it is tracked) and promises a JUnit 5 harness while all parser tests use JUnit 4.
- **Why it's wrong:** following the plan literally collides with existing schemas/migrations and misdirects an agent about where code lives.
- **Fix:** re-base the plans on the current DB version, module layout and test framework.
- **Confidence:** `[static]`

#### CI-13 [P2] No R8 keeps for LiteRT-LM's JNI/reflection surface
- **Where:** `app/proguard-rules.pro:24-28`
- **What:** release uses `-repackageclasses` + R8 full mode; the only added rule is a `-dontwarn` for `litertlm-android-0.20.1.aar`.
- **Why it's wrong:** the AAR ships no consumer ProGuard rules (verified: no `proguard.txt`) and contains `liblitertlm_jni.so`. JNI callbacks and class lookups by name break under obfuscation/repackage: the release APK can build and then crash when the AI engine loads.
- **Fix:** add keeps for the engine's native-facing classes (per LiteRT-LM docs) and smoke-test a release build with model load.
- **Confidence:** `[static]` `[runtime check on release build]`

#### CI-14 [P2] Release silently falls back to debug signing
- **Where:** `app/build.gradle.kts:70-82`
- **What:** `signingConfig = debug` when `keystore.properties` is absent.
- **Why it's wrong:** `assembleRelease` still succeeds and produces a debug-signed APK/AAB that can be distributed by mistake. CI guards it (`build.yml:76-79`), the Gradle build itself does not.
- **Fix:** fail release builds when a keystore is missing unless an explicit opt-in property is set.
- **Confidence:** `[static]`

#### CI-15 [P2] FileProvider exposes the entire cache and files roots
- **Where:** `app/src/main/res/xml/file_paths.xml:3-4`
- **What:** `<cache-path path="/">` and `<files-path path="/">`.
- **Why it's wrong:** any granted content URI can select any file under those trees (exports, cached OCR images, logs). The provider is `exported="false"` but grants are per-URI.
- **Fix:** narrow the paths to the directories actually shared.
- **Confidence:** `[static]`

#### CI-16 [P2] Comments claim a Kotlin 2.2 compiler under Kotlin 2.5
- **Where:** `app/build.gradle.kts:157-160`, `llm/build.gradle.kts:22-31`
- **What:** "allow the 2.2 compiler to read them", "project's Kotlin 2.2 compiler", "Remove once the project moves to Kotlin 2.4".
- **Why it's wrong:** Kotlin is 2.5.0. The stale text hides whether `-Xskip-metadata-version-check` is still needed, and the flag masks genuine metadata incompatibilities.
- **Fix:** correct the comments and re-test without the flag.
- **Confidence:** `[static]`

#### CI-17 [P2] Dead version-catalog bundles and duplicate dependency declarations
- **Where:** `gradle/libs.versions.toml:144,146,150`, `app/build.gradle.kts:189,208,241`
- **What:** the `compose-ui-testing`, `room-ksp` and `dagger-ksp` bundles are never referenced; `hilt-android` is declared via the bundle and again explicitly; `compose-ui-test-manifest` is both `debugImplementation` and in the `testing` bundle.
- **Why it's wrong:** catalog drift and confusion - the comment at `app/build.gradle.kts:209-210` already documents how a duplicate processor hurt.
- **Fix:** delete unused bundles and duplicate lines.
- **Confidence:** `[static]`

#### CI-18 [P2] Flow `targets` fields are declared but never enforced
- **Where:** `scripts/e2e/flows/*.json`, `scripts/e2e/framework/flow-runner.ps1`
- **What:** flows declare `"targets": ["adb"]` at flow level (`add-spend.json:4`, `smoke.json:4`) and inside `assertNoCrash` steps (`data-verify.json:39`, `full-scenario.json:61`, `settings-walk.json:80`), but the runner never reads `targets` and silently ignores unknown step fields.
- **Why it's wrong:** an adb-only flow can run on the Revyl driver and report misleading results.
- **Fix:** validate flow/step targets against `$Driver` and reject unknown step keys.
- **Confidence:** `[static]`

#### CI-19 [P2] Revyl driver has hardcoded machine paths
- **Where:** `scripts/e2e/framework/drivers/revyl.ps1:14,26`
- **What:** a `LOCALAPPDATA` Python-scripts path and `D:\buckwheat-testing\jobs\revyl\device.json`.
- **Why it's wrong:** the driver is part of the shared framework but works only on this machine; the referenced `device.json` does not exist, so `-SessionId` is effectively mandatory.
- **Fix:** env-var overrides; read `.revyl/device-sessions.json` or `revyl device list`.
- **Confidence:** `[static]`

## 11. Test gaps

These are missing tests that would have caught the findings above - useful as the first slice after each fix.

| Area | Missing coverage |
|---|---|
| Rules | No test for editing an existing rule (RU-01); no DAO test asserting `update` affects a row; no `REMOVE_TAG` with an absent tag (RU-05); no blank-value `CONTAINS` (RU-10); no non-ASCII keyword (RU-06); no undo-after-user-lock (RU-09); `dayOfWeekMatchesNameOrNumber` is misleading (RU-15); template tests only round-trip JSON (RU-11). |
| Capture | `CaptureIngestorTest` expects a second row at +5 min, which contradicts CA-01 statically; no locale number formats (CA-03); no foreign-currency confirm test (CA-02); no account hint that looks like a date (CA-05); no concurrent ingest test (CA-08). |
| Backup | No restored-receipt-path test (BK-01); no preference-type poisoning test (BK-03); MERGE-into-empty-database would expose BK-06; no test that a wrong JSON type fails instead of emptying a table (BK-09). |
| Data/DB | Migration tests cannot run on a clean checkout (DA-05); `FakeTransactionDao.restoreById` is stricter than the real DAO (DA-02); no partial bulk-removal test (DA-04); no undo-after-day-fold test (DA-03). |
| Settings | `RecurringCadenceTest` never covers an anchor that is not the 31st (ST-01); no invalid create-form test (ST-02); no rotation test for the confirm sheet (ST-11); no checkpoint-edit test (ST-05). |
| Analytics/UI | `DonutChartTest` only passes scale-0 zero (UI-01); `CompareToLastPeriodTest` uses an INCOME row on the cutoff day (UI-02); no mixed-currency runway test (UI-04). |
| AI/OCR | No test for total-vs-tax line order (AI-03); repeated identical items (AI-04); no error-boundary test for scan (AI-02); no test that a chat-confirmed spend updates counters (AI-01). |
| Build/CI | `:parser` tests are never executed (CI-06); the e2e workflow has never run on ubuntu (CI-02/CI-03); the fix workflow's CLI is unverified (CI-04). |

## 12. Recommended fix order

Slices are chosen so each one is independently verifiable and touches few files.

1. **Money correctness (P1s)**
   - `DA-01`: drive recurring charges from `next_payment_date` + cadence, advance it after each charge, share one "due" source with the alert, insights and safe-to-spend; clamp `dayOfMonth`.
   - `AI-01`: confirm chat drafts through `SpendsRepository.addSpent`, undo through `removeSpent`.
   - `RU-01`/`RU-04`: preserve ids on `copy()` (and make `RuleDao.update` return `Int`); `RU-16`: check BLOCK before mutating.
2. **Capture loss and misbooking (P1s):** `CA-01` (time in the dedup key or windowed conflict handling), `CA-03` (locale number parsing), `CA-02` (currency display/convert/block), `CA-04` (normalize scale).
3. **Security and privacy:** `BK-01` (validate + canonicalize receipt paths), `BK-02` (persist was-locked; respect lockout), `BK-03` (key→type registry or defensive reads), `BK-04`, `CI-05`.
4. **Crash paths:** `AI-02` (error boundary), `UI-01` (`signum()`), `UI-09` (`coerceIn`), `ST-06` (rounding), `BK-03`.
5. **Data integrity on restore/undo:** `BK-05`, `BK-06`, `BK-07`, `BK-09`, `BK-10`, `BK-13`, `DA-02`..`DA-06`.
6. **Concurrency and lifecycle:** `RU-02` (guarded update), `CA-08`/`CA-09` (transactional claim), `ST-04`, `ST-11`, `AI-06`, `AI-07`.
7. **Performance:** `DA-07` (`flowOn(Default)`), `AI-08` (IO dispatcher), `AI-13` (single OCR pass).
8. **CI/tooling:** `CI-01`..`CI-03` (one-line fixes), `CI-04`, `CI-06`; then stale docs `CI-09`..`CI-12`, `CI-16`..`CI-18`.
9. **Semantics decisions (product):** `RU-13` priority contract, `RU-10` blank values, `RU-11` templates, `DA-01` recurring UI, `BK-11` KDF/password policy.
10. **Tests:** commit the historical schema JSONs or retarget the migration test (`DA-05`); add `:parser:test` to CI.

## 13. Appendix

### 13.1 Area verdicts

| Area | Verdict | P1 | P2 | P3 |
|---|---|---|---|---|
| Rules and categorization | Sound engine and resolver; the edit/audit path and lock guard are broken | 2 | 14 | 0 |
| Capture and parser | Privacy model intact and well tested; loss and number-format bugs are real | 3 | 8 | 0 |
| Backup and security | Strong crypto and container checks; restore input is over-trusted | 2 | 12 | 0 |
| Data, DB and recurring | Migrations and soft-delete contract solid; recurring pipeline is split-brain | 1 | 6 | 2 |
| Settings and accounts | Wiring mostly correct; recurring satellites and silent rejections | 0 | 11 | 0 |
| Analytics and UI | No P1; several edge-case math bugs | 0 | 11 | 0 |
| AI, chat, OCR and import | Grounding and privacy strong; two pipeline bypasses/crash paths | 2 | 12 | 0 |
| Build, CI and infrastructure | Toolchain consistent; e2e automation cannot run as committed | 4 | 15 | 0 |

(Counts exclude cross-area duplicates; the recurring P1 is counted once under Data.)

### 13.2 What was and was not checked

- **Checked:** every file named in the "Where" lines was read in full by at least one reviewer; DAOs were cross-checked against migrations; call sites were grepped; tests were read and compared against the implementation.
- **Not checked:** no compilation, no test run, no emulator, no network, no runtime profiling, no APK/release build, no full text of the 700 KB local `MASTER.md` (only its index section was used).
- **Caveat:** the working tree changed while the review ran (another session edits concurrently; the DB version moved from 30 to 31 during the data review). Line numbers are a snapshot; the findings are identified by code and file.
- Findings from subagents are static reasoning unless tagged `[verified inline]`. Nothing in this report is a fabricated run result.

### 13.3 How an agent should use this file

1. Read §1 for priorities and §2 for root causes.
2. Pick a slice from §12; open the referenced section and each `Where` file.
3. Fix one issue, add the missing test from §11, verify by compiling/testing (respecting the one-heavy-job host rule), and update this file's entry if the finding turns out to be wrong.
4. Do not trust line numbers; search for the quoted code.

### 13.4 Evidence base

- `git log --since="1 month ago"` → 191 commits, 2026-12-06..2026-12-20.
- `git diff 788c3cca~1..HEAD --stat` → 939 files, +55,005/−22,293.
- `git status --short` at review start → 92 modified tracked files plus untracked feature files (working tree on top of HEAD).
- Per-area file reads and greps; 5 findings re-verified inline by the main reviewer.

*End of review.*

