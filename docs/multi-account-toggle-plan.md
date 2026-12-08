# Multi-account toggle (tracked)

User report (2026-12-08): the multi-account functionality doesn't feel good right now — bypass it for now or put a switch so the user can choose whether to use it, and think about how to improve it.

## Decision

Add a Settings switch **"Multi-account"** (default **OFF** = single-account mode, exactly the pre-Item-2 experience). Data is never deleted: account rows and transaction account ids stay in the DB; turning the switch back ON restores every account UI. When OFF:

- Settings: Accounts row hidden (toggle itself always visible)
- Editor: account selector hidden (commits go to the default account)
- History: account names / transfer labels hidden
- Pending captures: account chips hidden, last4 auto-matching skipped
- Statement import: account picker hidden (imports go to the default account)

When ON: today's behavior, unchanged (selector when >1 account, history labels, capture matching, import picker, transfers).

## Slices

- [x] A1 SettingsRepository `multiAccountEnabled` (default false) + SpendsViewModel flow/setter
- [x] A2 Settings UI: switch row above Accounts; Accounts row gated
- [x] A3 Gate editor selector, history labels, pending-capture chips+matching, statement-import picker
- [ ] A4 Emulator verify: toggle OFF hides all account UI with 2 accounts present; toggle ON restores; data intact in DB
- [ ] Final: compile/tests + CI green

## Improvement ideas (later, not now)

- Home wallet card account switcher (tap Cash chip to switch active account instead of editor-row chips)
- Per-account color/icon so history rows read at a glance when ON
- Default-account pinning + "keep last used account" memory
- Balance shown in editor selector chips
