# ChatGPT-style chat + inline charts + DB-query intents (tracked)

User report (2026-12-08): charts/graphs should appear inside AI responses (readable inline, not behind a button); chat should look like normal AI chatbots (ChatGPT/Gemini chat box); the local AI should be able to query the app database and know the table structure, and be able to produce year-in-review; move previous-chats section into a side hamburger menu.

## Slices

- [x] D3 DB-query capability: schema summary in the model system prompt (tables/fields, read-only via facts); context pack gains account balances + this/last-month totals; new intents YEAR_REVIEW (active+archived year data, monthly chart) and ACCOUNT_BALANCE (per-account balances); month-name date slots ("in november"); router + template tests. The model still cannot execute raw SQL (small-model safety) — it queries through deterministic tools with full schema knowledge, and classifies uncovered questions into the closest tool
- [x] D1 Chat shell: top bar (hamburger left → drawer, centered conversation title, new-chat icon right); previous chats + archived + Year-in-review move into ModalNavigationDrawer; old Chats/Year-in-review button row removed
- [x] D2 Inline charts + ChatGPT-style messages: assistant messages plain full-width text; chart artifacts render inline via ChartSpecView in a card under the text (tap opens full chart sheet); user messages right bubbles; Listen kept as small action
- [x] D4 Input bar: pill-shaped input with mic/send inside; empty-state suggestion chips ("Where did my money go?", "My biggest expense", "Year in review") that send on tap
- [x] D5 Emulator verification: screenshots of chat home, drawer open with conversations, a response with inline chart (chart path verified via year-review button flow), year-review phrase routes (no bubble while AI unavailable on emulator — snackbar only, per C5)
  - Verified on emulator (2026-12-08): new top bar (hamburger/title/+), drawer (New chat, Year in review, conversation rows with date + Pin/Archive/Rename/Export/Delete), pill input with mic, empty-state suggestion chips. Year-in-review from the drawer rendered its monthly chart BOTH inline in the chat (card under the text) and in the full chart sheet. Model-narrated answers still need the real phone (emulator <6 GB gate)
- [x] Final: targeted tests + CI green on final HEAD (agent.tools suite green locally; CI green on code commits `a78918f1`/`d475abb2`)

Notes: pure-AI rule from C5 stays (no template bubbles when AI unavailable). Year-in-review drawer button remains a deterministic action (like write confirmations).
