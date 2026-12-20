# Feature Request: Local AI borrow plan (pckt + Cashiro)

Status: proposed
Owner: unassigned
Scope: `agent/`, `:llm`, chat UI, local AI settings
Licensing constraints: Buckwheat GPL-3.0; pckt GPL-3.0 (Flutter/Dart); Cashiro AGPL-3.0 (Kotlin)

## Summary

Improve Buckwheat's local AI on three axes: faster answers, more reliable numbers, better chat UX. Borrow runtime policy from pckt and chat UX from Cashiro. Keep Buckwheat's guard-first answer path.

## Motivation

Buckwheat's local AI is safe but slower and rougher than the reference apps:

- CPU is the default backend; GPU is opt-in.
- No generation scheduler, no idle unload, fixed timeouts.
- No regenerate, no edit/resend, no token usage display.
- Error mapping exists for the five `UnavailableReason` values, but there is no retry affordance and no timeout-specific message.
- Context is 2048 by default, 4096 only in big-context mode.

pckt demonstrates the runtime patterns (device-aware model choice, priority scheduler, warm reuse, background policy, tool-result budgeting). Cashiro demonstrates the chat shell (persisted sessions, edit/resend, regenerate, token stats, friendly error mapping, GPU-first with CPU fallback). Both are references only; no code is copied.

## Current state (Buckwheat, verified in code)

- LiteRT-LM engine in `:llm` (`LocalLlmEngine`). CPU default; GPU explicit opt-in with CPU fallback on init failure.
- Models: Qwen3.5 0.8B (default, Apache-2.0, ~486 MB) and Gemma 3 1B (gated, ~584 MB). SHA-pinned HF URLs, license acceptance flow.
- Context cap: 2048 default, 4096 when big-context mode is on. Output 256 tokens (96 for smalltalk). Facts capped at 4200 chars. History 4 turns x 220 chars.
- Sampler: topK=40, topP=0.95, temperature 0.3 (0.0 classify, 0.1 smalltalk retry).
- A new `Conversation` is created per call and always closed (reuse leaks recurrent state on the current LiteRT-LM release).
- Answer pipeline: `IntentRouter` -> Room tools -> `FactSheet` -> model narrates -> `NumberGuard` -> chart spec built in Kotlin. No template fallback.
- Writes: draft -> confirm -> execute. `LocalPromptPrivacy` withholds comment and merchant labels from the local prompt.
- Chat: streaming, stop, drafts. No regenerate, no edit/resend, no token/context usage display.

## Implementation audit (2026-12-20)

Legend: **Present** = shipped and usable; **Partial** = some mechanism exists but the requested behavior is incomplete; **Missing** = not found in the app code.

Count for FR-1..FR-16: **2 present, 7 partial, 7 missing.** FR-17 is a plan, not implemented.

| FR | Status | Evidence (code / tests) | What already exists | What is still missing |
|---|---|---|---|---|
| FR-1 Regenerate | **Missing** (chat) | `app/src/main/java/com/danilkinkin/buckwheat/agent/settings/ChatViewModel.kt`, `ChatScreen.kt` | Streaming, Stop, drafts | No regenerate in chat. A regenerate action exists only in `AiInsightSheet` and `PatternsSheet`. |
| FR-2 Edit/resend | **Missing** | `ChatViewModel.kt`, `ChatScreen.kt` | Draft editing before send | No edit-after-send, no delete-following-messages, no resend. |
| FR-3 Token/context display | **Missing** | `ChatViewModel.kt`, `ChatScreen.kt` | Nothing | No prompt/output token estimate and no active context-cap display. |
| FR-4 Friendly errors | **Present (basic)** | `ChatViewModel.kt` (`UnavailableReason`), `ChatScreen.kt`, `res/values/strings.xml` (`chat_ai_unavailable_off`, `_not_downloaded`, `_not_ready`, `_failed`, `_rejected`) | Five reason codes mapped to friendly strings; no raw exception shown | No retry button and no timeout-specific message. |
| FR-5 Priority scheduler | **Partial** | `llm/src/main/java/com/danilkinkin/buckwheat/agent/engine/ModelSessionGate.kt`; `app/src/test/java/com/danilkinkin/buckwheat/agent/engine/ModelSessionGateTest.kt` | Single-slot `Mutex`, model-id check after acquiring the slot, cancellation does not stop the active request | No priority classes, no preemption, no queue. |
| FR-6 Idle unload | **Missing** | `llm/.../engine/LocalLlmEngine.kt` (`unload()`), `app/.../agent/settings/LocalAiViewModel.kt` | Manual unload on disable, model change, or settings actions | No idle timer and no reload-on-next-ask path. |
| FR-7 Scaled timeouts | **Missing** | `app/src/main/java/com/danilkinkin/buckwheat/agent/AgentOrchestrator.kt` (`MAIN_TIMEOUT_MS = 180_000`, `RETRY_TIMEOUT_MS = 90_000`, `CLASSIFY_TIMEOUT_MS = 60_000`) | Fixed per-stage caps with a failed-generation result, not a hung spinner | No base + per-GB formula and no background multiplier. |
| FR-8 Device-aware recommendation | **Partial** | `llm/.../model/DeviceSupport.kt`, `llm/.../model/LocalModel.kt`, `app/.../agent/settings/LocalAiSettingsScreen.kt` | Minimum gate (Android 11+, 5.5 GB RAM, 2 GB free), model metadata, manual model selection | No per-model recommendation, no storage formula (size x 1.1 + headroom), no backend-capability notes. |
| FR-9 Background policy | **Partial** | `app/src/main/java/com/danilkinkin/buckwheat/agent/insights/InsightsWorker.kt` | Weekly unique periodic work, battery-not-low constraint, exponential backoff, retry | No charging/Wi-Fi gate, no batch cap, no yield-to-chat. This worker runs the deterministic `InsightsEngine`, not model inference. |
| FR-10 Tool-result budgeting | **Partial** | `PromptFactCap` in `AgentOrchestrator.kt`; `PromptFactCapTest.kt` | Shrinks largest arrays, drops longest fields, protects totals, adds `_truncated`, falls back to totals-only valid JSON; facts 4200 chars, history 4x220, question 2000, system 8000 | No `*_formatted` twins and no explicit per-array cap configuration. |
| FR-11 Per-feature privacy | **Partial** | `app/.../di/SettingsRepository.kt` (`localAiEnabled`, `localAiModelId`, `localAiBackend`, `localAiWifiOnly`, `localAiLicenseAccepted`, `localAiBigContext`, `localAiInsightsEnabled`), `LocalAiSettingsScreen.kt` | Master toggle, Wi-Fi-only, backend, big-context, insights toggles; local-only copy | No per-feature "what leaves the device" table and no per-feature toggles. |
| FR-12 Amount-anchored import validation | **Partial** | `app/.../billbreakdown/ocr/BillAiJson.kt`; `NumberGuard` in `app/.../agent/tools/AnswerTemplates.kt` | Model amounts parsed, must be non-negative and below `MAX_AI_AMOUNT`, invalid records dropped; `NumberGuard` protects chat numbers | Import amounts are not required to appear literally in OCR text; no DB category validation in the import path. |
| FR-13 Conservative sampling | **Missing** | `llm/.../engine/LocalLlmEngine.kt` | Fixed topK=40, topP=0.95, temp 0.3 | No topK 10/20 option, no A/B, no measured decision. |
| FR-14 Download-state UI | **Present** | `app/.../agent/download/ModelDownloader.kt`, `LocalAiSettingsScreen.kt` | `AlreadyInstalled` / `Downloaded` / `Failed`, `.part` range resume, size + SHA-256 check, Wi-Fi gate, gated HF handling, progress %, waiting state, failed message, cancel, delete | No explicit "verifying" stage shown while the SHA check runs. |
| FR-15 `f32OnGpu` | **Missing** | `LocalLlmEngine.kt` | Backend AUTO/CPU/GPU | No precision option. |
| FR-16 Runtime tests | **Partial** | See test list below | Gate concurrency, model selection, catalog size, downloader, fact cap, number guard, draft validation, chart spec, DAO, intent router, prompt privacy, insights engine, markdown | No tests for scheduler priority (feature absent), idle unload, timeout scaling, model recommendation, regenerate/edit. |

### Test inventory (existing)

- `app/src/test/java/com/danilkinkin/buckwheat/agent/engine/ModelSessionGateTest.kt` - 2 tests: unload waits for generation cleanup; cancelled waiter does not stop the active request and a replacement is rejected.
- `agent/model/ModelSelectionTest.kt` - 3 tests.
- `agent/model/ModelCatalogForSizeTest.kt` - 2 tests.
- `agent/download/ModelDownloaderTest.kt` - 7 tests.
- `agent/PromptFactCapTest.kt` - 5 tests.
- `agent/tools/NumberGuardTest.kt` - 16 tests.
- `agent/settings/DraftValidationTest.kt` - 9 tests.
- `agent/chart/ChartSpecParserTest.kt` - 9 tests.
- `agent/data/AgentDaoTest.kt` - 4 tests.
- `agent/tools/IntentRouterTest.kt` - 4 tests.
- `agent/LocalPromptPrivacyTest.kt` - 2 tests.
- `agent/insights/InsightsEngineTest.kt` - 11 tests.
- `agent/settings/MarkdownLiteTest.kt` - 6 tests.
- `app/src/androidTest/java/com/danilkinkin/buckwheat/agent/LocalLlmEngineSpikeTest.kt` - device/emulator LiteRT spike.

## Model options measured (Hugging Face API, 2026-12-20)

Target device: **Pixel 7a, Tensor G2, 8 GB RAM**. Use generic LiteRT-LM files; the `Google_Tensor_G6` variants target a newer chip. `ekv2048` means a smaller KV cache, which is safer and faster on 8 GB. Weights size is not peak RAM; KV cache and runtime add overhead and must be measured on the phone.

| Model file | Weights | Verdict on Pixel 7a |
|---|---|---|
| `Qwen3.5-0.8B` (current) | 0.49 GB | Fastest, weakest. Baseline. |
| `LFM3-1.7B_mixed_int4_ekv2048.litertlm` | 1.44 GB | **Best speed/quality balance. Try first.** |
| `LFM3-1.7B_int4_gpu_ekv2048.litertlm` | 0.99 GB | Smallest 1.7B, GPU-only variant. |
| `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm` | 1.60 GB | Proven chat model, older. Cashiro family. Safe fallback. |
| `DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm` | 1.83 GB | Reasoning-heavy; slower, more tokens. Skip for quick answers. |
| `Ternary-Bonsai-2-2B_int4.litertlm` | 2.15 GB | Experimental 2B. Test only. |
| `gemma-4-E2B-it.litertlm` (generic) | 2.48 GB | Strong, more RAM. Use 2048 context. |
| `Spark-X2.5-4B_int4.litertlm` | 2.48 GB | Max quality, slowest. Experimental; may OOM under load. |
| `gemma-4-E4B-it.litertlm` | 3.49 GB | Not recommended: too little headroom on 8 GB. |
| `Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.litertlm` | 3.91 GB | No. |
| `Qwen2.5-1.5B-Instruct_multi-prefill-seq_f32_ekv4096.litertlm` | 6.18 GB | No. |

Metadata still required before any catalog entry: immutable HF commit, SHA-256, license, real context length, tool-calling support, measured peak RAM.

## Speed and reliability priority (2026-12-20)

The user's real complaint is **slow and wrong**, not "missing features". Ranked:

1. **Bigger model + device-aware pick (FR-8, FR-17).** 0.8B is the quality ceiling. On 8 GB, 1.5B-2B is the sweet spot; 4B is experimental.
2. **Guard-failure retry.** When `NumberGuard` rejects, retry once with "use only these numbers". Cheaper than losing the answer.
3. **Prefill trim.** Shorter system prompt, only relevant facts, 2 history turns. Every token is reprocessed on each call.
4. **Regenerate + edit/resend (FR-1, FR-2).** Turns a wrong answer into one tap.
5. **Lower factual sampling (FR-13).** topK 10-20, temp 0.2.
6. **GPU opt-in trial on the device.** CPU stays default; measure time-to-first-token.
7. **Idle unload / priority scheduler (FR-5, FR-6, FR-7)** only after measurement. They free memory and stop background contention; they do not make one chat faster.

Hard limit: `NumberGuard` can block a wrong number, but it cannot make a 0.8B model smarter on open-ended answers. Model choice and backend matter more than borrowing architecture.

## Revised implementation flow (2026-12-20)

This order supersedes the older "Suggested slices" ordering for the next round of work. Rule: fix **answer quality and model choice first**, then chat retry UX, then memory/scheduler. Do not start with the scheduler; it does not make one chat faster.

| Phase | Work | FRs | Main files | Exit criteria | Estimate |
|---|---|---|---|---|---|
| 0 | **Baseline measurement** on Pixel 7a: time-to-first-token, tokens/sec, peak RAM, wrong-answer rate, guard-rejection rate. No code. | - | - | Numbers recorded in this MD; if no phone is available, mark "emulator only, unverified". | 0.5 d |
| 1 | **Model options + device pick.** Add Qwen 2.5 1.5B and LFM3 1.7B with verified metadata. Recommend 1.7B on 8 GB, keep 0.8B below that. No auto-download. | FR-17, FR-8 | `llm/.../model/LocalModel.kt`, `DeviceSupport.kt`, `app/.../agent/settings/LocalAiSettingsScreen.kt`, `LocalAiViewModel.kt` | Four download entries visible; Pixel 7a recommends 1.7B; each entry has honest size/license/context/SHA. | 1-2 d |
| 2 | **Answer-quality loop.** Guard-failure retry with a constrained prompt; lower factual topK to 10-20; trim system prompt and history. Re-measure with Phase 0 script. | FR-13 (plus new guard-retry item) | `app/.../agent/AgentOrchestrator.kt`, `llm/.../engine/LocalLlmEngine.kt` | Wrong-number rejection rate and retry success recorded; no drop in useful answers. | 1-2 d |
| 3 | **Chat retry UX.** Regenerate, edit/resend, token/context estimate, retry affordance on retryable errors. | FR-1, FR-2, FR-3, FR-4 | `app/.../agent/settings/ChatViewModel.kt`, `ChatScreen.kt`, `res/values/strings.xml` | Unit tests for message replacement, delete-following, no orphan drafts; no duplicate user bubble. | 1-2 d |
| 4 | **Backend and memory.** GPU opt-in trial on the phone; idle unload; size-scaled timeouts. Priority scheduler only if background work actually contends. | FR-6, FR-7; FR-5 conditionally | `llm/.../engine/LocalLlmEngine.kt`, `ModelSessionGate.kt`, `app/.../agent/settings/LocalAiViewModel.kt`, `AgentOrchestrator.kt` | GPU result measured or clearly rejected; idle unload frees memory; timeout yields friendly error. | 1-2 d |
| 5 | **Import safety + tests.** Anchor model-read amounts to OCR text; validate categories against DB; add the missing runtime tests. | FR-12, FR-16 | `app/.../billbreakdown/ocr/BillAiJson.kt`, related parser tests | Mismatched amount is rejected, never "corrected"; tests cover the new paths. | 1 d |
| 6 | **Optional policy polish.** Background gating, per-feature privacy table, formatted tool-result twins, `f32OnGpu`. | FR-9, FR-10, FR-11, FR-15 | `InsightsWorker.kt`, `SettingsRepository.kt`, `LocalAiSettingsScreen.kt`, `AgentOrchestrator.kt`, `LocalLlmEngine.kt` | Only after Phases 0-5 show the core is fast and correct. | 2-4 d |

**Recommended first code slice: Phase 1 (FR-17 + FR-8).** It gives the biggest jump in answer quality and fastest perceived speed on 8 GB, with no concurrency risk.

**Dependencies and stop points:**
- Phase 1 blocks until each model's immutable commit, SHA-256, license, context length, and tool-calling support are verified. Never add a guessed value.
- After Phase 2, stop and compare against Phase 0. If quality did not improve, do not proceed to scheduler work; revisit model choice or prompt/fact selection.
- Phase 4 GPU is a trial, not a default. A GPU driver crash kills the process.
- Phase 6 is not required for the "slow and wrong" complaint.

Estimate is for one agent with compile + unit tests, no promise; the shared build queue and dirty working tree can extend it.

## Reference findings

### pckt (GPL-3.0, Flutter/Dart)

- Device-aware model recommendation: RAM floor, low-RAM penalty, storage headroom (size x 1.1 + 400 MB), SoC/NPU match, backend order NPU -> GPU (OpenCL) -> CPU, plain-language notes.
- Single-slot priority scheduler: interactive preempts background via an `onPreempt` hook; background yields to user.
- Idle unload after ~3 minutes frees 2-3 GB.
- Timeouts scale with model size: 60 s + 60 s/GB interactive, x2 background.
- Warm `OnDeviceRuntime`: keeps the LiteRT conversation and feeds only new messages so the phone does not re-prefill the transcript.
- Background AI policy: 6 h interval (30 min while charging), 3 batches per run, foreground only, resume later, backoff on provider error.
- Agent tool loop capped at 8 steps (4 on-device), with an extra "answer now" turn.
- Tool-result budgeting: `*_formatted` twins, row caps, never drop totals, `in_totals` flags.
- Amount-anchored validation: model amount must literally appear in source text; implausible cap; category names validated against the DB; low confidence flags review.
- AI may suggest a merchant rule but never lock it; user edits win.
- Per-feature privacy toggles with an explicit what-leaves-device table.
- `f32OnGpu` for Gemma 4 because half precision misreads digits from long prompts.
- Tests: model choice by RAM/chip/storage, scheduler priority/preemption, conversation reuse, provider wire formats.

### Cashiro (AGPL-3.0, Kotlin/Room)

- LiteRT-LM Android 0.13.1, Qwen 2.5; GPU (OpenCL) first with CPU fallback catching `Throwable`.
- Sampler topK=10, topP=0.95, temperature 0.3.
- Grounded system prompt assembled from DB context ("answer only from data, never invent numbers"), currency rules, history; reset conversation every turn (wipes KV cache) then send one combined prompt.
- 4096 max context, token estimation via `TokenUtils`.
- Chat UX: sessions persisted in Room, streaming partials, stop, edit message (deletes following messages and re-sends), regenerate, token/context stats, download states, friendly error mapping.
- No number post-check: correctness relies on the prompt.

## Requirements

### P0 - chat UX and runtime

#### FR-1 Regenerate answer
Add a regenerate action on the last assistant answer. Re-runs the same question through the same fact-sheet path.

Acceptance criteria:
- No duplicate user bubble.
- Old answer replaced; chart spec rebuilt, never reused.
- Cancelled run keeps the partial answer.
- No template fallback.

#### FR-2 Edit user message and resend
Editing a user message deletes the following messages and re-runs from the edited text.

Acceptance criteria:
- Confirmation before destructive delete.
- Drafts tied to deleted messages are cleaned up.
- Chart spec rebuilt.
- No orphan rows.

#### FR-3 Token/context usage display
Show estimated prompt and output tokens plus the active context cap (2048/4096) in chat.

Acceptance criteria:
- Clearly labeled as an estimate.
- No full prompt or DB text persisted for this.
- No user-visible numbers that are not real counts/estimates.

#### FR-4 Friendly error mapping
Map `UnavailableReason` and engine failures to short actionable text: AI off, model not downloaded, model not ready, load failed, answer rejected by number check, timeout.

Acceptance criteria:
- Raw exceptions never shown to the user.
- Retry affordance where the failure is retryable.
- Full diagnostics still logged internally.

#### FR-5 Single-slot scheduler with priority and preemption
One engine slot. Interactive chat has priority over insights/OCR/import background work. Background yields.

Acceptance criteria:
- No concurrent `generate` calls.
- Chat never starves.
- Cancelled jobs release the slot.
- No deadlock on exception or cancellation.
- Tests for priority, preemption, and release.

#### FR-6 Idle unload
Unload the engine after a configurable idle period (default ~3 min) and reload on the next ask.

Acceptance criteria:
- Never unload during generation.
- Engine state reflects Idle after unload.
- Next ask reloads cleanly.
- No lost conversation state.

#### FR-7 Size-scaled timeouts
Timeout = base + per-GB, doubled for background, replacing the fixed 180 s.

Acceptance criteria:
- Chat main timeout still 180 s at 1B (no regression).
- Classification and retry keep their shorter caps.
- Timeout yields a friendly error, not a hung spinner.

### P1 - quality and policy

#### FR-8 Device-aware model recommendation
Recommend a model using RAM floor, free storage (size x 1.1 + headroom), ABI, backend capability, with a plain-language reason.

Acceptance criteria:
- Weak device gets a warning, not a crash.
- No auto-download.
- Recommendation never overrides an explicit installed model.

#### FR-9 Background AI job policy
For insights, bill OCR and statement import: foreground-only or charging/Wi-Fi gate, batch cap, backoff, yield to chat.

Acceptance criteria:
- No background generation during active chat.
- Failures back off.
- No duplicate jobs.
- User-visible status when a job is deferred.

#### FR-10 Tool-result budgeting
Extend `PromptFactCap`: formatted twins, per-array caps, never drop protected totals, always valid JSON with `_truncated`.

Acceptance criteria:
- Unit tests for array shrink, protected totals, and fallback JSON.
- No raw JSON truncation.

#### FR-11 Per-feature privacy toggles
Explicit toggles plus a plain-language "what leaves the device" table per AI feature (chat, insights, OCR/cloud, statement import).

Acceptance criteria:
- Master toggle still gates everything.
- Cloud paths default off.
- Copy matches actual behavior.

#### FR-12 Amount-anchored validation for import/OCR parsers
Any model-read amount must literally appear in the OCR/source text. Implausible amounts capped. Category names validated against the DB. Low confidence flags review.

Acceptance criteria:
- Mismatch rejects the field; never silently "corrects".
- Per-parser tests with real-shaped samples.
- No raw OCR text persisted or logged.

#### FR-13 Conservative factual sampling
A/B topK 10 vs 40 and temperature 0.2-0.3 for factual turns; keep smalltalk settings separate.

Acceptance criteria:
- Measured on emulator/device.
- Decision documented by number accuracy and prose quality.
- Chosen values covered by a test or constant comment.

#### FR-14 Download-state UI
Per-model states: not downloaded, downloading %, verifying, installed, failed with retry, gated license needed.

Acceptance criteria:
- Resume and SHA verification preserved.
- No auto-download.
- Failed state never shows a fake progress.

#### FR-17 Four download options in the model catalog
Target catalog = four user-selectable models: the two current ones plus Cashiro's model family and the recommended 1.7B upgrade.

| # | Model | File / weights | Role |
|---|---|---|---|
| 1 | Qwen3.5 0.8B (current default) | 486 MB | Fast baseline |
| 2 | Gemma 3 1B (current, gated) | 584 MB | Alternative small model |
| 3 | Qwen 2.5 1.5B (Cashiro's model family) | `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm`, 1.60 GB | Reference parity with Cashiro |
| 4 | LFM3 1.7B (recommended) | `LFM3-1.7B_mixed_int4_ekv2048.litertlm`, 1.44 GB | Best speed/quality balance on 8 GB |

Notes:
- Cashiro's analysis says "Qwen 2.5"; exact variant is not verified. The Qwen 2.5 1.5B LiteRT file is the closest verified build; confirm parity before labeling it "Cashiro's model".
- Sizes from the Hugging Face API on 2026-12-20. Peak RAM must be measured on Pixel 7a; do not invent `peakMemoryBytes`.
- Before adding to `ModelCatalog`: pin immutable HF commit, compute/verify SHA-256, record license, context length, and tool-calling support.
- LFM3 license is tagged `other` on Hugging Face; read terms before shipping.
- All four are optional downloads. No auto-download. Device-aware recommendation (FR-8) suggests LFM3 1.7B on 8 GB RAM, Qwen 0.8B below that.

Acceptance criteria:
- Four entries visible with honest size/license/context.
- Unverified models are not silently marked recommended.
- Each entry passes integrity check or fails visibly.
- Pixel 7a measurement recorded for time-to-first-token, tokens/sec, peak RAM.

### P2

#### FR-15 `f32OnGpu` option
Expose full-precision GPU option if GPU ever becomes default, for digit accuracy.

Acceptance criteria: only shown when GPU is selected; documented tradeoff (memory/speed).

#### FR-16 Runtime tests
Tests for scheduler priority/preemption, idle unload, timeout scaling, model recommendation, regenerate/edit state.

Acceptance criteria: deterministic fakes; no emulator required except where LiteRT is exercised.

## Non-goals

- Warm conversation reuse until the recurrent-state leak is fixed. Keep per-call conversations.
- GPU-first default. A GPU driver crash kills the process.
- Prompt-only grounding without `NumberGuard`.
- Copying pckt or Cashiro code. Cashiro is AGPL-3.0: ideas only. pckt is GPL-3.0 Dart: ideas only; any ported logic keeps GPL obligations and needs attribution.
- New permissions, dependencies, or navigation restructure without explicit approval.
- Cloud AI provider changes.

## Risks

- Scheduler deadlock or starvation; unload racing an active generation.
- Token estimate drift from the real tokenizer.
- Error mapping hiding useful diagnostics (log internally, friendly text externally).
- Lower topK hurting prose.
- Regenerate/edit producing duplicate or orphan messages.
- Background policy making insights feel broken if too strict.
- Device recommendation disagreeing with user choice.

## Suggested slices

1. FR-1, FR-2, FR-3, FR-4 - chat UX, no engine change.
2. FR-5, FR-6, FR-7 - runtime scheduler.
3. FR-8, FR-14 - model management.
4. FR-9, FR-10, FR-11 - policy, prompt budget, privacy.
5. FR-12, FR-13, FR-15, FR-16 - quality and tests.

Each slice: test-first where logic exists, compile+targeted tests, MASTER.md note, pathspec-verified commit.

## Success metrics

- No answer with an unverified number reaches the user.
- Time-to-first-token improves on repeat asks and memory is freed when idle.
- Fewer retyped questions (regenerate/edit used).
- Zero scheduler races in tests; zero concurrent generations.
- No AGPL code copied; pckt provenance noted where ideas are ported.
