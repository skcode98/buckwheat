# Documentation index

Live docs (kept current):

- `architecture.md` — stack, module map, data flows
- `testing.md` — unit/instrumentation/emulator/E2E testing guide
- `recent-improvements-tracking-2026-12-09.md` — slice-by-slice change log (source of truth for what shipped and when)
- `screenshot-import.md` — screenshot spend import design/behavior
- `remaining-work-and-phone-issues.md` — open work + on-device issues
- `deep-review-2026-12-09.md` — full app review (2026-12-09)

Archived under `archive/` (completed one-off plans, kept for history, not maintained):

- `archive/superpowers/plans|specs/` — dated design/implementation plans (app-lock, family-sync, bubble-voice, github-tests pipeline, budget self-heal)
- `archive/*-plan.md` — completed fix/feature plans (multi-account, statement import, local-AI chat fix, model selection, UI improvement, items 1-4, ...)
- `archive/emulator-test-2026-12-07.md` — early emulator test notes (superseded by `D:\buckwheat-testing\EMULATOR-BUILD-INFO.md`, machine-local)

Repo-root docs: `README.md` (project overview + build/run), `CONTRIBUTING.md` (setup + rules), `POLICY.md` (privacy policy).
Agent working memory lives in `.track/` (local-only, gitignored — read from disk by tooling, never committed).

Manual tooling (kept, not in CI):

- `scripts/e2e/run.ps1` (+ `start.bat`) — E2E UI script against an emulator; see `testing.md`. Deliberately kept as a local regression tool; delete only if the team agrees it is dead.
- `.opencode/` — local OpenCode tooling (commands, compaction-fix plugin, project skill), machine-local and gitignored, never committed.
