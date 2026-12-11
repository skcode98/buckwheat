# Contributing

Thanks for helping improve Buckwheat.

## Setup

- JDK 17+, Android SDK platform 36 (compile/target SDK 36, min SDK 29).
- `./gradlew :app:compileDebugKotlin` — fast compile check.
- `./gradlew :app:testDebugUnitTest` — unit tests (runs in CI on every push/PR).
- `./gradlew :app:assembleDebug` — debug APK splits per ABI.

## Rules

- Never commit signing secrets: `keystore.properties`, `keystore/`, `local.properties` (machine-local, gitignored).
- Keep commits focused; conventional, imperative subjects (e.g. `Fix parser balance-only false capture`).
- Add/extend unit tests next to the code changed (`app/src/test/...` mirrors packages under `app/src/main/...`).
- Docs: live docs in `docs/` (index: `docs/README.md`); completed one-off plans go to `docs/archive/`.
- Privacy: notification auto-capture stays Play-safe — no SMS permissions, no raw notification text stored or logged.

## Testing notes

See `docs/testing.md`. Instrumentation tests (`app/src/androidTest`) do not run in CI by default; they run manually (label `run-android-tests` on a PR or via workflow dispatch).
