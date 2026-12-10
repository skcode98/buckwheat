# Recent changes (last 4 days) — issue/gap tracking

Scope reviewed: commits `a2686758..4c7fdf08` (2026-12-06..2026-12-09) + uncommitted
fixes from the AI/Gemma/parser sessions. Status key: **Fixed** = code applied this
pass (not yet green-verified, see Verification), **Deferred** = tracked, not fixed here.

## Fixed

| # | Issue / gap | Fix | Files |
|---|-------------|-----|-------|
| 1 | AI: "not having proper data of application" — GENERAL answers lacked bounded app context; context pack dumped large payloads | Deterministic facts from real DB only (transactions/accounts/periods/goals/recurring): totals/counts/top-5 categories+merchants/10 recent + all-time fields, attached for GENERAL/TRANSACTION_SEARCH. Model paraphrases facts; NumberGuard blocks invented numbers | `agent/tools/AgentTools.kt`, `agent/AgentOrchestrator.kt` |
| 2 | AI slow: full-history loads + oversized prompt/history/output | Short history (4×220 chars), main output cap 256 tokens, facts cap 4200 chars (see #5), context recent via `getRecentNow(10)` | `AgentOrchestrator.kt`, `AgentTools.kt`, `data/dao/TransactionDao.kt` |
| 3 | `contextPack` still loaded ALL transactions (`getAllNow()`) every GENERAL question for balances/all-time totals | SQL aggregates: `countAllNow`, `sumByTypeNow`, `accountMoneyTotalsNow` (current) + `archivedAccountMoneyTotalsNow`; `AccountBalances.calculateFromTotals`; fakes updated. Same semantics (non-marker sums, count all rows, balances incl. archived) without full-table load | `TransactionDao.kt`, `BudgetPeriodDao.kt`, `accounts/AccountBalances.kt`, `AgentTools.kt`, fake DAOs (test + androidTest) |
| 4 | Gemma problems: `sha256=null` (no integrity check on gated download) + moving `main` URL | Verified via HF API 2026-12-09: file LFS sha `1325ae36…98be` matches pin, size 584417280. URL pinned to commit `a9bd85643f05cdb1e5cd5af7ba4e74b0e8210ca0`. HF-token/license flow unchanged | `agent/model/LocalModel.kt` |
| 5 | Prompt cap bug: `raw.take(4200) + '..."_truncated":true}'` produced **invalid JSON** mid-string | `PromptFactCap` structured shrink: trim largest arrays, then drop longest fields, rebuild valid JSONObject with `_truncated=true`; flag-only fallback | `agent/AgentOrchestrator.kt`, test `agent/PromptFactCapTest.kt` |
| 6 | **Compile blocker**: `XlsxReader.kt` lost its `package` line (root package) | Package restored | `statementimport/XlsxReader.kt` |
| 7 | XLSX: lexical sheet sort (`sheet10` < `sheet2`), hidden sheets leaked data, synthetic names, unsafe concat across differently-shaped sheets | Parse `xl/workbook.xml` + rels: workbook order + real names, skip `hidden`/`veryHidden`; numeric fallback sort; per-sheet `SheetTable` parse/merge in import path | `XlsxReader.kt`, `rememberImportStatement.kt` |
| 8 | CSV imports: comma-only splitter (European `;`, TSV dead-end); delimiter sniff counted delimiters **inside quotes** | `sniffDelimiter` (comma/`;`/tab/pipe) now quote-aware + `splitDelimited` | `statementimport/StatementParser.kt` |
| 9 | Header row not always row 0 (bank preamble); no picker | `headerRowCandidates` + `mappingForHeaderRow`, `ViewModel.setHeaderRow`, header-row dropdown in Advanced mapping | `StatementParser.kt`, `StatementImportViewModel.kt`, `StatementImportSheet.kt`, `strings.xml` |
| 10 | Repo junk (sqlite/backups/hs_err logs) polluting `git status` | `.gitignore` patterns added; junk files themselves left untouched | `.gitignore` |
| 11 | XLSX **1904 date system**: parser assumed 1900 serials only, mis-dating 1904 workbooks by ~4 years | `XlsxReader` reads `workbookPr date1904` from `xl/workbook.xml`, attaches to each `SheetTable`; `parseStatementDate(raw, excel1904)` uses 1904-01-01 epoch; threaded through `parseTable` + import path | `XlsxReader.kt`, `StatementParser.kt`, `rememberImportStatement.kt` |
| 12 | **Multi-sheet mapping dead-end**: mixed-sheet imports set `table/mapping=null`, bad sheet unfixable in UI | Per-sheet tables retained (`sheetTables`/`sheetDate1904` in state); Advanced mapping applies chosen mapping/header-row per sheet with `detectColumns` fallback where unusable; first-sheet mapping = current | `StatementImportViewModel.kt`, `StatementImportSheet.kt`, `rememberImportStatement.kt` |
| 13 | Settings search showed sections/rows even when filtered out (incomplete section-gating) | Appearance/Features/Data headers + theme/locale/round-values/app-lock, voice/bubble/category widget settings, backup row each `visible()`-gated on search text | `settings/Settings.kt` |
| 14 | No parity proof for SQL-aggregate balances (#3) | `AccountBalancesTest.calculateFromTotalsMatchesCalculate`: grouped totals (incl. TRANSFER, null-account→default, archived, marker excluded) == `calculate()` | `accounts/AccountBalancesTest.kt` |

New/added coverage: `PromptFactCapTest` (valid-JSON within budget, flag fallback),
`StatementParserTest` (TSV, quoted-commas-don't-hijack-`;`-sniff, earlier `;` + header-picker tests, `excel1904SerialUses1904Epoch`),
`XlsxRoundTripTest` (workbook order, hidden-sheet skip),
`AccountBalancesTest.calculateFromTotalsMatchesCalculate` (totals parity).
Still missing: true `AgentTools`/`ChatViewModel` integration test (needs fakes wiring).

## Deferred (tracked, NOT fixed in this pass)

- **Compose UI tests** + **baseline profile generation** (from `docs/deep-review-2026-12-09.md` deferred list; baseline profile needs macrobenchmark module + device).
- On-device Gemma download/chat + latency tuning of prompt caps (needs device + HF token; numbers 4×220 / 4200 chars / 256 tokens are estimates until measured).
- `docs/local-ai-agent-plan.md` / `docs/local-ai-agent-summary.md` still untracked — decide commit or ignore.
- Commit of this pass's changes pending green tests.

## Verification

- Gradle in this environment previously failed for **environmental** reasons only
  (corrupt `~/.gradle/caches/8.14.3/transforms/*/metadata.bin`; fresh-home wrapper
  download timeout) — no Kotlin compile result yet. Latest attempt (2026-12-10,
  fresh `GRADLE_USER_HOME` in TEMP): **disk full** — wrapper unzip failed
  "There is not enough space on the disk". Free TEMP/system disk space and clear
  the corrupt transforms cache before retrying. Re-run:
  `./gradlew :app:testDebugUnitTest --tests "com.danilkinkin.buckwheat.statementimport.*" --tests "com.danilkinkin.buckwheat.agent.*"`
- Still unverified on-device: Gemma HF-token download → load → chat latency/answers.
