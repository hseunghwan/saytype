//! What an X11 session answers directly: the window with the focus and its program. It also takes key presses
//! without asking the user.
use std::sync::{Mutex, OnceLock};
use std::thread::sleep;
use std::time::Duration;
use x11rb::connection::Connection;
use x11rb::protocol::xproto::{Atom, AtomEnum, ConnectionExt, KEY_PRESS_EVENT, KEY_RELEASE_EVENT, KeyButMask, Window};
use x11rb::protocol::xtest::ConnectionExt as _;
use x11rb::rust_connection::RustConnection;

/// X11 numbers keys 8 higher than linux/input-event-codes.h.
const KEYCODE_OFFSET: i32 = 8;
const RELEASE_CHECKS: u32 = 50;

struct Display {
    connection: RustConnection,
    root: Window,
    active_window: Atom,
    pid: Atom,
}

static DISPLAY: Mutex<Option<Display>> = Mutex::new(None);

/// Whether the desktop itself runs on X11. SayType's own windows use X11 on Wayland too.
pub fn is_session() -> bool {
    static X11: OnceLock<bool> = OnceLock::new();
    *X11.get_or_init(|| match std::env::var("XDG_SESSION_TYPE").as_deref() {
        Ok("x11") => true,
        Ok("wayland") => false,
        _ => std::env::var_os("WAYLAND_DISPLAY").is_none() && std::env::var_os("DISPLAY").is_some(),
    })
}

type Answer<T> = Result<T, Box<dyn std::error::Error>>;

impl Display {
    fn open() -> Answer<Self> {
        let (connection, screen) = x11rb::connect(None)?;
        let root = connection.setup().roots[screen].root;
        let active_window = connection.intern_atom(false, b"_NET_ACTIVE_WINDOW")?.reply()?.atom;
        let pid = connection.intern_atom(false, b"_NET_WM_PID")?.reply()?.atom;
        Ok(Self { connection, root, active_window, pid })
    }

    fn number(&self, window: Window, property: Atom, kind: AtomEnum) -> Answer<u32> {
        let reply = self.connection.get_property(false, window, property, kind, 0, 1)?.reply()?;
        Ok(reply.value32().and_then(|mut values| values.next()).unwrap_or(0))
    }

    fn active(&self) -> Answer<Window> {
        self.number(self.root, self.active_window, AtomEnum::WINDOW)
    }
}

/// Opens the connection again after an error, because the old one may be dead.
fn with_display<T>(work: impl Fn(&Display) -> Answer<T>) -> Option<T> {
    let mut display = DISPLAY.lock().unwrap();
    if display.is_none() {
        *display = Display::open().map_err(|e| log::warn!("X11: {e}")).ok();
    }
    let result = work(display.as_ref()?);
    result
        .map_err(|e| {
            log::warn!("X11: {e}");
            *display = None;
        })
        .ok()
}

/// The window with the focus, or 0.
pub fn active() -> u32 {
    with_display(Display::active).unwrap_or(0)
}

/// The process of the window with the focus.
pub fn active_pid() -> Option<u32> {
    with_display(|d| match d.active()? {
        0 => Ok(0),
        window => d.number(window, d.pid, AtomEnum::CARDINAL),
    })
    .filter(|pid| *pid != 0)
}

/// The name of the program that opened the window.
pub fn class(window: u32) -> Option<String> {
    let value = with_display(|d| match window {
        0 => Ok(Vec::new()),
        _ => Ok(d.connection.get_property(false, window, AtomEnum::WM_CLASS, AtomEnum::STRING, 0, 64)?.reply()?.value),
    })?;
    class_name(&value)
}

/// The property holds the instance and the class, each with a zero at its end.
fn class_name(value: &[u8]) -> Option<String> {
    let name = value.split(|b| *b == 0).filter(|part| !part.is_empty()).nth(1)?;
    Some(String::from_utf8_lossy(name).into_owned())
}

/// Presses `keys` together, but only while the window `home` has the focus.
pub fn press(keys: &[i32], home: u64) -> bool {
    // A key of the shortcut that is still down would change what the pressed keys mean.
    let held = KeyButMask::SHIFT | KeyButMask::CONTROL | KeyButMask::MOD1 | KeyButMask::MOD4;
    let released = (0..RELEASE_CHECKS).any(|_| {
        let down = with_display(|d| Ok(d.connection.query_pointer(d.root)?.reply()?.mask));
        let free = down.is_some_and(|mask| u16::from(mask) & u16::from(held) == 0);
        if !free {
            sleep(Duration::from_millis(20));
        }
        free
    });
    released
        && with_display(|d| {
            let active = d.active()?;
            if active == 0 || u64::from(active) != home {
                return Ok(false);
            }
            let send = |kind: u8, key: i32| {
                let code = u8::try_from(key + KEYCODE_OFFSET)?;
                d.connection.xtest_fake_input(kind, code, 0, d.root, 0, 0, 0)?.check()?;
                Answer::Ok(())
            };
            for key in keys {
                send(KEY_PRESS_EVENT, *key)?;
            }
            for key in keys.iter().rev() {
                send(KEY_RELEASE_EVENT, *key)?;
            }
            Ok(true)
        })
        .unwrap_or(false)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn the_program_is_named_by_its_class() {
        assert_eq!(class_name(b"google-chrome\0Google-chrome\0").as_deref(), Some("Google-chrome"));
        assert_eq!(class_name(b""), None);
    }
}
