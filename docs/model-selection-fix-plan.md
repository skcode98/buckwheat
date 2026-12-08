# Selected-model fallback fixes (tracked)

User screenshot (2026-12-08): Qwen shows Downloaded, but Gemma (not downloaded, 401-gated) is the selected model and the old 401 error stays on screen. Chat therefore tries to load Gemma and never answers, even though a usable model is installed.

## Root causes

- `downloadModel()` persists the new selection before enqueueing; when the download fails (Gemma 401), selection stays on the undownloaded model forever.
- `loadEngineIfNeeded()` only ever loads the selected model; if it isn't installed it gives up (NotDownloaded) even when another model is.
- Failed download text is never cleared on model switch; the Enable-toggle description still says deterministic answers work in chat (removed in C5).

## Slices

- [x] G1 Engine load fallback: prefer selected model, else any installed model (pure `resolveModelToLoad` helper + unit tests)
- [x] G2 Download-failure selection restore: on failure, if the previously selected model is installed, restore it; `selectModel()` clears stale Failed state
- [x] G3 Fix enable-toggle description string (no deterministic chat answers anymore)
- [x] G4 Rebuild release APK with F + G fixes; CI green check (local tests green; release build verified)
