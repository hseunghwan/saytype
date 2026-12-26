# SayType for desktop

Voice typing for Windows and Ubuntu. Press a shortcut in any app, speak, and the text appears where your cursor is. The app talks only to your own [gateway](../server/README.md), like the phone app.

| | Windows 10 and 11 | Ubuntu 24.04 and later, GNOME |
| --- | --- | --- |
| Dictate | `Ctrl+Alt+Space` | `Ctrl+Alt+Space` |
| Edit by voice, or draft in an empty field | `Ctrl+Alt+E` | `Ctrl+Alt+E` |
| Translate | `Ctrl+Alt+Shift+Space` | `Ctrl+Alt+Shift+Space` |
| Hold the shortcut while you speak | Yes | No. Press once to start and once to stop. |
| Cancel | `Esc` | ✕ on the floating bar |
| Run the gateway | Yes | No. Connect to the one on your PC. |

You can change the shortcuts in the app.

## Install

**Windows.** Run `SayType_x.y.z_x64-setup.exe`. It installs for your user and needs no administrator. The installer is not signed yet, so Windows may show a warning first.

On the PC with the GPU, choose **Run on this PC** during setup. The app installs the gateway, starts it at login and starts it again if it stops. It needs Python 3.11, an NVIDIA GPU and a signed-in Claude CLI. If you already have a gateway folder, point the app at it. On any other PC, enter the address and the token.

**Ubuntu.**

```sh
sudo apt install ./SayType_x.y.z_amd64.deb
```

On Wayland, GNOME does not let one app type into another, so setup asks for permission once. In the **Remote Desktop** window, turn on **Allow Remote Interaction**, leave **Remember This Selection** on and click **Share**. SayType uses it to press the paste, undo and selection keys. Without it, SayType puts the text on the clipboard.

## Build and test

You need Node 22, pnpm 10 and stable Rust. On Windows, use the MSVC build tools. On Ubuntu, install the packages listed in [the CI workflow](../.github/workflows/desktop.yml).

```sh
pnpm install
pnpm tauri dev        # run it
pnpm tauri build      # make the installer or the .deb
pnpm test             # the web UI
cargo test --workspace
```

`pnpm ui` opens the UI in a browser with made-up data, so you can work on it without the native side.

Two variables help with testing. `SAYTYPE_DATA_DIR` keeps a second copy's data apart. In a debug build, `SAYTYPE_TEST_WAV` replaces the microphone with a file.

## How it is built

| Part | Owns |
| --- | --- |
| `core/` | Everything that needs no window: the session state machine, prompts, the gateway client, history, statistics and the dictionary learner. It mirrors the Android app, and a test compares the prompts of the two. |
| `app/` | The Tauri app: the engine that runs a session, the microphone, the shortcuts, the windows and the gateway process. |
| `app/src/desk/` | Other apps' text fields. `windows.rs` and `linux.rs` offer the same functions. |
| `ui/` | The React pages and the floating bar. `src/api.ts` is the whole contract with the Rust side. |

**Reading and typing.** At the start of a session the engine reads the focused field through UI Automation or AT-SPI. It pastes the result and then puts your clipboard back. If you moved to another window or field, or the text you wanted to edit has changed, it leaves the result on the clipboard instead.

**GNOME on Wayland.** The app runs through XWayland, because only X11 windows may float above others and use the clipboard from the background. The keys go through the Remote Desktop portal. The shortcuts are GNOME custom shortcuts that run `saytype --press dictate`.

**GNOME on X11.** X11 lets SayType press keys itself, so there is no permission to give. X11 also names the window with the focus, because apps there report a lost focus whenever a shortcut is held.

## Limits

- Programs that run as administrator on Windows do not accept input from SayType. The text goes to the clipboard.
- Some apps do not describe their text. Dictation works there, but spacing around the cursor is not adjusted and only a selection can be edited.
- On Wayland, some apps do not tell the system when they get the focus. If you switch straight from one of them to another while SayType works, it cannot notice, and types into the second one.
- KDE, Sway and other Linux desktops are untested.

The code that types into Windows apps started from ideas in [OpenTypeless](https://github.com/tover0314-w/opentypeless), under its [MIT license](licenses/OpenTypeless-MIT.txt).
