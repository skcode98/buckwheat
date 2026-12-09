# Deep Review — last 3-4 din ki development (7-9 Dec 2026)

> **Status update (9 Dec, later):** User decisions mile aur neeche wale R1-R7 slices implement ho gaye hain:
> R1 data safety (DB v23 marker flag, import INCOME routing) `00f015a2` · R2 engine mutex/load-await/stale-Ready/classifier allowlist/prefix salvage `4d2726c2` · R3 delete confirm card + undo stack + money parser `90c46a6e` · R4 router word-boundary/priority `73fbf681` · R5 context restriction/compare-archived/guard label maps/follow-up inheritance `a64e95ce` · download lifecycle + accounts recheck + drawer redesign `401ddbb5`, `b2421a0b` · core fixes (date pill, async history, snackbar queue, bulk tx, backup rollback, insights pace, day-31 clamp) `e26340dc`, `019234ee` · CI signed release job + secrets `9918311c`.
> Decisions applied: template jawab NAHI (pure AI), Hinglish nahi, multi-account default OFF, Gemma card rahega (HF token flow), delete confirm YES, insights notification-only (chat dead compute removed), CI secrets safe tarike se set, editor chips rahenge.
> Deferred (abhi baaki): Settings search section-gating pura, XLSX per-sheet parser v3 (delimiter sniff/header-row picker), prompt token hard-cap, Gemma SHA pin, compose UI tests, baseline profile generation.
> Emulator par naya visual pass is session me environment (disk) issues ki wajah se adhoora raha — code compile + targeted tests + CI se verify hai; phone par visual confirm hoga.

Review date: 2026-12-09. Scope: 57 commits (7 Dec ki sham se 9 Dec tak) — Items 1-4, emulator fixes, UI polish A-C, S1-S11, P1-P5 phone fixes, statement-import fixes B1-B8, chat declutter/context pack, pure-AI chat, ChatGPT-style chat, model-selection fallback, HF token, multi-account toggle + improvements.

**Ye sirf review hai. Kuch fix nahi kiya gaya.** Baad me kaam karenge to is file se slices banenge.

Method: 3 parallel deep code reviews (AI chat, import+accounts, core UI/backup/build) + main findings ka khud spot-verification (`file:line` ke saath). Marked: **[verify]** = maine khud code padh ke confirm kiya.

Files checked: ChatScreen (774 lines), AgentTools (781), SpendsRepository (921), ChatViewModel, Orchestrator, Router, NumberGuard, Engine, Downloader, StatementParser, import VMs/sheets, accounts (entity/DAO/balances/selector/wallet/sheet), History/DayCard, backup/crypto, insights/worker, recurring, build.gradle + CI workflows. Test tree: 96 unit test files, 351 main Kotlin files.

---

## Verdict in short

Foundation solid hai: pure-logic tests achhe hain (96 files), CI green hai, backup crypto sahi bana hai, migration additive hai. Lekin **3 P0 (data-loss/corruption risk) hain** jo turant dhyaan maangte hain, aur kuch P1 jo AI chat ko phone par "kharab" feel karate hain (jo aapne screenshot me dikhaya tha, uski jadein yahin hain). UI complex ho gaya hai sections me — khaas karke editor stack aur settings — lekin chat ab saaf hai. Sabse bada gap: **stateful code (ChatViewModel, Orchestrator, AgentTools, downloader lifecycle) ke tests bilkul nahi hain** — isiliye har fix ke baad naya edge-case bug milta raha (401, stale model, greeting loop...).

| Severity | Count | Matlab |
|---|---|---|
| P0 | 3 | Data ud sakta hai / galat delete / native crash risk |
| P1 | ~30 | Wrong jawab, stuck state, invisible bug |
| P2 | ~40 | Polish, complexity, a11y, dead code |

---

## P0 — pehle ye fix hone chahiye (data safety)

### P0-1. Budget edit karne se imported INCOME (salary) delete/overwrite ho jayega **[verify]**
- `di/SpendsRepository.kt:355-357` — `setBudget()` saari `INCOME` rows delete kar deta hai. Comment kehta hai "only marker rows", lekin code `filter { type == INCOME }` hai — **koi marker-filter nahi**.
- `di/SpendsRepository.kt:471-474` — `changeBudget()` saari active `INCOME` rows ki value `newBudget` se **overwrite** kar deta hai.
- Budget marker bhi plain `INCOME` row hai (`:358-364`, comment blank, account null) — asal salary se alag pehchana nahi ja sakta.
- **Asar:** Statement import ke baad user Wallet me budget edit kare → imported salary ya to delete, ya budget amount me badal jayegi. Aur ye rows History me dikhti bhi nahi (History sirf SPENT dikhata hai), to recover karna mushkil.
- **Fix:** Marker ko alag pehchan do (`isBudgetMarker` flag ya naya type), sirf wahi rows delete/update hon; purani rows signature se migrate karo. Tab tak imported INCOME ko marker-filter se bacha ke rakho (comment blank + date == period start + value == old budget exact match par hi delete).

### P0-2. "Delete last" galat transaction delete kar sakta hai; dusra delete pehla undo kha jata hai **[verify]**
- `agent/settings/ChatViewModel.kt:306-332` — "delete last/that spend" par newest SPENT globally delete hota hai (date max). "delete **that** spend" (jo chat me discuss hua) aur "delete last **transaction**" (jo INCOME ho sakta hai) dono ka target wahi newest spend hota hai — chupchaap, bina confirm.
- Undo ek hi slot me hai (`:142-143`) — dusra delete pehle wale deleted ka undo overwrite kar deta hai, pehla transaction waapas nahi aa sakta.
- **Fix:** Delete se pehle confirm card dikhao (add-draft jaisa: date/amount/comment likha hua, user tap kare tab delete). "that" ko last cited transaction se resolve karo. Undo ko list/stack banao.

### P0-3. AI engine singleton par koi lock nahi — concurrent load/unload native engine band kar sakta hai **[verify: no Mutex/synchronized/Volatile in file]**
- `agent/engine/LocalLlmEngine.kt:66-69` plain vars; `load()` check-then-act (`:86`), `unload()` settings toggles se Default dispatcher par, chat generation usi engine ko use karte hue. Settings me backend/model change generation ke beech me engine close kar sakta hai → native use-after-close risk; do concurrent loads ek engine leak kar sakte hain (kabhi close nahi hota → memory).
- **Fix:** `Mutex` se load/unload/generate lifecycle serialize karo; unload pehle active generation cancel+join kare; `activeConversation` ko `@Volatile`.

---

## P1 — AI chat aur model (sabse zyada problems yahin hain)

### Engine loading / model selection
1. **Chat kholte hi sawal bhejne par turant fail:** prewarm load chal raha ho to `loadEngineIfNeeded` turant return karta hai, orchestrator `MODEL_NOT_READY` de deta hai. Suggestion dabate hi error snackbar aayega. **Fix:** `Ready/Error` tak await karo (timeout ke saath). (`ChatViewModel.kt:559-560`, `AgentOrchestrator.kt:97-99`)
2. **Purana `Ready` model chipka rehta hai:** koi bhi model Ready ho to naya load nahi hota; Gemma download hone ke baad bhi Qwen chalta rahega jab tak app restart na ho. Conversation me galat model id save hoti hai (selected wali, asal wali nahi). **Fix:** desired model pehle compute karo, match na ho to reload; `Ready.modelId` save karo. (`ChatViewModel.kt:372-375`)
3. **Intent classifier write-intents de sakta hai:** model `ADD_TRANSACTION/DELETE_LAST` bol de to tools budget-facts de dete hain aur model bakwaas narrate karta hai. Multiple keys aaye to enum order jeet-ta hai ("not BUDGET_STATUS, it's SPEND_SUMMARY" → BUDGET_STATUS). **Fix:** classifier allowlist sirf read intents, exact single-key match, temp ~0. (`AgentOrchestrator.kt:162-180`, `IntentRouter.kt:59-64`)
4. **Stream hue sahi sentences gayab ho jate hain:** full text guard fail → poora jawab `Unavailable`, user dekhta hai beech me jawab disappear. **Fix:** agar `validatedPrefix` non-empty hai to wahi Final bhej do. (`AgentOrchestrator.kt:134-140`)
5. **Follow-up sawalon ka context nahi:** "what about last month?" / "and at Amazon?" par slots sirf current text se aate hain → galat period ke facts. **Fix:** pichle turn ka routed intent+slots inherit karo. (`IntentRouter.kt:66-70`)
6. **Stop dabane par partial answer kabhi save hota hai kabhi nahi:** `CancellationException` ke baad suspend insert bina `NonCancellable` guard ke — insert khud cancel ho sakta hai. **Fix:** `withContext(NonCancellable)`. (`ChatViewModel.kt:380-392`)

### Prompt / context (chhote model ke liye)
7. **Prompt size control hi nahi hai:** 50-row facts + context pack + schema essay + 6×500 char history, Gemma cap 1280 tokens, default 2048. Truncation silent hoga (shayad facts hii kat jayenge). Duplicate totals (budget facts + context) dhyaan baanttete hain. **Fix:** budget bandho — intent facts > context > history priority; rows cap per intent; context pack sirf GENERAL/search type intents par. (`AgentOrchestrator.kt:209-235`, `AgentTools.kt:513-515`)
8. **History me cancelled/failed turns bhi prompt me jate hain:** aadhe answers model ke liye "sach" ban jate hain; non-consecutive duplicate answers dedupe se bach jate hain (wahi copy-loop jo screenshot me dikha tha). **Fix:** sirf `DONE` lo, global dedupe, dedupe pehle phir takeLast. (`ChatViewModel.kt:269`)
9. **Greeting path brittle hai:** "hi there", "hello good morning", "namaste ji" regex miss karke finance path me ghus jate hain; greeting jawab me agar model kuch digit bol de ("your 3 accounts") to guard poora turn reject kar deta hai. **Fix:** pehla token greeting-set me ho to conversational; ek retry "no digits" instruction ke saath.

### NumberGuard gaps
10. **Context numbers se galat label pass ho jata hai:** SPEND_SUMMARY facts me `budget` top-level nahi, context me `periodBudget` hai — label check `budget` key dekhta hai, nahi milta to check skip. "Your budget is \<spent\>" bhi pass ho sakta hai. Category/merchant naam→total ki koi label check nahi. Date components (2026, 8, 31) allowed set me ghus jate hain — chhote invented numbers pass. (`AnswerTemplates.kt:395-472`)
11. **Sahi jawab reject ho jata hai:** label regex label ke baad pehli number uthata hai — "budget for August (2026-08-01 to 2026-08-31) is 2000" me 2026 ko budget samajh kar reject. **Fix:** parenthetical date span allow karo; reject par ek low-temp retry. (`AnswerTemplates.kt:379-392`)

### Router
12. **Category substring match bina word-boundary:** "currently" → rent/BILLS, "label" → HEALTH, "team" → FOOD. `IntentRouter.kt:258-261` + chhote keywords (`lab`, `tea`, `gas`). **Fix:** `\b...\b` regex.
13. **Intent shadowing (order ki galtiyan):** "savings account balance" → GOALS (ACCOUNT_BALANCE se pehle); "show me my account balance" → TRANSACTION_SEARCH; "how much do I spend **on** Amazon" → CATEGORY_BREAKDOWN (query ignore); "biggest expense in my budget" → BUDGET_STATUS. **Fix:** priority order badlo — balance > search/goals, merchant > category, superlative > generic budget.
14. **English-only routing — Hinglish bilkul nahi:** "mera balance kitna hai", "Amazon pe kitna kharcha", "pichle mahine" → GENERAL, slots null, galat period. Finance prompt me language instruction bhi nahi. **Fix:** Hinglish lexicon (kitna/kharcha/paisa/pichle mahine), ₹ add-regex me, "reply in user's language" prompt me. (Organism: aapke users zyada tar Hinglish hi likhenge — ye bada gap hai.)

### Write actions (chat commands)
15. **`1,500` amount `1.5` ban jata hai (100x galat):** `IntentRouter.kt:172-180` comma ko decimal samajhta hai; confirm par bhi wahi (`ChatViewModel.kt:430`). **Fix:** thousands-group aware shared parser.
16. **Draft card me Expense/Income dikhta hi nahi:** "salary" shabd kahin bhi ho to INCOME draft ban jata hai ("add 500 salary-slip printing" → income!). **Fix:** card me Expense/Income toggle; income sirf explicit `income` word par.
17. **Invalid amount par button chup chaap kuch nahi karta; galat date aaj me badal jati hai;** undo uid rescan se dhoonda jata hai (duplicate row galat delete ho sakti hai). (`ChatViewModel.kt:428-451`)
18. **Draft/undo state global hai, conversation-wise nahi:** chat A me add shuru karo, B me jaake Add dabao → transaction B me add hoga. **Fix:** draft me conversationId rakho. (`ChatViewModel.kt:136-143`)

### Tools
19. **COMPARE_PERIODS archived include nahi karta** (CATEGORY_DELTA fixed tha, compare chhoot gaya) — month rollover ke baad previous = 0. (`AgentTools.kt:362-394`)
20. **Drawer Year Review aur chat YEAR_REVIEW alag numbers dete hain** (drawer archived nahi jodta); har tap par duplicate message. (`ChatViewModel.kt:487-532`)
21. **WHAT_IF bina percent ke chup chaap 10% maan leta hai** aur use user ka scenario bata deta hai. (`AgentTools.kt:268-284`)

### Download lifecycle
22. **`Running` state me modelId nahi hai** — progress dusre card par chipak sakta hai; SAF import cancel hi nahi hota (job track nahi); import aur download ek hi `.part` par race kar sakte hain. (`LocalAiViewModel.kt`)
23. **Cancel dabane par bhi Failed set hota hai** aur purani selection restore karke nayi manual selection overwrite kar sakta hai. (`CancellationException` catch me pakda gaya hai.)
24. **Delete-all / delete-model WorkManager work cancel nahi karta** — worker `.part` file wapas bana sakta hai, download "resurrect" ho jayega.
25. **Gemma ki integrity sirf size se check hoti hai** (SHA null) — kharab resume splice same size par pass ho sakta hai. **Fix:** Gemma SHA catalog me pin karo; tab tak no-SHA models par resume band.
26. **HF token clear karne ka UI nahi hai** (save hi ho sakta hai, hata nahi sakte jab tak overwrite na karo). Fix is review session me hi G-slice me mention tha — abhi bhi pending.

### Chat UI state
27. **Artifacts race:** tez chat switch par purani chat ke charts nayi chat me gayab. Guard nahi hai (`refreshArtifacts` unconditional write).
28. **Drawer delete bina confirm turant delete;** `+` har tap par naya khaali chat row bana deta hai (spam).
29. **Insights abhi bhi compute hote hain har chat open/write par, lekin UI me dikhte nahi** (card hata diya tha) — wasted battery/DB. Dead code: role filter (`filteredMessages`), `AnswerTemplates` object (522 lines, zero prod callers, comments abhi bhi "template fallback" kehte hain jo exist nahi karta).

---

## P1 — Statement import

1. **Unsigned single Amount column → saare rows INCOME** (`StatementParser.kt:317-321` positive = INCOME). Test ne is behaviour ko codify kar diya hai. OCR path ulta karta hai (unsigned = SPENT) — dono inconsistent. **Fix:** file-level heuristic (koi negative/Dr/Cr marker nahi to unsigned = SPENT) ya preview me direction toggle.
2. **Header stealing:** "Credit **Card Number**" credit column ban jata hai, "**Balance** Amount" amount column ban jata hai (`StatementParser.kt:222-244` contains-match, pehla branch jeetta hai). **Fix:** balance wale headers amount/debit/credit se exclude; data-based scoring (column ki cells amount parse hoti hain ya nahi).
3. **Date ambiguity:** `dd/MM` pehle try hota hai — US `MM/dd` file ki dates chup chaap badal jayengi (Jan 2 → Feb 1). Invalid dates (31/02) SMART resolver se Feb 28 ban jati hain, skip nahi hoti. **Fix:** per-file format infer karo (koi component >12 ho to direction pakka), STRICT resolver, `MM/dd/yy` pattern add.
4. **Advanced mapping header-row fix nahi kar sakta:** scan sirf 50 rows; UI me header-row picker hi nahi hai — preamble lamba ho to rescue impossible. **Fix:** header-row stepper dropdown.
5. **Semicolon/tab CSV dead-end:** splitter sirf comma. European `Date;Description;Betrag` file manzil tak nahi pahunchti. **Fix:** delimiter sniffing (`, ; \t |`).
6. **XLSX multi-sheet andha concat:** sheet order filename-sorted (sheet10 < sheet2), hidden sheets include, ek hi mapping sab sheets par, 1904 date system handle nahi. **Fix:** per-sheet parse (apni header detect), workbook.xml se order.
7. **OCR lines:** date regex list-order me try hota hai position-order me nahi (value-date txn date ko hara sakti hai); amount regex sirf `\.\d{2}` — integer aur decimal-comma amounts miss; kuch cases me balance amount ban jata hai. **Fix:** leftmost date match, amount regex widen, contar-elided lines count karo.
8. **Type column unknown marker** (`D`, `DBT`, `Transfer`) valid debit/credit row ko bhi skip kar deta hai. **Fix:** unknown par fallthrough.
9. **Dedupe account-blind hai:** same day+amount+merchant dusre account ki import ko rok deti hai; comment edit karne par re-import duplicate bana dega. **Fix:** key me resolved accountId jodo. (Multiset design khud sahi hai — within-file repeats aur re-import idempotence kaam karte hain.)
10. **Preview UX adhoora:** sirf pehle 30 rows tick ho sakti hain (31+ invisible); summary totals exclusions ignore karte hain; mapping "Apply" ka label bhi "Import" hai (final button jaisa) aur exclusions silently reset ho jate hain. **Fix:** poori list virtualized, totals selected rows par, alag "Apply mapping" label.
11. **Success snackbar jhooth bolta hai:** re-import par 0 rows insert hone par bhi "import success" dikhta hai (pre-dedupe count return hota hai). **Fix:** asal inserted count dikhao.
12. **INCOME rows in-period `addSpent` se jati hain** → spent counter badh jata hai, daily budget session ke liye kam ho jata hai; reconcile counters baad me theek karta hai lekin ghata hua daily budget restore nahi hota. **Fix:** sirf SPENT `addSpent` se, baaki direct insert. (P0-1 se judha hua.)

---

## P1 — Accounts (toggle + improvements ke baad ke gaps)

1. **Pinned default actual me use hi nahi hota kai jagah:** import/capture pickers `accounts.first()` (created_at order) use karte hain, pinned ko nahi. `getDefaultAccountId()` ke zero callers hain. **Fix:** ek hi resolver sab jagah.
2. **Teen alag default-resolutions hain** (balances, repository, selector) — archived ho gaya lowest-id account kabhi-kabhi default ban jata hai jab pinned archived ho. **Fix:** pinned-nonarchived ?: lowest non-archived ?: lowest overall, ek jagah.
3. **Editor preselect stage-guard nahi:** edit-mode me bhi effect chal sakta hai aur transaction ka account overwrite kar de; create/reset par `null` store ho sakta hai jo baad me pinned-default change par reassign ho jata hai; toggle OFF me bhi last-used preselect karta hai (copy kehta hai "ek account me jayega"). (`AccountSelector.kt:54-60`)
4. **Transfers invisible + undeletable:** History sirf SPENT dikhata hai, transfer rows kabhi dikhti nahi; galat transfer amount do balances kharab kar dega aur audit ka koi record nahi. **Fix:** History me TRANSFER rows (read-only + delete-with-confirm), create par confirm dialog.
5. **`setDefaultAccount` transactional nahi:** loop ke beech kill → 0 ya 2 defaults. **Fix:** DAO `@Transaction` clear+set.
6. **Archived accounts dead-end:** unarchive action kahin nahi; archive karne par `isDefault` flag saaf nahi hota.
7. **AccountsSheet validation kamzor:** decimal-comma balance `1,5` → 15; last4 free-text (exact 4 digits validate nahi) — matcher exact match karta hai to `XX1234` kabhi match nahi karega; duplicate last4 silently first-wins; transfer overdraft allowed, confirm nahi.
8. **Capture stale account:** toggle OFF par bhi pending capture apna purana `accountId` confirm par le jata hai (chip hidden hai lekin value jaati hai).
9. **Archived account names UI me gayab:** name maps active-only accounts se bante hain → archived spends par label nahi, transfers me `? → X`.
10. **Toggle ON + 1 account par bhi clutter:** History labels/dots, single-chip pickers jab ek hi account hai. `size>1` gate kuch jagah missing hai.
11. **Toggle OFF leaks:** PeriodDetail/PDF reports me account naam phir bhi print hote hain (`PeriodReport.kt:77`).
12. **Wallet switcher teeno concepts mila deta hai** (display account, next-spend account, pinned default ★) — ek row me teen cheezein, user confuse hoga. Balance global currency me format hota hai, account ki apni currencyCode ignore.

---

## P1 — Core: editor, history, backup, insights, build

1. **Date pill stale date dikha sakta hai — edited spend ki date corrupt ho sakti hai [verify].** `DateTimeEditPill.kt:31` `cachedDate = remember { mutableStateOf(editorViewModel.currentDate) }` — ek baar yaad, edit/reset par resync nahi. Purana transaction edit karo → pill aaj ki date dikhata hai; time pick karo → purani date aaj+time se overwrite. **Fix:** pill ko `currentDate` flow se derive karo ya `remember(editedTransaction, stage)` resync.
2. **Amount-only search archived periods exclude kar deta hai:** blank text + min/max → archived matches invisible (`History.kt:491`). Decimal-comma input `12,5` → 125 ban jata hai (×100 galat), invalid text → filter hi gayab, koi error nahi. **Fix:** archived include jab amount filter ho; locale-aware parse + inline error.
3. **History rows main thread par synchronous banti hain** (composition me derivedStateOf sync loader), async loader sirf test me use hota hai — bade history par jank, aur test false confidence deta hai. **Fix:** ViewModel flow on IO + debounce.
4. **Single snackbar pehle wala Undo maar deta hai:** dusra snackbar aate hi pehla dismiss, undo gaya. **Fix:** queue ya undo-bearing snackbar ko kabhi info message se dismiss mat karo.
5. **Bulk ops atomic nahi:** loop me process death = partial delete, undo batch loop ke baad set hota hai. **Fix:** Room transaction bulk DAO; undo batch pehle publish karo.
6. **Weekly pace math 30-day hardcode hai** (`InsightsEngine.kt:117-119`) — 14/90-day periods par nonsense text. **Fix:** `periodFinish` pass karke totalDays use karo.
7. **Forecast alert period khatm hone ke baad bhi fire hota hai** (today > finish guard nahi, confidence check nahi) — "at current pace" repeated warnings. **Fix:** `today<=periodFinish` guard.
8. **InsightsWorker dusra Room instance kholta hai** (Hilt singleton bypass) — locking contention risk. **Fix:** EntryPoint/WorkerFactory se singleton DB.
9. **Backup restore atomicity:** DB commit ke baad DataStore clear — beech me fail = naya DB + purani prefs mismatch. **Fix:** prefs snapshot/rollback ya order change.
10. **Restore AutoExport/Insights schedulers re-arm nahi karta** — restored enabled toggles chup chaap dead rahenge boot/toggle tak. **Fix:** BootReceiver wali list mirror karo.
11. **Export cancel par pending password bacha rehta hai** (SAF cancel → password variable saaf nahi hota).
12. **Recurring "day 31" ki teen alag semantics hain:** UI clamp karta hai (Feb 28), reserve clamp karta hai, lekin auto-apply processor skip kar deta hai (Feb me charge hi nahi hoga). **Fix:** ek shared `nextDueDate`. Suggestion card par day dikhta bhi nahi ("monthly on day N" likho).
13. **CI "release" debug-signed APKs attach karta hai** (tag par `assembleDebug` hi chalta hai) — release build CI me test hi nahi hota; signing fallback dekho to partial `keystore.properties` par NPE crash. **Fix:** tags par `assembleRelease` signed job, AAB + per-ABI release APKs; signing keys validate karke fail-fast.
14. **two forecast calculators** (wallet simple vs analytics sophisticated) — ek hi input par alag numbers de sakte hain. **Fix:** ek calculator.

---

## UI complexity assessment (aapke sawal ka seedha jawab)

**Editor (sabse cluttered jagah):** toolbar + date row (Safe today usi me) + amount (flex) + tagging row (ADD mode me khaali 44dp jagah reserve!) + category chips + account chips + spacers. Ek screen par 6-7 visual layers. Tagging row ADD mode me blank jagah leti hai — ye sabse saaf improvement hai (height 0 jab hidden). Category selector "Auto" chip hamesha dikhta hai jab tak choose na karo. Amount editor compact screens par dabta hai.

**Settings:** bahut lambi list, search sirf kuch rows ko gate karta hai (baki headers/hamesha-wale rows ghumte rehte hain), sections kabhi hide nahi hote khaali hone par. LazyColumn nahi hai — poori list compose hoti hai.

**Chat:** ab saaf hai (declutter ke baad). Drawer rows me 5 chhote text buttons har row par — focus-stop swamp, long titles par overflow risk. Input pill sahi direction hai.

**Badi files = complexity ka signal:** `SpendsRepository.kt` 921 lines (god-object: budget, imports, accounts, recurring, counters sab ek file), `ChatScreen.kt` 774, `AgentTools.kt` 781. Inhe todna (feature-wise files) akele bohot saare bugs kam karega.

**A11y gaps (TalkBack):** wallet/debug/settings icon buttons bina label, date/time pills bina role, keyboard numeric buttons bina labels, history ghost FAB (scale 0 par bhi focusable, bina label), chart canvas bina description. Voice buttons 48dp se chhote.

---

## Dead code jo saaf ho sakta hai

- `AnswerTemplates` object (522 lines) — zero production callers (pure-AI ke baad), sirf tests use karte hain; comments ab bhi template fallback ki baat karte hain.
- Chat insights computation (`refreshInsights()` har open/write par) — UI me koi consumer nahi (`InsightsWorker` alag se live hai).
- Role filter flow (`filteredMessages` etc.), `allMessages` duplicate collect, `LocalAiViewModel.persistedBackend()`, `Editor.kt` unused params, `spendsCountScale` animated-never-applied, duplicate wave animation, `peakMemoryBytes`/`supportsToolCalling` fields (kabhi read nahi hote).
- Har jagah manual `budget - spent - spentFromDailyBudget` sums (`Wallet.kt`, `BudgetConstructor.kt`, `DebugMenu`) — `getPeriodSpent` centralize hua tha par ye jagahen bachi reh gayi (aaj sahi hain, kal drift honge).

---

## Test gaps (sabse bada structural issue)

96 test files hain, pure logic achhi cover hai. Lekin jo code sabse zyada badla aur toota, usi ke tests nahi hain:

| Area | Missing tests |
|---|---|
| ChatViewModel / Orchestrator | delete-last+undo, draft confirm, cancel-partial, artifacts race, Loading await, fallback modelId, unavailable-no-message |
| AgentTools | **koi test file hi nahi** — har intent branch, context pack size |
| ModelDownloader.download() | resume/416/SHA/storage/token plumbing (sirf helpers tested) |
| LocalAiViewModel lifecycle | cancel/restore-selection, delete-selected, token clear |
| Statement import | statementMode dedupe zero tests; VM toggles; parser edges (semicolon, MM/dd, invalid dates) |
| Migrations | 19→20/20→21/21→22 koi migration test nahi |
| Accounts | setDefault transactional, preselect/toggle gating, wallet switcher, transfer visibility |
| UI | compose tests zero (drawer, chips, pill states, a11y) |

**Pehle ye tests likhne chahiye:** fake-engine orchestrator tests (engine interface-shaped hai, JVM par ho sakte hain), VM tests fake DAOs ke saath, MockWebServer downloader tests, AgentTools tests (FakeTransactionDao already hai).

---

## Jo genuinely achha hai (inhe mat chhedna)

- Pure-AI contract (no template bubble) sahi product decision hai, implementation saaf hai.
- Sentence-validated streaming — raw model text kabhi flash nahi hota.
- NumberGuard core concept (sign-sensitive, rounding tolerance, daily-budget disambiguation) + tests.
- Download core: Range resume + If-Range + 416 reset + SHA discard + gated fail-fast — ye solid hai.
- Backup: AES-GCM random salt/IV, AEAD wrong-password fail, parse-before-wipe, transactional restore, API-key/PIN stripping, IO threading.
- Multiset dedupe design, header v2 (-à tested), Dr/Cr direction fixes, PDF white-fill fix.
- Migrations additive/nullable, no destructive fallback, seed on both paths.
- `periodSpent` centralization jahan migrate hua wahan sahi hai (koi double-count nahi mila).
- ABI splits, release lint fixes, CI sab green.

---

## Suggested fix order (jab aap kaho to is order me karenge)

1. **R1 Data safety:** P0-1 marker flag + P1 import-INCOME direct insert + `setDefaultAccount` transactional. (Sabse pehle — data loss rukta hai)
2. **R2 AI engine lifecycle:** Mutex + load-await + stale-Ready reload + conversation modelId sahi save.
3. **R3 Delete-last confirm:** exact transaction confirm card + undo stack.
4. **R4 Router guards:** word-boundary category, shadowing order fix, `1,500` parser, draft income/expense toggle.
5. **R5 Prompt/guard:** prompt budget, label maps (category/merchant/account), streamed-prefix salvage, follow-up slot inheritance, Hinglish lexicon.
6. **R6 Import parser v3:** delimiter sniff, header-row picker, date inference + STRICT, per-sheet XLSX, preview full list + selected totals.
7. **R7 UI polish:** editor date pill flow-based, tagging row collapse, history async + archived-in-search, snackbar queue, insights dedup/localize, CI release signing job.

Har slice ke saath pehle usi slice ke tests (oopar wali table se).

---

## Aapse sawal (in ke jawab par order badlega)

1. **Pure-AI rule theek hai ya template fallback wapas chahiye** jab model na ho? (Abhi: jawab hi nahi aata. Agar user model bina chat khaali dekhega to churn hoga — aapka kya kehna hai?)
2. **Hinglish support priority high hai?** (Aapke users "mera paisa kahan gaya" likhenge — abhi ye GENERAL me jayega aur galat jawab aayega.)
3. **Multi-account default OFF theek hai?** Ya features dekhne ke baad default ON rakhein?
4. **Gemma token flow theek hai ya sirf Qwen rakhein** (Gemma card hata dein taaki user confuse na ho)?
5. **Delete-last par confirm card** theek hai (ek extra tap lagega, lekin galat delete rukega)?
6. **Chat me insights card wapas chahiye ya notification-only** theek hai? (Abhi compute hota hai, dikhta nahi — waste hai.)
7. **CI release signing:** GitHub secrets me aapki keystore daal dun taaki tag par signed release APK auto bane? (Abhi tag debug-signed APK attach karta hai.)
8. **Accounts me kharcha (spend) accounts se ya wallet se track karna chahte ho** — matlab wallet switcher hi main control bane, editor chips hata dein? Ya dono rahein?

---

*Review sirf padhne ke liye hai — koi code change nahi kiya gaya. Fix slices aapke jawab ke baad shuru honge.*
