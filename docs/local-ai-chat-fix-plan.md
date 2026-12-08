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
- [ ] C4 Emulator verification: chat screenshot shows no banner/insights/filters; ask "where did my money go" and "how much did I spend at <merchant in data>" and "biggest expense" — factual answers via templates (model not downloadable on emulator, noted)
- [ ] Final: targeted tests + CI green on final HEAD

Note: when the model is off/not downloaded the deterministic template answer remains the only possible reply (there is no model to narrate) — but no banner/preamble is shown anymore. With the model downloaded and enabled, answers are model-narrated over the same fact sheet + context pack.
