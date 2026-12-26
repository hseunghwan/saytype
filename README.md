<div align="center">

<img src="docs/assets/icon.svg" width="88" alt="">

# SayType

**Talk the way you talk. Send the way you write.**

Open-source voice typing for Android, Windows and Ubuntu. Your own PC does the listening.

[![Android build](https://github.com/hseunghwan/saytype/actions/workflows/android.yml/badge.svg)](https://github.com/hseunghwan/saytype/actions/workflows/android.yml)
[![Desktop build](https://github.com/hseunghwan/saytype/actions/workflows/desktop.yml/badge.svg)](https://github.com/hseunghwan/saytype/actions/workflows/desktop.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-1e1e1e)](LICENSE)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3554c8)
![Windows 10+](https://img.shields.io/badge/Windows-10%2B-3554c8)
![Ubuntu 24.04+](https://img.shields.io/badge/Ubuntu-24.04%2B-3554c8)

[Quick start](#quick-start) · [How it works](#how-it-works) · [Privacy](#where-your-words-go) · [한국어](README.ko.md)

<br>

<img src="docs/assets/demo.gif" width="760" alt="Someone dictates a rambling sentence with a correction. SayType types one clean sentence into a text message.">

</div>

## Why

Speaking is faster than thumb-typing, until you have to clean up what came out. Ordinary dictation writes down every "um" and every change of mind. SayType writes down what you ended up meaning.

Voice apps that do this well usually run on someone else's servers. SayType runs speech recognition on a GPU you already own.

## What it does

| | You say | You get |
| --- | --- | --- |
| **Dictate** | "Um, so let's move the, the design review to Thursday. No, Friday at three. And, uh, ask Mina to bring the final mockups." | Let's move the design review to Friday at three, and ask Mina to bring the final mock-ups. |
| **Translate** | "hey um can you send me the address for tonight" | Oye, ¿puedes enviarme la dirección de esta noche? |
| **Edit by voice** | "make it polite", with `hey can u send me the file asap thx` in the field | Hello, could you please send me the file when you have a moment? Thank you very much! |
| **Draft** | "a short note to my landlord that the kitchen tap is leaking" | Hi, I wanted to let you know that the kitchen tap is leaking. Could you please take a look when you have a chance? Thank you. |

These are real outputs from the default models.

<div align="center">
<img src="docs/assets/screens.png" width="860" alt="Four screens: choosing a translation language, the floating bubble over another keyboard, history, and home statistics.">
</div>

- **Works in any app.** On the phone, use it as your keyboard, or keep the keyboard you have and tap the floating bubble. On a computer, press a shortcut and speak.
- **Learns your words.** Correct a name once and SayType adds it to your dictionary.
- **Loses nothing.** Every recording lands in History. If the server was down, retry it later.
- **Types in the right place.** If you move to another field while it works, it does not type into the wrong one.
- **Stays out of sensitive fields.** Voice is off in password fields.
- **English and Korean interface.** Recognition covers the languages Whisper knows.

## Where your words go

```mermaid
flowchart LR
    A["Phone or computer<br/>records"] -- "audio, over Tailscale" --> B["Your PC<br/>Whisper on your GPU"]
    B -- "text only" --> C["Anthropic<br/>Claude tidies it"]
    C -- "clean text" --> B
    B --> D["Phone or computer<br/>types it"]
```

- **Audio** goes to your PC and no further.
- **Text** goes from your PC to Anthropic, through the Claude CLI you are signed in to. For voice edits, that includes the text you asked to change.
- **Turn off AI polish** and plain dictation never leaves your devices. You get the raw transcript.
- **History and recordings** stay on the device that made them, for as long as you choose.
- **No accounts, no analytics, no SayType servers.**

What you say can never run a command. The gateway starts Claude with every tool removed and kills it if one ever appears. [The security model](server/README.md#security-model) has the details, and a test that tries to break it.

## Quick start

### On your Windows PC

Install SayType from the [latest release](https://github.com/hseunghwan/saytype/releases/latest), and choose **Run on this PC** during setup. The app sets up the gateway and keeps it running. The first run downloads the speech model (about 1.6 GB).

You need:

- a Windows PC with an NVIDIA GPU, Python 3.11 and the [Claude CLI](https://code.claude.com/docs), signed in
- for another device, [Tailscale](https://tailscale.com) on both, so it can reach the PC from anywhere

### On your phone

The desktop app shows the address and the token for your phone on its **Server** page.

1. On the phone (Android 8.0 or later), download the APK from the [latest release](https://github.com/hseunghwan/saytype/releases/latest) and open it. Android asks you to allow installs from your browser the first time.
2. Open SayType and follow the setup. It asks for the address and the token, turns on the keyboard, and lets you practice.

If the phone cannot connect, see [troubleshooting](server/README.md#troubleshooting).

### On Ubuntu, or a second PC

Install the `.deb` or the Windows installer from the same release, and enter the address and the token. [desktop/README.md](desktop/README.md) covers the one permission that GNOME asks for on Wayland.

### Without the desktop app

```powershell
git clone https://github.com/hseunghwan/saytype
cd saytype
powershell -ExecutionPolicy Bypass -File server\run.ps1
```

The window shows an address that starts with `http://100.` and a token. To build the apps yourself, see [android/README.md](android/README.md#build-and-test) and [desktop/README.md](desktop/README.md#build-and-test).

## How fast is it?

A 3.5-second Korean sentence takes about **1.7 seconds** from the tap that ends it to the text in the field.

| Step | Time |
| --- | --- |
| Speech to text (Whisper large-v3-turbo) | about 0.55 s |
| Polish (Claude Haiku) | about 0.9 s |
| Everything on the phone | 0.1 to 0.2 s |

Median of 5 runs (1.63 to 2.02 s) with an RTX 4070 SUPER and an Android emulator on the same PC. A phone on a mobile network adds its own delay.

## How it works

| Part | What it is |
| --- | --- |
| [`android/`](android/README.md) | Kotlin and Jetpack Compose. The keyboard and the bubble are thin views over one session, driven by a pure state machine. |
| [`desktop/`](desktop/README.md) | Rust and Tauri, with a React UI. The same state machine and prompts, plus the code that reads and fills other apps' text fields. |
| [`server/`](server/README.md) | A small Python gateway with OpenAI-style endpoints. It runs faster-whisper on the GPU and a locked-down Claude CLI. |

The apps speak the OpenAI wire format, so you can point them at any server with `/audio/transcriptions` and `/chat/completions`.

## Good to know

- SayType is young. It has been used on a Galaxy S23+ with Android 17 and on an Android 16 emulator. Other phones are untested.
- The desktop app is new. On Linux it has been tested in GNOME on Ubuntu 24.04 and 26.04, in a virtual session with recorded speech.
- The gateway runs on Windows with an NVIDIA GPU. Linux and macOS are untested.
- Polishing counts against your own Claude usage.
- On the phone, SayType is a voice keyboard with no letter keys. The globe key takes you back to your usual keyboard.
- The model can still slip. **Draft** sometimes adds a detail you did not say, so read before you send.

## Contributing

Bug reports from other phones are the most useful thing right now. [CONTRIBUTING.md](CONTRIBUTING.md) covers setup and house rules. Report security problems through [SECURITY.md](SECURITY.md).

## Credits

SayType stands on [faster-whisper](https://github.com/SYSTRAN/faster-whisper), [Whisper](https://github.com/openai/whisper) and [Claude](https://claude.com). A few lines of dictionary and language wording come from [OpenTypeless](https://github.com/tover0314-w/opentypeless), under its [MIT license](android/licenses/opentypeless-desktop-MIT.txt).

[MIT](LICENSE)
