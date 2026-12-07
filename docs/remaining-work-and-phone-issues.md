# Remaining work + phone issues (saved 2026-12-07)

App state at save time: HEAD after `5bd56bab`. Items 1–4, emulator fixes 1–8, UI polish A–C, improvement slices S1–S11 all implemented, committed and pushed. CI watched green up to `319ff71d` (UI polish); S1–S11 commits pushed after that need a final CI check on the newest HEAD (see Pending below).

## A. Phone issues reported by user (PRIORITY — fix these first)

Tested on user's real phone with sideloaded debug APK (~150 MB):

1. **AI model download does not start** (Qwen default).
   - Symptoms: tapping Download in On-device AI settings → nothing happens / no progress.
   - Suspects to verify in code: `LocalAiViewModel.downloadSelected()` enqueue path, WorkManager worker constraints (Wi-Fi-only default ON + metered connection?), catalog URL validity, device-supported gate (RAM/storage check) silently blocking.
2. **Gemma download crashes the app on license accept.**
   - Symptoms: tap Download Gemma → terms dialog → Accept → app crashes/closes immediately. Crash also prevents cancelling (the app is already closed after accept).
   - Suspects: exception in acceptLicense/selectModel/downloadSelected path (e.g. WorkManager enqueue with bad params, file paths, license state), process death from native LiteRT load attempt.
   - Must-fix: reproduce on emulator (logcat stack trace), fix root cause, and make failures non-fatal (snackbar error, no crash — download enqueue must never crash UI).
3. **Chat only sends predefined (templated) replies — user wants real AI answers when model is present.**
   - By design: without a downloaded model, deterministic templates answer (numbers always from Kotlin). With model downloaded + enabled, template prose should be replaced by model narration over the same fact sheet (NumberGuard post-check).
   - Fix path: make download actually work (issues A1/A2), then verify on emulator/phone: model loads, chat answer uses model prose when engine ready, falls back to template on any failure (never blank/crash). Also surface engine state clearly in chat (already: "Local AI model is off…" banner).
4. **APK size ~150 MB too big.**
   - Cause: LiteRT-LM native libs for multiple ABIs + ML Kit. Measure APK composition (`apkanalyzer` / zip listing per-ABI .so sizes).
   - Fix options: ABI splits for release (AAB preferred), or `abiFilters` arm64-v8a only for sideload builds; check dex size contributors.
5. **Google Play Protect blocks install.**
   - Likely: debug-signed APK + sensitive permissions (RECORD_AUDIO, SYSTEM_ALERT_WINDOW, FOREGROUND_SERVICE_MICROPHONE, notifications listener). Play Protect flags debug-signed sideloads.
   - Mitigation: release-signed build (keystore.properties already supported in `app/build.gradle.kts`), document "install anyway" steps, audit/remove unused permissions. Cannot fully suppress Play Protect for debug sideloads — release signing is the real fix.
6. **Home/editor cluttered** (front page + keyboard area).
   - Symptoms: "Safe today" row (S5), account chips (Item 2), category/tag rows crowd the editor.
   - Fix plan: integrate Safe-today into the "For today" pill as a subtitle (remove standalone row), hide AccountSelector when only one account exists, tighten spacings. Verify via emulator screenshot hierarchy.

## B. Pending verifications (improvement plan leftovers)

- [ ] CI watch on final HEAD (S6–S11 commits): Build APK + Tests both green (`f8b63319`..`5bd56bab` range; `b1bd73c0` S5 was mid-run when work continued)
- [ ] Chat category-delta recheck after window fix (`5bd56bab`): ask "why is my food spending higher" → expect down-vs-previous (archived Dec food 1750 vs current 500). Sends were made; answer not yet read from DB (`agent_messages` id ≥16)
- [ ] Transfer submit e2e: form renders (verified), submit path blocked by sheet-scroll automation on emulator — needs manual/device tap-through (Cash→Wallet2, check balances + History "Cash → Wallet2" label)
- [ ] Bulk-undo snackbar e2e (delete → Undo tap): logic unit-tested, snackbar tap raced on emulator twice
- [ ] Second-account assignment + archive dialog e2e (create verified; archive not driven)
- [ ] PDF salary-row routing recheck e2e (unit test added; emulator preview not re-run after income-word fix)
- [ ] Auto-export PDF/XLSX companions e2e (needs period finish; code path mirrors CSV which is verified)
- [ ] Recurring suggestions UI with real monthly data (detector unit-tested; UI section needs ≥3 monthly spends seeded)
- [ ] Baseline profile generation (S11 deferred): run `:baselineprofile` generator on a real device, commit `app/src/main/baselineProfiles/`
- [ ] Voice input + model inference on real phone (emulator: Soda pack error 13 / 4 GB < 6 GB gate)

## C. Known limitations (accepted, documented in code)

- PDF statement import is best-effort OCR line parsing (preview screen is the safety net); unsigned single-amount lines default to SPENT unless income words present.
- Insight "daily average" = active-days average; weekly pace still assumes 30-day period length ("about" wording).
- Fresh-install accounts: seeded Cash (migration + onCreate callback); legacy null-account rows resolve to lowest-id account.

## D. Phone-fix slices (root causes found in code, 2026-12-07)

Verified externally: Qwen URL = public 302→200, content-length 486,539,264 (matches catalog), Range supported. Gemma URL = **401 gated** — anonymous in-app download can never succeed; only browser download with HF token + SAF import works.

- [x] P1 Download path: race fix (select/accept/download were 3 async calls; `downloadSelected()` read stale uiState → wrong model enqueued / license check on stale state), crash-proof enqueue (all in one caught coroutine; `UUID.fromString("saf-import")` crash on Cancel fixed), drop `batteryNotLow` constraint (silent 0% forever), ENQUEUED/BLOCKED now shows “Waiting to start…” instead of 0%, HTTP 401/403/404 fail-fast with Import-file instructions (5xx still retries), worker exceptions retry-then-fail instead of crashing. Emulator-verified: Gemma license Accept no longer crashes (error text shown, app alive)
- [x] P2 Clutter: Safe-today folded into the date-pill row (standalone row removed), AccountSelector hidden when only one account exists. Emulator screenshot verified
- [x] P3 Chat honesty: banner for enabled-but-not-downloaded / loading / load-error states (today only “model off” shows); stop re-trying a failed engine load on every message (120 s cooldown). Emulator-verified not-downloaded banner
- [x] P4 APK size: ABI splits — debug arm64 146.6 MB → 86.5 MB; **release arm64 = 40.4 MB** (minified, signed with the repo-local `keystore.properties` key). CI uploads all per-ABI APKs. Also fixed release build blockers: `lintVitalRelease` failed on WorkManagerInitializer conflict (removed in manifest — on-demand init) and 11 locale strings missing defaults (added)
- [x] P5 Play Protect: cannot be fixed for debug-signed sideloads in code — the fix is installing the **release** APK above (user-keystore signed, verified launches) instead of the CI debug artifact; if Play Protect still warns, tap “More details” → “Install anyway”. CI debug artifacts remain debug-signed by design
