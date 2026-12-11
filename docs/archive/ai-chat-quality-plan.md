# AI chat quality fixes (tracked)

User report with phone screenshots (2026-12-08): AI working very badly — raw `**markdown**` shown in chat, "hey" gets the previous finance answer repeated verbatim, and "hi" gets a repeated "I do not have access to your personal financial data" refusal.

## Root causes

- Greetings/small talk ("hi", "hey", "are you sure") have no conversational path: router → GENERAL → model intent classifier picks an arbitrary finance intent (or budget facts), and the finance system prompt ("answer only from facts", "say you do not have it") makes the small model refuse or copy the previous answer from history. History fed to the model contains identical prior answers, reinforcing the loop.
- Model replies contain Markdown emphasis (`**SHOPPING**`); MessageBubble renders plain Text, so markers show literally.

## Slices

- [x] F1 Conversational turns: `IntentRouter.isConversational` (greetings/thanks/ok/are-you-sure short turns) → orchestrator generates a brief natural reply with NO facts/tools numbers (NumberGuard still applies: any number would be rejected → Unavailable, never a canned substitute)
- [x] F2 Prompt + history: explicit "you DO have access via Facts below — never say you cannot access data" line; dedupe identical assistant turns in the history fed to the model
- [x] F3 Markdown-lite display rendering in MessageBubble (bold/italic/code spans via AnnotatedString; stored text and NumberGuard unchanged)
- [x] F4 Tests: conversational detection, markdown span parsing; emulator spot-check limited (model cannot run on emulator — greeting path verified by unit tests + code path review). agent.tools + MarkdownLite suites green locally
