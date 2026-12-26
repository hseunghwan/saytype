# Contributing

Issues and pull requests are welcome. For a larger change, open an issue first so we can agree on the approach.

## Set up

- **Android app:** open `android/` in Android Studio, or follow [android/README.md](android/README.md).
- **Desktop app:** follow [desktop/README.md](desktop/README.md#build-and-test). It builds on Windows and Ubuntu.
- **Gateway:** follow [server/README.md](server/README.md). It needs Windows, an NVIDIA GPU and a signed-in `claude` CLI.

You can work on the apps without a GPU. Their unit tests use a fake gateway.

## Before you open a pull request

```sh
cd android && ./gradlew assembleDebug testDebugUnitTest
cd desktop && pnpm test && cargo test --workspace && cargo clippy --workspace --all-targets
cd server  && .venv/Scripts/python -m pytest
```

Run the ones you touched. CI builds and tests both apps. It cannot run the gateway tests, because they use a real GPU and the real CLI.

## House rules

- Session behavior belongs in `SessionReducer` (Android) and `session.rs` (desktop), with a test. The two should behave the same. Views only render state.
- User-visible text goes in both languages: `values/` and `values-ko/` on Android, `strings/en.ts` and `strings/ko.ts` on the desktop.
- A prompt lives in `TaskPrompts.kt` and in `desktop/core/src/prompts/`. Change both, or a desktop test fails. When you change one, include a few before and after outputs in the pull request. Small wording changes can break a language you did not test.
- Never commit a token, a recording or a real conversation.
