# Account improvements (tracked)

User request (2026-12-08): improve the account functionality. Agreed improvements:

- [x] E1 Default-account pinning (DB v22 `accounts.is_default`): "Set as default" in Accounts; balances/null-rows resolve to the pinned default (fallback lowest id); backup codec carries it
- [x] E2 Last-used memory: editor preselects last-used account (else pinned default); chip taps + wallet switching write it (DataStore)
- [x] E3 Wallet switcher: Wallet sheet shows active account (name+balance) when multi-account ON and >1 account; tap opens picker, sets last-used + editor selection
- [x] E4 Colors/icons/balances: deterministic per-account color (by id) + type icon; editor chips show icon+name+balance; History secondary line shows a colored dot before the account name
- [ ] E5 Emulator verification (toggle ON): pin default → new spends preselect it; wallet switch changes editor preselect; chips show balances; history dot visible. Toggle OFF still hides everything (regression check)
- [ ] Final: tests (balances pinned-default, backup round-trip) + CI green

All of this sits behind the multi-account toggle (default OFF); with the toggle off nothing changes visually.
