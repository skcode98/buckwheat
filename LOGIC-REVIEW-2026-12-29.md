# Buckwheat logic check — all findings, 29 December 2026

Scope: recent Android changes (notes, backup/restore, predictions) and the save, budget,
restore and recurring-payment paths they use. Review started at `dc315cb7`; every finding
re-verified at HEAD `8a80b9b9` (`fix(app): align budget previews and compact layouts`).
Paths below start at `app/src/main/java/com/danilkinkin/buckwheat/`.

**Tests:** full suite job `20261229-154638-057826b5` — 1510 tests PASS, 0 failures,
0 skipped (compile job `20261229-151821-c132a6e7` PASS). Second-pass remediation by
opencode hardened all 19 fixes; 5 regression tests added. No emulator run (per
instruction). Earlier jobs: `20261229-153324-99b2d54b` 1509 PASS;
`20261229-125521-8c6fe6be` targeted 168 PASS.

**First priority:** protect anonymous exports, preserve rows during restore, and keep
the original expense and receipt until an edit succeeds. Avoid sharing anonymous
exports that contain sensitive category names. Keep the original financial records
until you verify a restore.

**Evidence key:** JVM = reproduced by running compiled app classes with synthetic data.
Source = traced callers/write paths in code. Source+arithmetic = traced plus computed example.

## Status chart

| # | Finding | Severity | Evidence | Review done | Fix done |
|---|---------|----------|----------|-------------|----------|
| 1 | Anonymous export retains private category names | High | JVM | Yes | Yes — fixed |
| 2 | 2+ balance checkpoints make masked/anon backups unreadable | High | JVM | Yes | Yes — fixed |
| 3 | Masked merge combines distinct bank accounts | High | JVM | Yes | Yes — fixed |
| 4 | Merge sends budget and purchases to different accounts | High | JVM + source | Yes | Yes — fixed |
| 5 | Merge loses repeated purchase / duplicates note-edited one | High | JVM | Yes | Yes — fixed |
| 6 | Failed edit can hide original expense and delete its bill | High | Source | Yes | Yes — fixed |
| 7 | Editor reports success without saving a row | High | Source | Yes | Yes — fixed |
| 8 | Receipt draft disappears if attachment fails | High | Source | Yes | Yes — fixed |
| 9 | Undo overwrites newer spending | High | Source | Yes | Yes — fixed |
| 10 | Concurrent saves can undercount spending | High | Source (timing) | Yes | Yes — fixed |
| 11 | Patterns category history doubles archived expenses | Medium | JVM | Yes | Yes — fixed |
| 12 | New budgets omit existing in-period spending | Medium | Source | Yes | Yes — fixed |
| 13 | Budget changes leave stale calendar amounts (marker uid 0) | Medium | JVM + source | Yes | Yes — fixed |
| 14 | Edited transactions lose rule audit trail (wrong uid) | Medium | Source | Yes | Yes — fixed |
| 15 | Blocked rollover still credits a savings goal | High | Source | Yes | Yes — fixed |
| 16 | Later recurring payment skips failed earlier one | High | Source | Yes | Yes — fixed |
| 17 | Bill on the 31st drifts to the 28th | Medium | JVM + source | Yes | Yes — fixed |
| 18 | Safe today reserves bills outside selected accounts | Medium | Source + arithmetic | Yes | Yes — fixed |
| 19 | Voice “Add all” in edit mode applies only first record | Medium | Source | Yes | Yes — fixed |

Totals: **19 findings — 12 High, 7 Medium. Review done: 19/19. Fixes done: 19/19.**

Suggested fix order: 1, 2, 6, 7 (privacy + data loss) → 3, 4, 5 (restore correctness)
→ 8, 9, 10, 15, 16 (money totals) → 11–14, 17–19 (display/edge cases).

## Backup and restore

### 1. High · Anonymous export retains private category names (JVM)

`backup/BackupSanitizer.kt:74–82,124–137` · `backup/BackupData.kt:629,773`

Assign the same private category to a saved category, transaction, bill item and
recurring template. After anonymous export and parse, the first two held `Category 1`.
The bill item and recurring template kept the original label. It appeared twice in the
JSON. The anonymous option promises category placeholders in
`res/values/strings.xml:1293`.

Include recurring categories in the placeholder map and apply it to both remaining
fields. Check the serialized export for the original label, including a category that
appears on only one receipt or template.

### 2. High · Two balance checkpoints make masked and anonymous backups unreadable (JVM)

`backup/BackupSanitizer.kt:148–150` · `data/entities/BalanceSnapshot.kt:37` · `backup/BackupData.kt:940–947,963`

Export checkpoints with IDs 21 and 22. Full export preserved both IDs and parsed. Both
privacy modes produced `[0, 0]`; parsing failed with
`INVALID_ROW: balanceSnapshots[1]: duplicate id 0 (first at 0)`. The note-redaction
copy loses the ID declared in the class body.

Carry each original ID across the copy. Test export → serialize → parse with multiple
checkpoints in all three modes. Keep duplicate-ID validation enabled.

### 3. High · Masked merge combines distinct bank accounts (JVM)

`backup/BackupSanitizer.kt:70–72,104–111` · `backup/BackupMerge.kt:176–193,594`

Merge two masked bank accounts with opening balances 400 and 800 into an empty target.
The merge plan mapped both source IDs to account 1 and retained only 400. Full and
anonymous modes kept both. Masking gives both accounts the same name and last four
digits, so the key `(name, type, last4Digits)` collides.

Give each account a distinct masked label. Avoid using placeholder text as proof that
a local account matches an imported one.

### 4. High · Merge sends a budget and its purchases to different accounts (JVM + source)

`backup/BackupMerge.kt:202–212,233–236` · `di/BackupRepository.kt:215,229,342`

Start with Cash #1. Import Bank #1, a Bank-only budget period and a Bank purchase. The
plan assigned Bank and the purchase to #2, but left the period's `accountIds` at #1.
The restore code also writes `budgetAccountIds` and `lastUsedAccountId` before building
the ID map.

Build the mapping first and apply it to period scopes and account preferences. Test
selective restore with omitted accounts, and prevent an unresolved reference from
selecting an unrelated local account.

### 5. High · Merge can lose a repeated purchase or duplicate an edited one (JVM)

`backup/BackupMerge.kt:223–246,596–617`

Two source purchases with different IDs but equal matching fields produced one
insertion into an empty target: `{11=1, 12=1}`. In a separate run, restoring the same
purchase again inserted zero rows until only its local note was changed. Restoring the
older backup then inserted one extra expense.

Match imported rows to local rows one-to-one, consuming each match once. Preserve the
number of genuine repeats. Use a stable identity across edits where available and
handle note conflicts separately. Test both cases and repeat the merge to check
idempotence.

## Saving, editing and undo

### 6. High · A failed edit can hide the original and delete its bill (source)

`di/SpendsRepository.kt:1323–1340,1650,961–975`

Edit yesterday's in-budget expense with a bill attached. The repository marks the old
row deleted before saving the replacement. If the insert throws, the counter rollback
uses the state after removal. If the preference write fails and returns early, the
caller can delete the linked bill because it finds no replacement.

Replace the row and reparent the bill in one database transaction. On failure restore
the pre-edit counters and preserve the original bill. Test a rejected preference write
and a failed insert separately.

### 7. High · The editor can report success without saving a row (source)

`di/SpendsRepository.kt:813–829,904–906,961–965,1251–1254,1360` · `data/SpendsViewModel.kt:450–486` · `keyboard/Keyboard.kt:1027,1044–1046`

Simulate a missing daily counter or a failed preference write. The inner write can
return without inserting, while the outer result signals no blocking rule. The editor
plays the success feedback and clears the draft.

Return distinct saved, blocked and failed outcomes. Only clear the editor after a
confirmed save. Preserve the draft and allow retry on failure.

### 8. High · A receipt draft disappears if attachment fails (source)

`billbreakdown/data/BillRepository.kt:53–55` · `data/SpendsViewModel.kt:456–470` · `keyboard/Keyboard.kt:1044–1046` · `editor/EditorViewModel.kt:125–127`

Save an expense with a staged receipt and make image persistence fail. The view model
keeps the draft, then the success callback resets the editor and clears it. Return the
attachment error separately and allow retry against the saved expense ID without
adding a second expense.

### 9. High · Undo overwrites newer spending (source)

`di/SpendsRepository.kt:392–394,1664–1670,1759–1764,1819–1825`

Start with one expense of 100 today. Delete it, add 20, then undo the deletion. The
rows total 120, but undo writes the old counter snapshot of 100. Bulk undo uses the
same strategy. The existing rollover test does not insert a new expense before undo.

Use the snapshot only when budget state has not changed since deletion. Otherwise
apply the restored rows' deltas or reconcile from the current ledger, including the
daily allowance and alert state.

### 10. High · Concurrent saves can undercount spending (source, timing dependent)

`keyboard/Keyboard.kt:229–247` · `data/SpendsViewModel.kt:449` · `di/SpendsRepository.kt:876,916–917,951–957`

Voice batch entry launches one save per record. Two saves can read the same starting
total before either writes. With 20 and 150 from a zero balance, both rows can persist
while the counter ends at 20 or 150. Test by pausing both operations after the initial
read, then releasing them.

Serialize the full read, write and rollback sequence or derive counters from committed
rows. Verify that both successful saves contribute 170 and one failed save cannot undo
the other.

## Totals and transaction identity

### 11. Medium · Patterns category history doubles archived expenses (JVM)

`patterns/PatternsSheet.kt:328–333` · `history/History.kt:127,180,633–650,674` · `data/entities/Transaction.kt:86–117`

Open an all-period category with one active purchase of 100 and its archived copy.
`composeHistoryRows` returned two rows totaling 200; without the copy it returned one
totaling 100. The Patterns summary already excludes matching archive copies.

Apply `archivedWithoutActiveCopies` before combining rows. Include two genuine
identical purchases in the regression test to preserve multiplicity.

### 12. Medium · New budgets omit existing in-period spending (source)

`di/SpendsRepository.kt:521–553,720–731,764–789,877–881`

Confirm a screenshot expense before creating a budget, then start a plan covering that
date and account. The spend survives, but `setBudget` zeros the counters and calculates
the allowance without rebuilding them. A later reconciliation can change the displayed
total.

Initialize the plan from matching rows. Keep today's total separate from previous days
when calculating the opening allowance. Assert the same figures before and after restart.

### 13. Medium · Budget changes can leave stale calendar amounts (JVM + source)

`di/SpendsRepository.kt:685,716` · `data/entities/Transaction.kt:83` · `analytics/SpendsCalendar.kt:105–121`

Copying a budget marker with a new amount changed its UID from 47 to 0. The generated
DAO updates by UID, so it misses the existing marker. The calendar prefers the stored
daily marker over the current allowance.

Preserve the original UID or update the value by ID. Read the marker back after a
change and check both amount and UID.

### 14. Medium · Edited transactions can lose their rule audit trail (source)

`keyboard/Keyboard.kt:1012` · `di/SpendsRepository.kt:1247–1254,1367,1833–1853`

Edit a transaction so a rule changes a field. The repository assigns the replacement
UID to a temporary copy, then reads another instance for the result and audit. A zero
UID skips rule history; an old UID can point at the previous row.

Return the persisted UID from the edit and use it for the caller and rule audit. Verify
the audit references a live row and that rule undo reaches the replacement.

## Recurring payments, savings and voice input

### 15. High · A blocked rollover can credit a savings goal (source)

`data/SpendsViewModel.kt:655–659` · `di/SpendsRepository.kt:470–491`

Choose the automatic goals rollover and add a rule blocking the matching expense. The
repository increases the nearest goal, may mark it complete, and returns the amount
even if the expense never posts. Make both changes succeed together. Verify that a
block leaves both the goal and spendable funds unchanged.

### 16. High · A later recurring payment can skip a failed earlier one (source)

`data/SpendsViewModel.kt:734–739,771–793,820–846,862–876`

Catch up two monthly occurrences of one template. Block the first and allow the
second. The code records the latest success and moves `nextPaymentDate` past both. The
next run starts there, so the earlier failure cannot retry. This affects silent and
confirmed catch-up.

Stop at the first failure for each template or track each occurrence separately. Retry
the failed date after removing the block and verify the later payment appears once.

### 17. Medium · A bill scheduled for the 31st can drift to the 28th (JVM + source)

`settings/RecurringPaymentsViewModel.kt:58–69,89–97` · `data/entities/RecurringTemplate.kt:81–91`

Create or edit a monthly bill for the 31st in February 2026. With the February 28
anchor that the view model stores, the cadence produced February 28 and March 28. A
January 31 anchor produced February 28 and March 31. Keep the selected day as the
monthly anchor and clamp each occurrence independently.

### 18. Medium · Safe today reserves bills outside the selected accounts (source + arithmetic check)

`editor/SafeToSpendRow.kt:62–70` · `widget/WidgetSnapshot.kt:141–147` · `wallet/SpendForecastCard.kt:72–74` · `data/budget/BudgetScope.kt:55–65`

Exclude the default account from a budget. Automatic recurring expenses carry no
account and therefore belong to the default account. The wallet forecast filters them
out, but Safe today and its widget still reserve them. With 700, seven days left and
no spending, an unrelated bill of 70 reduced the calculated daily amount from 100 to 90.

Use the same scope filter in all three places. Check plans that include the default
account, exclude it, and include every account.

### 19. Medium · Voice confirmation promises to add all records during an edit (source)

`keyboard/Keyboard.kt:205–229,336–369,558–573,1062–1064,1140–1151`

While editing, dictate two purchases. The preview offers **Add all** for multiple
parsed records. Confirming applies the first to the edited transaction and discards
the rest. Ask the user to select one replacement or explain and confirm what will
happen to the remaining records.

---

## Second-pass remediation (opencode, 2026-12-29)

Re-reviewed every local fix for correctness, edge cases and complexity; hardened the
partial/incorrect ones:

- **#3** Masked placeholder accounts (`last4 == •••`) never match existing local
  accounts or imported placeholder rows; distinct numbered placeholders still insert.
- **#4** Empty backup account scope (`""` = all accounts) is preserved in preference
  remap instead of being dropped.
- **#5** `note` restored to transaction/archived natural keys; two-pass matching keeps
  exact matches first, fallback note-tolerant matching only consumes unconsumed rows,
  and truly note-distinct rows are inserted. IDs use original UIDs.
- **#6** Cross-day/cross-scope edit replacement now runs old-row tombstone, new-row
  insert and bill reparent in one Room transaction, with full counter snapshot restore
  on failure.
- **#7/#14** Failed edits return `saveFailed`; category learning/rule audit happen only
  when a replacement row was saved; editor and voice callbacks check `saveFailed`.
- **#8** Attachment failures preserve the pending draft and saved transaction UID;
  retry attaches the bill without re-adding the spend; editor stays open; callbacks
  check `attachmentFailed`.
- **#9/#10** All counter mutations use one `Mutex`; shared notification flag replaced
  by per-call outcome; `budgetRevision` identifies snapshots taken before later budget
  or spend changes. Undo restores exact snapshot only when revision matches, otherwise
  re-applies restored rows' current effect without overwriting newer spending. Manual
  `setDailyBudget` bumps the revision; automatic day rollover uses
  `rolloverDailyBudget` (no bump), so rollover still restores the exact snapshot while
  a manual daily-budget change is preserved.
- **#11** History archived dedupe preserves multiset duplicates and emits the actual
  surviving archived row.
- **#12** `setBudget` reconciles existing in-period spending before computing daily
  allowance, then sets daily budget without folding today's spending into prior spend.
- **#15** Savings-goal update executes inside the same Room transaction as the rollover
  spend; blocked/failed add leaves goal unchanged.
- **#16** Silent and confirmed recurring catch-up stop at the first failed occurrence
  per template and record only the successful prefix, so failed dates retry.
- **#18** Widget Safe/Dashboard reserves recurring bills only when default account is in
  budget scope, matching Safe today and wallet forecast.
- **#19** Edit-mode batch voice confirmation explains one selected record replaces the
  edited expense and discards the others; user selects replacement; non-edit batch still
  offers Add all.

Regression tests added: `undoRestoresDeletedSpendingWithoutOverwritingNewerSpending`,
`undoDoesNotOverwriteManualDailyBudgetChange`, bulk undo newer-spending test,
`archivedDuplicatesPreserveMultiplicity`,
`noteDistinctBackupTransactionsArePreservedWhenOneMatchesLocal`.

Status: review done 19/19, fixes done 19/19 (second-pass hardened). Final full-suite
job `20261229-154638-057826b5` PASS — 1510 tests, 0 failures, 0 skipped. No emulator
run. Local commit only; no push.
