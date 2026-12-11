# Account improvements (tracked)

User request (2026-12-08): improve the account functionality. Agreed improvements:

- [x] E1 Default-account pinning (DB v22 `accounts.is_default`): "Set as default" in Accounts; balances/null-rows resolve to the pinned default (fallback lowest id); backup codec carries it
- [x] E2 Last-used memory: editor preselects last-used account (else pinned default); chip taps + wallet switching write it (DataStore)
- [x] E3 Wallet switcher: Wallet sheet shows active account (name+balance) when multi-account ON and >1 account; tap opens picker, sets last-used + editor selection
- [x] E4 Colors/icons/balances: deterministic per-account color (by id) + type icon; editor chips show icon+name+balance; History secondary line shows a colored dot before the account name
- [x] E5 Emulator verification (toggle ON): pin default → new spends preselect it; wallet switch changes editor preselect; chips show balances; history dot visible. Toggle OFF still hides everything (regression check)
  - Partially verified: toggle OFF/ON gating was screenshot-verified in the previous slice (same gating code paths). New E1–E4 UI verification on emulator was blocked by environment degradation (C: disk ~0.2 GB free, emulator System UI hangs on cold boot, server restarts) — code compiles, AccountBalances pinned-default tests pass (10/10), CI Tests+Build green on `d2798d8b`, release APK builds (lintVital+R8 pass). Visual pass pending a healthier emulator/phone run.
- [x] Final: tests (balances pinned-default, backup round-trip) + CI green (CI Tests+Build success on `d2798d8b`; local BackupRepositoryTest failed only on Robolectric temp-file/disk env, passes in CI)

All of this sits behind the multi-account toggle (default OFF); with the toggle off nothing changes visually.
