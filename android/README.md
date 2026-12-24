# SayType for Android

SayType for Android is a voice keyboard. It also has a floating voice bubble that works over other keyboards. It sends recordings and text only to your own gateway. The gateway transcribes on your PC and sends the text, never the audio, to Anthropic for polishing.

## Build and test

You need the Android SDK with platform `android-37.0` and a JDK 17 or newer. The JBR that ships with Android Studio works.

```sh
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew assembleDebug assembleRelease testDebugUnitTest
```

On Windows `cmd`, run `gradlew.bat` with the same tasks. The APKs land in `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/release/app-release.apk`. The release build uses the key described in `~/.saytype/release.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Without that file it uses the debug key, so anyone can build it. Android does not install an app over one signed with a different key, so uninstall SayType before you switch between a published APK and your own build. The unit tests run on the JVM and need no device.

Install with `adb -s <serial> install -r <apk>`. Do not run `gradlew installDebug` or a connected task, because those install on every running emulator.

## Point the app at your server

The app talks to the gateway in `../server`. The gateway serves `GET /health` at its root and an OpenAI-shaped API under `/v1`.

1. Start the gateway on your PC and note its bearer token.
2. Open the **Server** tab in the app, or the server step of setup.
3. Set the base URL to the gateway's `/v1` path.
4. Paste the token.

The app has no default address. The Android emulator reaches the host PC at `http://10.0.2.2:8787/v1`. Plain HTTP is allowed by `res/xml/network_security_config.xml`, because the gateway runs on your own network.

## Package map

Everything lives in one Gradle module, `app`, under `com.saytype.android`.

| Package | Owns |
| --- | --- |
| `core.session` | `VoiceMode`, `SessionState`, the pure `SessionReducer`, and `VoiceSessionController`, the one session per process |
| `core.text` | `TextTarget` and `EditorContext`, the seam between a session and the text field |
| `core.audio` | `PcmRecorder` (16 kHz mono WAV), `LevelMeter`, and `RecordingService`, the microphone foreground service |
| `core.gateway` | `Gateway`, `OkHttpGateway`, the SSE parser, and `<think>` stripping |
| `core.prompt` | `PromptBuilder` and the prompts for each mode |
| `core.storage` | Room entities, DAOs, `HistoryRepository`, `DictionaryRepository`, and the retention sweep |
| `core.settings` | the `Settings` data class and its DataStore |
| `core.stats` | usage numbers and the activity heatmap |
| `core.dictionary` | the learner that adds words you correct after dictating |
| `design` | color, type and spacing tokens and shared Compose components |
| `keyboard` | `OtKeyboardService`, the input method service |
| `bubble` | `OtBubbleService`, the accessibility service, and the floating bubble |
| `app` | `MainActivity`, setup, and the app screens |

`CoreGraph` builds the shared objects once per process. Reach it from any `Context` with `context.core`.

## How text reaches the field

The keyboard and the bubble are thin views over `VoiceSessionController`. Each view passes its own `TextTarget` when it starts a session:

```kotlin
context.core.controller.start(target, VoiceMode.Dictation, Interaction.Tap)
```

The controller reads `target.context()` at the start, records, transcribes, and polishes. Then it calls `target.insert(text)`, or `target.replace(scope, text)` for speak-to-edit. The session code never touches `InputConnection` or `AccessibilityNodeInfo`. The keyboard implements `TextTarget` over `InputConnection`. The bubble implements it over the focused `AccessibilityNodeInfo` and only dictates.

There is one session at a time. If you switch to another keyboard while SayType records, the keyboard finishes its recording, keeps the result in History, and offers it again when you come back to the field.

`SessionReducer` decides every step. It is a pure function from a state and an event to a new state and a list of effects. The controller only carries out those effects. To change session behavior, change the reducer and its table in `SessionReducerTest`.

Each finished, failed, silent or cancelled session is saved to History with its mode and the package of the app it typed into. History can transcribe a dictation, translation or draft again from its recording. It does not redo an edit, because the text that the edit changed is not stored.

## Setup practice

Setup ends with four practice steps: dictate, edit by voice, edit a selection, and translate. Each step watches `VoiceSessionController.state`. A step counts as practiced only when a keyboard session of its mode succeeds in the practice field. Typing in the field lets you continue but does not count. The step instructions name the keyboard controls through the keyboard's own string resources, so they always match the keys.

## Dictionary learning

When you change a word right after the keyboard inserted a dictation, `CorrectionWatch` notices the edit and `DictionaryLearner` asks the gateway whether the new spelling is a name or term worth learning. Learned words appear on the **Dictionary** tab as learned. Every dictionary word goes into the speech model's `prompt` field and into the polish, translation, edit and draft prompts.

## The bubble

The bubble appears when a text field has focus and SayType is not the current keyboard. It skips password fields, fields an app marks as sensitive or private, and the banking and payment apps listed in `FinanceApps`. It reads nothing while it is off. The **Floating bubble** switch in Settings is on only while the bubble is enabled and both the overlay and the accessibility permission are granted. The Home card shows until bubble setup is finished, and again when one of those permissions is turned off.

## Links into the app

The keyboard and the bubble open app pages with `saytype://` links. `AppLink` lists them, and `DeepLink` maps each one to a page or tab.

| Link | Opens |
| --- | --- |
| `saytype://server` | the Server tab |
| `saytype://microphone` | microphone access |
| `saytype://translation-targets` | translation languages |
| `saytype://bubble-setup` | bubble setup |
| `saytype://home`, `history`, `dictionary`, `settings` | that tab or page |

Android's keyboard settings open Settings, and its accessibility settings open bubble setup, through the `KeyboardSettings` and `BubbleSettings` activity aliases.

## Look

`design/Tokens.kt` holds the colors, type and spacing for the app, the keyboard and the bubble. Surfaces are neutral gray in light and dark. The accent marks only a live recording, a selected option, and the primary action in a flow. Warning and error colors mark problems. Body text is 17sp with a 26sp line height. The keyboard caps font scaling at 1.15 so that it keeps its height, and its labels are 15sp or larger. The bubble uses `FixedFloatingColors` in both themes, because it floats over apps of either theme.

## Debug builds and the emulator

A debug build records from `files/debug/feed.wav` when that file exists, so an emulator can dictate real speech. The release build has no feed and always records from the microphone. On an emulator the microphone gives silence. After `assembleRelease`, run `python tools/check_release.py` to confirm that the release APK has no feed code.

`tools/drive.py` drives a debug build over `adb`:

```sh
python tools/drive.py say ko "내일 회의는 세 시에 시작해요." speech.wav
python tools/drive.py --serial emulator-5566 speak speech.wav
python tools/drive.py --serial emulator-5566 token ../server/config.toml
```

`say` renders text with a Windows voice to a 16 kHz mono WAV. `speak` feeds the WAV, taps **Tap to talk**, waits for the WAV to play, and finishes. `token` types the gateway token only after a password field holds focus. Run `python tools/drive.py --help` for the other commands.

## Prompts

`core/prompt/TaskPrompts.kt` holds one short prompt per mode: dictation, translation, editing and drafting. They were written for this app and tuned against the gateway's Haiku model, because the longer desktop prompt made the model translate, answer the speaker or keep filler words. A few lines in `PromptTexts.kt` (dictionary and language-variant wording, language names) come from the MIT-licensed OpenTypeless desktop app. The license is in `licenses/opentypeless-desktop-MIT.txt`.

An edit puts its result inside `<edited_text>` tags, and the app inserts only what is inside them. Without the tags the model sometimes wrote "old text → new text". A reply with no tags changes nothing and shows an error.

Dictation sends no closing line after the transcript. A closing line such as "return the cleaned transcript" made the model echo the input.
