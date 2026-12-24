# Contributing

Issues and pull requests are welcome. For a larger change, open an issue first so we can agree on the approach.

## Set up

- **App:** open `android/` in Android Studio, or follow [android/README.md](android/README.md).
- **Gateway:** follow [server/README.md](server/README.md). It needs Windows, an NVIDIA GPU and a signed-in `claude` CLI.

You can work on the app without a GPU. The unit tests run on the JVM against a fake gateway.

## Before you open a pull request

```sh
cd android && ./gradlew assembleDebug testDebugUnitTest
cd server  && .venv/Scripts/python -m pytest
```

Run the ones you touched. CI runs the app's build and tests. It cannot run the gateway tests, because they use a real GPU and the real CLI.

## House rules

- Session behavior belongs in `SessionReducer`, with a row in its test table. Views only render state.
- User-visible text goes in both `values/` and `values-ko/`.
- When you change a prompt in `TaskPrompts.kt`, include a few before and after outputs in the pull request. Small wording changes can break a language you did not test.
- Never commit a token, a recording or a real conversation.
