# Testing

## Unit tests (JVM, run in CI on every push/PR)

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:testDebugUnitTest --tests "*MoneyNotificationParserTest"   # single suite
```

- ~115 test files under `app/src/test/`, mirroring main packages.
- Hand-written fakes in `app/src/test/java/com/danilkinkin/buckwheat/di/` (no mocking framework).
- Robolectric tests (SDK 35) cover DataStore-backed repositories and capture ingestion.
- Notable suites: `capture/MoneyNotificationParserTest` (52 cases: direction cues, balance-only rejection, failed/request rejection, dedup-relevant merchants), `CaptureIngestorTest`, `CaptureSourcePolicyTest`.

Fast check while developing:

```bash
./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin
```

## Instrumentation tests (manual only)

`app/src/androidTest/` does **not** run by default in CI. Run manually via the `tests` workflow (PR label `run-android-tests` or workflow dispatch, API 34 emulator).

- `agent/LocalLlmEngineSpikeTest` is a manual harness: it loads a real on-device model and skips (`assumeTrue`) when no model file is present. Push a model to the device/emulator to exercise it.

## Emulator smoke (manual)

1. Create an x86_64 AVD for API 36 (google_apis_playstore image matches compile/target SDK 36).
2. `./gradlew :app:assembleDebug` — install the split APK for the emulator ABI (`app-x86_64-debug.apk` under `app/build/outputs/apk/debug/`).
3. `adb install -r <apk>` then `adb shell am start -n com.danilkinkin.buckwheat/.MainActivity`.

Note: the on-device AI gate needs a device with ~6 GB RAM (see `DeviceSupport`); a small emulator correctly reports "device unsupported" for local AI — that is expected, not a failure.

## E2E UI script (manual tooling)

`scripts/e2e/run.ps1` (+ `start.bat`) drives the installed app on an emulator (23 scripted cases, output in `scripts/e2e/output/`). Not wired into CI; run locally when doing UI regression passes.
