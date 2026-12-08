# Local AI chat cleanup + DB context (tracked)

User report (2026-12-08): local AI chat looks bad. Remove the pre-recorded offline message, remove the summary at the top of chat, remove the User/Assistant filter (not needed), and the model must have context/database access so it can actually answer questions.

## Root causes

- Chat top carries three clutter blocks: role-filter chips (All/User/Assistant), the AI-state banner ("Local AI model is off… / not downloaded…"), and the "Insights for you" summary card. All three are being removed from the chat UI per user instruction.
- The model only ever saw the single-intent FactSheet (e.g. GENERAL questions got budget-status facts only), so general questions ("where did my money go?", "how much at Amazon?") could not be answered from data even with the model loaded. Fix: attach a bounded DB context pack (period totals, last-30d categories/merchants/income, recent transactions, forecast) to every narration fact sheet. Numbers still come from Kotlin; NumberGuard already walks nested JSON, so context numbers are allowed and invented numbers still fall back.
- Router gaps: no biggest-expense intent; "how much did I spend at <merchant>" fell through to overall spend summary; "where did my money go" had no route.

## Slices

- [x] C1 Chat declutter: remove role-filter chips, AI-state banner, insights summary card from ChatScreen (messages now unfiltered); engine pre-warm on open kept
- [x] C2 DB context pack: `AgentTools` attaches a `context` object (period budget/spent/remaining, last-30d spend+income totals, top categories, top merchants, recent 10 transactions, period forecast) to every non-write-action FactSheet; unit test that guard accepts context numbers and templates still render
- [x] C3 Router/tools: BIGGEST_EXPENSE intent + template; merchant-spend questions ("spend at/on X") route to TRANSACTION_SEARCH with matched total; "where did my money go" → category breakdown; router unit tests
- [x] C4 Emulator verification: chat screenshot shows no banner/insights/filters; ask "where did my money go" and "how much did I spend at <merchant in data>" and "biggest expense" — factual answers via templates (model not downloadable on emulator, noted)
  - Verified on emulator (2026-12-08): chat screenshot confirms no role chips, no AI-state banner, no insights card. "where did my money go" routed to category breakdown (range clamped to the restored backup's expired period on emulator). "how much did I spend at coffee" routed to merchant search and answered with matches + total. That first total summed only the capped 50-row page — fixed with a SQL SUM over all matches (unit/compile verified; emulator re-check blocked by a degraded emulator restore ANR, unrelated to this change). BIGGEST_EXPENSE routing/template covered by unit tests. Model-narrated answers need the real phone (emulator <6 GB gate blocks model download/load, as before)
- [x] C5 Pure AI chat (user: no answer at all when AI off/not working): template fallback removed from AgentOrchestrator — off/not-downloaded/not-ready/failed/guard-rejected turns emit `Unavailable` and write NO assistant message (transient snackbar outside chat only); error bubbles removed from ChatViewModel. Write-action confirmations (add/delete drafts) unchanged — they are user-commanded transactions, not answers. Emulator-verified: sent "where did my money go" with Gemma selected but not downloaded — user message saved, NO assistant row inserted after it (DB id sequence ends at the USER row)
- [ ] Final: targeted tests + CI green on final HEAD

Note (updated by C5): when the model is off/not downloaded/fails, chat now produces NO assistant answer at all (transient snackbar outside chat only). Only model-generated, number-guarded answers become chat bubbles.
