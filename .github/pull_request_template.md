## What and why

<!-- The change and the reason for it. Link the issue it closes, if any. -->

## How tested

<!-- Devices or emulators you ran it on; the unit tests and tools/emulator-tests.sh results. Say what you could not check. -->

## Checklist

- [ ] `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` passes
- [ ] `tools/emulator-tests.sh` passes on an Android TV device or emulator, or the PR says it was not run
- [ ] No signing key, server address or source name added
