# Recent changes (last 4 days) â€” issue/gap tracking

Scope reviewed: commits `a2686758..4c7fdf08` (2026-12-06..2026-12-09) + uncommitted
fixes from the AI/Gemma/parser sessions. Status key: **Fixed** = code applied this
pass (not yet green-verified, see Verification), **Deferred** = tracked, not fixed here.

## Fixed

| # | Issue / gap | Fix | Files |
|---|-------------|-----|-------|
| 1 | AI: "not having proper data of application" â€” GENERAL answers lacked bounded app context; context pack dumped large payloads | Deterministic facts from real DB only (transactions/accounts/periods/goals/recurring): totals/counts/top-5 categories+merchants/10 recent + all-time fields, attached for GENERAL/TRANSACTION_SEARCH. Model paraphrases facts; NumberGuard blocks invented numbers | `agent/tools/AgentTools.kt`, `agent/AgentOrchestrator.kt` |
| 2 | AI slow: full-history loads + oversized prompt/history/output | Short history (4Ã—220 chars), main output cap 256 tokens, facts cap 4200 chars (see #5), context recent via `getRecentNow(10)` | `AgentOrchestrator.kt`, `AgentTools.kt`, `data/dao/TransactionDao.kt` |
| 3 | `contextPack` still loaded ALL transactions (`getAllNow()`) every GENERAL question for balances/all-time totals | SQL aggregates: `countAllNow`, `sumByTypeNow`, `accountMoneyTotalsNow` (current) + `archivedAccountMoneyTotalsNow`; `AccountBalances.calculateFromTotals`; fakes updated. Same semantics (non-marker sums, count all rows, balances incl. archived) without full-table load | `TransactionDao.kt`, `BudgetPeriodDao.kt`, `accounts/AccountBalances.kt`, `AgentTools.kt`, fake DAOs (test + androidTest) |
| 4 | Gemma problems: `sha256=null` (no integrity check on gated download) + moving `main` URL | Verified via HF API 2026-12-09: file LFS sha `1325ae36â€¦98be` matches pin, size 584417280. URL pinned to commit `a9bd85643f05cdb1e5cd5af7ba4e74b0e8210ca0`. HF-token/license flow unchanged | `agent/model/LocalModel.kt` |
| 5 | Prompt cap bug: `raw.take(4200) + '..."_truncated":true}'` produced **invalid JSON** mid-string | `PromptFactCap` structured shrink: trim largest arrays, then drop longest fields, rebuild valid JSONObject with `_truncated=true`; flag-only fallback | `agent/AgentOrchestrator.kt`, test `agent/PromptFactCapTest.kt` |
| 6 | **Compile blocker**: `XlsxReader.kt` lost its `package` line (root package) | Package restored | `statementimport/XlsxReader.kt` |
| 7 | XLSX: lexical sheet sort (`sheet10` < `sheet2`), hidden sheets leaked data, synthetic names, unsafe concat across differently-shaped sheets | Parse `xl/workbook.xml` + rels: workbook order + real names, skip `hidden`/`veryHidden`; numeric fallback sort; per-sheet `SheetTable` parse/merge in import path | `XlsxReader.kt`, `rememberImportStatement.kt` |
| 8 | CSV imports: comma-only splitter (European `;`, TSV dead-end); delimiter sniff counted delimiters **inside quotes** | `sniffDelimiter` (comma/`;`/tab/pipe) now quote-aware + `splitDelimited` | `statementimport/StatementParser.kt` |
| 9 | Header row not always row 0 (bank preamble); no picker | `headerRowCandidates` + `mappingForHeaderRow`, `ViewModel.setHeaderRow`, header-row dropdown in Advanced mapping | `StatementParser.kt`, `StatementImportViewModel.kt`, `StatementImportSheet.kt`, `strings.xml` |
| 10 | Repo junk (sqlite/backups/hs_err logs) polluting `git status` | `.gitignore` patterns added; junk files themselves left untouched | `.gitignore` |
| 11 | XLSX **1904 date system**: parser assumed 1900 serials only, mis-dating 1904 workbooks by ~4 years | `XlsxReader` reads `workbookPr date1904` from `xl/workbook.xml`, attaches to each `SheetTable`; `parseStatementDate(raw, excel1904)` uses 1904-01-01 epoch; threaded through `parseTable` + import path | `XlsxReader.kt`, `StatementParser.kt`, `rememberImportStatement.kt` |
| 12 | **Multi-sheet mapping dead-end**: mixed-sheet imports set `table/mapping=null`, bad sheet unfixable in UI | Per-sheet tables retained (`sheetTables`/`sheetDate1904` in state); Advanced mapping applies chosen mapping/header-row per sheet with `detectColumns` fallback where unusable; first-sheet mapping = current | `StatementImportViewModel.kt`, `StatementImportSheet.kt`, `rememberImportStatement.kt` |
| 13 | Settings search showed sections/rows even when filtered out (incomplete section-gating) | Appearance/Features/Data headers + theme/locale/round-values/app-lock, voice/bubble/category widget settings, backup row each `visible()`-gated on search text | `settings/Settings.kt` |
| 14 | No parity proof for SQL-aggregate balances (#3) | `AccountBalancesTest.calculateFromTotalsMatchesCalculate`: grouped totals (incl. TRANSFER, null-accountâ†’default, archived, marker excluded) == `calculate()` | `accounts/AccountBalancesTest.kt` |
| 15 | Bank/payment alerts missed; UPI phrasings ("Sent Rs.. to X", "Paid .. via UPI", salary credits, card spends) not parsed. First cut also added an SMS receiver â€” **removed**: Google Play treats `RECEIVE_SMS` as a restricted permission and blocks/rejects most apps declaring it without a core-functionality declaration, so Play-safe = notification-listener only (bank alerts arrive as notifications) | `CaptureIngestor` (toggle gate â†’ parser â†’ dedup/account-match â†’ notify) behind notification listener only; manifest has **no SMS permission, no SMS receiver**. Parser: UPI/sent/paid/refund/salary cues, balance-amount filter (`Avl Bal` vs transaction), junk-merchant rejection (masked a/c), sender-id titles never merchants. **Sensitive-data rejection**: OTP + CVV/CVC/card-number/expiry/password/ATM-PIN cues and grouped 4Ã—4 card numbers reject the whole text before any amount scan (cue-based, not bare digit-runs: IMPS refs are long numbers). **Central toggle**: Settings toggle checked by listener *before* extras extraction, re-checked in ingestor; money-cue prefilter drops unrelated notifications before ingest | `capture/CaptureIngestor.kt`, `capture/MoneyNotificationListenerService.kt`, `capture/MoneyNotificationParser.kt`, `AndroidManifest.xml`, `settings/NotificationAutoCaptureSetting.kt`, `strings.xml` |

| 16 | Screenshot spend import unreliable: rule parser missed Indian-grouped bare amounts (`12,34,567.00`), collapsed identical rows (`Coffee 50` Ã—2 â†’ 1), missed OCR digit confusables (`12O.5O`), lost labels split from amounts by tax/qty lines, any weak false-positive blocked AI, camera capture was low-res thumbnail preview (blurry OCR), Skip button identical to Delete, and on-device AI model not wired (cloud-only fallback) | ML Kit OCR unchanged (already on-device; full-res `TakePicture` via FileProvider replaces low-res preview). Parser: Indian-grouped money regex, OCR confusable fix (Oâ†’0, l/Iâ†’1, Sâ†’5, Bâ†’8), plausible-amount cap raised for grouped numbers, ITEM rows no dedupe, `pendingLabel` survives meta/payment lines (expires after 5 lines). Fallback chain: rules â†’ on-device LiteRT model (`callLocalScreenshotAi`, only when already downloaded+enabled, never downloads, unredacted text stays on phone) â†’ redacted cloud AI â†’ voice local â†’ rule drafts. Weak rule results (empty/blank-comment) now trigger AI instead of blocking it. Sheet: Skip keeps draft+advances, Delete discards; `usedLocalAi` note shown | `screenshotimport/ScreenshotSpendImport.kt`, `screenshotimport/ScreenshotImportSheet.kt`, `strings.xml`, `ScreenshotSpendImportTest.kt` |

New/added coverage: `PromptFactCapTest` (valid-JSON within budget, flag fallback),
`StatementParserTest` (TSV, quoted-commas-don't-hijack-`;`-sniff, earlier `;` + header-picker tests, `excel1904SerialUses1904Epoch`),
`XlsxRoundTripTest` (workbook order, hidden-sheet skip),
`AccountBalancesTest.calculateFromTotalsMatchesCalculate` (totals parity).
Still missing: true `AgentTools`/`ChatViewModel` integration test (needs fakes wiring).

## Deferred (tracked, NOT fixed in this pass)

- **Compose UI tests** + **baseline profile generation** (from `docs/deep-review-2026-12-09.md` deferred list; baseline profile needs macrobenchmark module + device).
- On-device Gemma download/chat + latency tuning of prompt caps (needs device + HF token; numbers 4Ã—220 / 4200 chars / 256 tokens are estimates until measured).
- `docs/local-ai-agent-plan.md` / `docs/local-ai-agent-summary.md` still untracked â€” decide commit or ignore.
- Commit of this pass's changes pending user go-ahead (tests now green).

## Verification

- **2026-12-10: BUILD + FULL UNIT SUITE GREEN.** `:app:testDebugUnitTest` passed
  (all tests) using `GRADLE_USER_HOME=D:\buckwheat-gradle-home` (C: ~3GB free +
  corrupt `~/.gradle` transforms cache `metadata.bin`; wrapper dist copied from
  C: home to D: home). Compile fixes found by real build: `sheetTables` type
  `List<List<List<String>>>` (StatementImportViewModel/rememberImportStatement),
  `AccountBalancesTest.totalsOf` generics. Merchant extraction bug found+fixed:
  `lowered.none{}` iterated chars â€” must be `junkPrefixes.none{}`.
- **2026-12-10 (row #16): screenshot import targeted suite GREEN** â€”
  `:app:testDebugUnitTest --tests "*screenshotimport*"` BUILD SUCCESSFUL
  (D: gradle home). One compile fix: smart-cast on delegated `captureUri`
  (local val used). On-device model path compile-verified only; real-device
  OCR+LiteRT screenshot flow not yet exercised.
- **2026-12-10: local-AI "hi breaks app" crash hardening** â€” native LiteRT
  `Error`s (link/OOM) escaped `catch(Exception)` in orchestrator/chat â†’ crash.
  Now: generations serialized (`generationMutex`, one native conversation at a
  time), incomplete generation `cancelProcess()` before `close()` (no
  close-under-live-generation race on Stop/timeout), `catch(Throwable)` in
  orchestrator main+classify and `ChatViewModel.send`, generation timeouts
  (main 180s / retry 90s / classify 60s, partial kept for guard). Screenshot
  local-AI: `Ready` for a different model no longer silently used; cancellation
  no longer swallowed. Targeted suite GREEN again. Real-device `hi` retest
  still needed (no device in dev env) â€” if it persists, need crash type:
  app closes / freezes / snackbar-only.
- Still unverified on-device: Gemma HF-token download â†’ load â†’ chat latency/answers;
  notification-listener capture flow on real device (30-sec test: enable toggle +
  grant access, make a payment, confirm capture).
- Capture privacy hardening (2026-12-10): no `Log.*` in capture package; raw
  notification text in-memory only; no SMS permission/receiver at all (Play policy);
  OTP/CVV/card/PIN texts rejected pre-scan; capture notification `VISIBILITY_SECRET`
  (hidden on lockscreen); numeric sender titles never become merchant; toggle-off =
  text never extracted. Residual: captures live in main DB, so they ride the existing
  DB cloud-backup like transactions do (only amount/merchant/type â€” no raw text).
- **Signed release build created (2026-12-10)**: `:app:bundleRelease` +
  `:app:assembleRelease` SUCCESS with release keystore (`keystore.properties`,
  gitignored) â€” `app/build/outputs/bundle/release/app-release.aab` (49.8MB, Play
  upload) + per-ABI signed APKs in `app/build/outputs/apk/release/`. Capture tests
  re-run GREEN after Play-safety changes.
- Commit of this pass's changes pending user go-ahead.

- **2026-12-10: capture semantic dedup (slice 2)** — added PendingCaptureDao.countRecentSameAmountMerchant and CaptureIngestor pre-insert guard: same type+amount+normalized-merchant within +/-2 minutes treated as duplicate repost and skipped (no notification). Exact dedup_key remains. Play-safe posture unchanged (notification-only, toggle-gated, no raw text stored). Targeted parser/capture tests pending in background.

- **2026-12-10: Settings UI slice 1 (clarity)** — grouped Settings into Profile/Budget & cycle/Tracking & tools/Auto-capture/AI/Data & About. Added local-only Profile name field (DataStore). Moved notification auto-capture control into Auto-capture section (Play-safe toggle remains central/off-default). Kept core flows (keyboard/bottom+top cards/analytics) unchanged. CompileDebugKotlin passed.

- **2026-12-10: Onboarding UI slice 2** — added optional-setup note (notification auto-capture + on-device AI, both off/default/opt-in) to onboarding; no behavior change; restore/setup flow unchanged. CompileDebugKotlin passed.

- **2026-12-10: AI chat UI slice 4** — added model-state banner in chat (AI off/not downloaded/loading/error) so users understand why answers unavailable; no generation/guard logic changed. CompileDebugKotlin passed.

- **2026-12-10: Settings AI slice (restore master toggle)** — re-added AiIntelligenceSetting() into Settings AI section (visible by ai_intelligence_title search + section header). compileDebugKotlin BUILD SUCCESSFUL. No behavior change beyond surfacing existing master AI switch in cleaned Settings.

- **2026-12-10: Auto-capture single control slice** — removed duplicate NotificationAutoCaptureSetting() from NotificationsSheet; central toggle remains only in Settings > Auto-capture (same DataStore key, off by default, Play-safe). compileDebugKotlin passed.

- **2026-12-10: Parser fixtures slice** - added IMPS/NEFT/UPI-received/UPI-handle fixtures + failed/declined-payment rejection pre-scan (reversal credits still allowed). Fixed merchant dot cleaning: internal dots kept for UPI handles (tea.stall), sentence dots cut, trailing known TLD stripped (NETFLIX.COM -> NETFLIX). MoneyNotificationParserTest 29/29 BUILD SUCCESSFUL (default Gradle home). Play-safe posture unchanged (notification-only, no raw text stored).

- **2026-12-10: CaptureIngestor dedup tests** — new Robolectric CaptureIngestorTest with in-memory FakePendingCaptureDao (real SettingsRepository/DataStore toggle): toggle-off stores nothing, unparseable (OTP) stores nothing, first alert stored, same alert within ±2 min skipped, after window / different merchant / different amount stored. Ran with MoneyNotificationParserTest + CaptureSourcePolicyTest: BUILD SUCCESSFUL. No prod code change (Robolectric seam sufficed). Play-safe posture unchanged.

- **2026-12-10: Capture parser balance slice** — balance-only alerts with stray credit/debit cue words no longer fallback-capture the balance amount (first-amount-after-balance-cue binding; avl.bal/avl. bal variants). Added 4 fixtures (balance-only credit/debit cue rejected, long balance phrase before debit, Avl.Bal. before salary). MoneyNotificationParserTest 33/33 BUILD SUCCESSFUL. Play-safe unchanged (notification-only, no raw text stored).

- **2026-12-10: Request-alert rejection (parser)** — UPI collect/payment-request alerts (collect request, payment request, request received, request to pay/collect) now rejected pre-scan; no money moves until approved. Bare requested wording excluded so completed debits still capture (positive-control test). MoneyNotificationParserTest 37/37 green. Play-safe posture unchanged (notification-only, no raw text stored).

- **2026-12-10: parser fixtures — trailing balance + cashback** — added tests: balance amount after a debit/credit is ignored (never wins over the transaction amount), balance-sandwich (before+after balances around a debit) still picks the debit, cashback credited to wallet parses as INCOME. Test-only lock-in; parser logic unchanged this slice. MoneyNotificationParserTest 41/41 green. Play-safe posture unchanged.

- **2026-12-10: reversal-credit parser slice** — 'reversed'/'credited back' added to income cues and revers direction override in MoneyNotificationParser (INCOME even when alert mentions original debit). Fixtures: refundReversedCreditIsIncome, debitReversalAlertIsIncomeNotSpent. MoneyNotificationParserTest 43/43 GREEN (run with GRADLE_USER_HOME=D:\\buckwheat-gradle-home after C: disk-full; caches copied C->D). Play-safe capture unchanged.

- **2026-12-10: IMPS/NEFT debit direction slice** — bare neft/imps removed from income cues (they say nothing about direction); neft credit/imps credit added. IMPS/NEFT debits now SPENT. Merchant cleaning also cuts trailing verb/account phrases (debited from a/c...) so RAHUL SHARMA no longer bleeds. Fixtures: impsDebitIsSpent, neftDebitIsSpent, neftCreditWordIsIncome. 46/46 parser tests green. Play-safe posture unchanged.

- **2026-12-10: direction-verb parser slice** — 'auto-debit'/'auto debit'/'charged' added to spent cues and 'inward' to income cues (inward NEFT/IMPS = incoming even without 'credited'). Previously such alerts parsed null. 3 new fixtures (autoDebitTowardsIsSpent, cardChargedIsSpent, neftInwardIsIncome); MoneyNotificationParserTest 49/49 green. Play-safe posture unchanged (notification-only, sensitive/failed/request/balance pre-scan reject, no raw text stored).

- **2026-12-10: spent-on merchant slice** - 'Rs.1,200 spent on AMAZON on 05 Jan' previously fell back to the sender title as merchant; added a capitalized 'on' merchant pattern (after 'at') in the SPENT branch plus spentOnMerchant/paidViaUpiToMerchant fixtures. 51/51 parser tests green. Play-safe posture unchanged.

- **2026-12-10: chat drawer polish** — grouped drawer list under Pinned / Recent chats headers (DAO already sorts pinned first), moved pin emoji to leading element, localized overflow menu (pin/archive/rename/export) + rename dialog (Save), archived toggle chevron, drawer empty-state spacing. UI-only, behavior unchanged. :app:compileDebugKotlin BUILD SUCCESSFUL (2m4s).

- **2026-12-10: Pennywise UI slice 1 (onboarding profile)** — adapted Pennywise PROFILE-step + GreetingCard pattern: onboarding now asks optional name (local-only, feeds existing Settings > Profile DataStore field) and greeting shows 'Hello, <name>!' when set. Saved on Set-period/Restore exit; no permission/SMS step copied; core keyboard/cards/analytics unchanged. compileDebugKotlin passed (D gradle home).

- **2026-12-10: Pennywise UI slice 2 (empty state)** — added reusable base/EmptyState.kt adapted from PennyWiseEmptyState (tonal icon circle, headline, width-capped description, optional action/content slot, fade-in). Applied to AI chat empty state (ic_comment icon, local_ai_chat_empty_headline) keeping model banner + suggestion-chip routing unchanged. Behavior unchanged. compileDebugKotlin passed (D gradle home).

- **2026-12-10: Pennywise UI slice (error state)** — added base/ErrorState.kt (Pennywise ErrorState pattern: error-tinted icon, readable-width message, optional retry) and applied it to screenshot import ERROR stage; existing retry/manual-entry buttons kept. compileDebugKotlin GREEN (D: gradle home).

- **2026-12-10: Pennywise UI slice (drawer empty state)** — chat drawer empty list now uses shared base EmptyState (icon circle + headline) instead of plain text. compileDebugKotlin GREEN.

- **2026-12-10: Pennywise UI match slices (avatar/onboarding/chat)** — added base/ProfileAvatar.kt (initial-letter avatar, deterministic color from name hash, optional edit badge; Pennywise ProfileAvatar lesson, no expressive-shape dependency). Onboarding: 88dp avatar above greeting, updates live with name field. Chat: model-state pill under header title (Ready/AI off/Not downloaded/Loading/Unavailable from EngineState), assistant messages get ic_comment tonal identity tile, user bubbles get trailing profile-initial avatar (name from SettingsRepository flow). Play-safe unchanged; draft-confirm writes unchanged. compileDebugKotlin GREEN.

- **2026-12-10: Pennywise Settings/Profile match (UNCOMMITTED, Settings.kt dirty)** — SettingsSection restyled per SettingsGroupHeader lesson (titleSmall semibold onSurface, divider removed, accent reserved for actions). Profile section now Pennywise-style centered header: 88dp ProfileAvatar with edit badge (live from draft/name), headlineMedium centered name, profile_on_device pill; existing name field/draft logic untouched. compileDebugKotlin GREEN 23s. Left uncommitted: Settings.kt also contains other session's profile-flow fix + TryWidget/About search gating (13+/5-) — commit needs user go-ahead to include them.

- **2026-12-11: parser debited-for merchant slice** — SPENT merchant now extracted from 'debited for AMAZON PRIME' via capitalized-only for-pattern (digit/lowercase never match). Tests: RED 52/1 (merchant fell back to title Bank) -> GREEN 52/52 (19m5s). Lock-in: 'debited ... for 05 Jan' keeps title fallback. Play-safe unchanged. Note: this tracking-doc edit left UNCOMMITTED (file also carries concurrent-session edits).

- **2026-12-11: History empty state UI slice** — replaced bare no_spends text with shared base EmptyState (tonal icon circle, headline, width-capped description) in history/NoSpends.kt; added history_empty_headline/desc strings. compileDebugKotlin GREEN. Tracking doc left uncommitted (concurrent edits).

- **2026-12-11: DayCard header UI slice** — date label color primary -> onSurface (Pennywise SectionHeader lesson: semibold conveys hierarchy, accent reserved for actions). compileDebugKotlin GREEN. Tracking doc left uncommitted.

- **2026-12-11: Chat draft haptics UI slice** — Confirm haptic feedback on PendingDraftCard confirm button (Pennywise pattern); draft-confirm flow unchanged. compileDebugKotlin GREEN. Tracking doc left uncommitted.

- **2026-12-11: repo hygiene audit** — deleted disk junk (.idea/, .opencode/node_modules 26.8MB recreatable; only dep is type-only @opencode-ai/plugin import). Removed tracked server/ (4 crash logs only; settings.gradle includes only :app; deleted server/.kotlin logs with it). Untracked .track/ (16 agent-memory md) + gitignored it — kept on disk, compaction-fix plugin reads it at runtime. Streamlined docs: 18 dated/one-off files moved to docs/archive/ (via git mv), docs/ top now 4 live files + new docs/README.md index. Kept deliberately: .gradle/app/build caches (APK needed), .kilo worktree, .opencode tracked tooling (commands, skill, plugin), scripts/e2e (deliberate manual framework), fastlane/screenshots store assets, keystore/local.properties (required). Tests: 115 tracked test files; CI runs unit suite on push/PR, instrumentation manual (run-android-tests label); LocalLlmEngineSpikeTest kept (assumeTrue skips without pushed model); compileDebugUnitTestKotlin + compileDebugAndroidTestKotlin GREEN.

- **2026-12-11: repo hygiene + docs shape** — README dev Build & Run section; new CONTRIBUTING.md; promoted .track/ARCHITECTURE.md to docs/architecture.md (verify-versions preamble); new docs/testing.md (unit CI, manual instrumentation/spike, emulator smoke, scripts/e2e documented as kept manual tooling in docs/README); .editorconfig added; .gitignore tightened (*.bak, *~, *.orig, *.hprof); .github/dependabot.yml (gradle+actions weekly) + .github/CODEOWNERS. Docs-only/CI-config slice, no app code change.

- **2026-12-11: dependency slice 1 + workflow actions** — libs bumped (room 2.8.5, fragment 1.9.1, json 20260814, commonsCsv 1.14.1, spotless 8.9.0, ben-manes 0.67.0); hilt/dagger 2.61 deferred (needs AGP 9). Full unit suite GREEN. Workflow actions bumped (checkout v7, setup-java v6, setup-gradle v6, upload-artifact v7, action-gh-release v3), retention-days: 7 on all 10 artifact uploads, unit+android test summaries now render totals/failures on the run page (android previously checked a file its job never generated). All 565 artifacts + 839 runs deleted from GitHub (~9.1GB freed).
