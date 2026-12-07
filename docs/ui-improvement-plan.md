# UI improvement plan — implemented features (tracked)

Baseline: `b74e00cd` (all Items 1–4 + emulator fixes done, CI green). Visual polish only — no behavior/state changes, reuse existing strings where possible. Each slice: implement → compile → emulator spot-check (screenshot) → targeted tests if logic touched → commit → push → CI watch.

## Slice A — Chat sheet (`agent/settings/ChatScreen.kt`) — `32972041`
Problems (emulator pass): header Row squeezes title to "AI as…"; insights are bare text lines; confirm card fields stack full-width.
- [x] Header restructure: title + New chat on row 1; Chats / Year-in-review as small outlined buttons on row 2 (horizontally scrollable); role chips row unchanged
- [x] Insights block wrapped in a tonal Surface card (title + lines, 12dp padding)
- [x] Confirm card compacted: Amount + Date side-by-side row, Description full width, category chips, buttons end-aligned
- [x] Keep: weighted LazyColumn + imePadding + auto-scroll (do not regress fixes 3/4)

## Slice B — Local AI settings (`agent/settings/LocalAiSettingsScreen.kt`) — `a879ac40`
Problems: model rows are flat text+TextButton lines; unsupported warning is bare red text; storage is a plain line; disclaimer bare text.
- [x] Model entries as bordered Surface cards (selected = primary border), name/meta/status/action inside, progress bar full-width when downloading (logic unchanged)
- [x] Unsupported-device warning in errorContainer tonal card
- [x] Backend radio rows fully clickable
- [x] Storage: progress bar (installed / catalog total) when > 0, text kept
- [x] Disclaimer in tonal Surface card

## Slice C — Accounts / Pending / Import + bulk bar — `713bb9f5`
- [x] `AccountsSheet`: form hidden behind explicit "Add account" button (and on row tap for edit); form inside tonal card; Save/Cancel collapses it
- [x] `PendingCapturesSheet`: each capture a tonal card, buttons end-aligned; empty state kept
- [x] `StatementImportSheet`: dividers between preview rows; income amounts in primary color
- [x] Bulk bar (`History.kt`): leading icons (label for Category, delete for Delete) in bar buttons; keep `statusBarsPadding()`

## Final
- [x] Full `testDebugUnitTest` (via CI) green on final HEAD — Build `47773336059`, Tests `47773336112` on `319ff71d`
- [x] Emulator screenshots spot-checked per slice
- [x] Record slice SHAs below — A `32972041`, B `a879ac40`, C `713bb9f5`, plan ticks `319ff71d`
