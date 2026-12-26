//! GNOME runs `saytype --press …` for each shortcut. That process hands the press to the running app and ends.
//! GNOME reports no release, so a shortcut starts a recording and a second press ends it.
use crate::app::Shared;
use crate::engine::{Action, Msg};
use saytype_core::settings::Shortcuts;
use serde::Serialize;
use std::io::{Read, Write};
use std::os::unix::net::{UnixListener, UnixStream};
use std::path::PathBuf;
use std::process::Command;
use std::sync::Mutex;
use std::time::{Duration, Instant};

pub const CAN_HOLD: bool = false;

const MEDIA_KEYS: &str = "org.gnome.settings-daemon.plugins.media-keys";
const FOLDER: &str = "/org/gnome/settings-daemon/plugins/media-keys/custom-keybindings/";
/// A held shortcut repeats: the first time after half a second, then quickly.
const REPEAT: Duration = Duration::from_millis(700);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Problem {
    Invalid,
    Duplicate,
    Taken,
}

#[derive(Default)]
pub struct Hotkeys {}

impl Hotkeys {
    pub fn apply(&self, _: &Shared, shortcuts: &Shortcuts) {
        let bindings = [("dictate", &shortcuts.dictate), ("edit", &shortcuts.edit), ("translate", &shortcuts.translate)];
        for (name, shortcut) in bindings {
            if let Err(error) = bind(name, gnome_name(shortcut).as_deref()) {
                log::warn!("shortcut {name}: {error}");
            }
        }
    }

    pub fn pause(&self, app: &Shared, paused: bool) {
        if paused {
            self.apply(app, &Shortcuts { dictate: String::new(), edit: String::new(), translate: String::new() });
        } else {
            self.apply(app, &app.settings().shortcuts);
        }
    }

    /// GNOME has no way to take Esc for a while. The overlay has a cancel button.
    pub fn set_cancel(&self, _: &Shared, _: bool) {}

    pub fn problem(&self, _: &Shared, wanted: &str, others: [&str; 2]) -> Option<Problem> {
        let Some(name) = gnome_name(wanted) else { return Some(Problem::Invalid) };
        if others.iter().any(|o| gnome_name(o).as_ref() == Some(&name)) {
            return Some(Problem::Duplicate);
        }
        taken(&name).then_some(Problem::Taken)
    }
}

fn gsettings(arguments: &[&str]) -> std::io::Result<String> {
    let output = Command::new("gsettings").args(arguments).output()?;
    if output.status.success() {
        Ok(String::from_utf8_lossy(&output.stdout).trim().to_string())
    } else {
        Err(std::io::Error::other(String::from_utf8_lossy(&output.stderr).trim().to_string()))
    }
}

/// A string the way `gsettings` reads it.
fn quoted(text: &str) -> String {
    format!("'{}'", text.replace('\\', "\\\\").replace('\'', "\\'"))
}

fn paths(list: &str) -> Vec<String> {
    list.split('\'').skip(1).step_by(2).map(Into::into).collect()
}

/// Adds, changes or (with `None`) removes SayType's own entry. The user's other shortcuts stay as they are.
fn bind(name: &str, shortcut: Option<&str>) -> std::io::Result<()> {
    let path = format!("{FOLDER}saytype-{name}/");
    let old = paths(&gsettings(&["get", MEDIA_KEYS, "custom-keybindings"])?);
    let mut new = old.clone();
    new.retain(|p| *p != path);
    if let Some(shortcut) = shortcut {
        let schema = format!("{MEDIA_KEYS}.custom-keybinding:{path}");
        let program = std::env::current_exe()?;
        gsettings(&["set", &schema, "name", &quoted(&format!("SayType {name}"))])?;
        gsettings(&["set", &schema, "command", &quoted(&format!("\"{}\" --press {name}", program.display()))])?;
        gsettings(&["set", &schema, "binding", &quoted(shortcut)])?;
        new.push(path);
    }
    if new.len() == old.len() && new.iter().all(|p| old.contains(p)) {
        return Ok(());
    }
    let list: Vec<_> = new.iter().map(|p| quoted(p)).collect();
    gsettings(&["set", MEDIA_KEYS, "custom-keybindings", &format!("[{}]", list.join(", "))]).map(drop)
}

/// Whether GNOME or another custom shortcut already uses it.
fn taken(name: &str) -> bool {
    let schemas = [MEDIA_KEYS, "org.gnome.desktop.wm.keybindings", "org.gnome.shell.keybindings", "org.gnome.mutter.keybindings"];
    let wanted = quoted(name).to_lowercase();
    let used = |schema: &str| gsettings(&["list-recursively", schema]).is_ok_and(|l| l.to_lowercase().contains(&wanted));
    let custom = gsettings(&["get", MEDIA_KEYS, "custom-keybindings"]).map(|l| paths(&l)).unwrap_or_default();
    schemas.into_iter().any(used)
        || custom.iter().filter(|p| !p.contains("/saytype-")).any(|p| used(&format!("{MEDIA_KEYS}.custom-keybinding:{p}")))
}

/// `Ctrl+Alt+Space` as GNOME writes it: `<Control><Alt>space`.
fn gnome_name(shortcut: &str) -> Option<String> {
    let mut parts: Vec<&str> = shortcut.split('+').map(str::trim).collect();
    let key = parts.pop()?;
    let mut name = String::new();
    let mut strong = false;
    for part in parts {
        let (text, counts) = match part {
            "Ctrl" => ("<Control>", true),
            "Alt" => ("<Alt>", true),
            "Super" => ("<Super>", true),
            "Shift" => ("<Shift>", false),
            _ => return None,
        };
        name.push_str(text);
        strong |= counts;
    }
    let function_key = key.strip_prefix('F').is_some_and(|n| n.parse::<u8>().is_ok_and(|n| (1..=24).contains(&n)));
    let key = match key {
        "Space" => "space".into(),
        "Comma" => "comma".into(),
        "Period" => "period".into(),
        "Slash" => "slash".into(),
        "Semicolon" => "semicolon".into(),
        "Quote" => "apostrophe".into(),
        "Backquote" => "grave".into(),
        "Minus" => "minus".into(),
        "Equal" => "equal".into(),
        "BracketLeft" => "bracketleft".into(),
        "BracketRight" => "bracketright".into(),
        "Backslash" => "backslash".into(),
        "Enter" => "Return".into(),
        "Backspace" => "BackSpace".into(),
        "ArrowUp" | "ArrowDown" | "ArrowLeft" | "ArrowRight" => key["Arrow".len()..].to_string(),
        "Home" | "End" | "Insert" | "Delete" | "Tab" => key.to_string(),
        "PageUp" => "Page_Up".into(),
        "PageDown" => "Page_Down".into(),
        _ if key.strip_prefix("Numpad").is_some_and(|n| n.len() == 1 && n.as_bytes()[0].is_ascii_digit()) => {
            key.replace("Numpad", "KP_")
        }
        _ if function_key => key.to_string(),
        _ if key.len() == 1 && key.as_bytes()[0].is_ascii_alphanumeric() => key.to_lowercase(),
        _ => return None,
    };
    (strong || function_key).then(|| name + &key)
}

fn socket() -> Option<PathBuf> {
    std::env::var_os("XDG_RUNTIME_DIR").map(|dir| PathBuf::from(dir).join("saytype.sock"))
}

/// Hands a press to the running app. False when there is none.
pub fn hand_over(action: &str) -> bool {
    socket().and_then(|path| UnixStream::connect(path).ok()).is_some_and(|mut s| s.write_all(action.as_bytes()).is_ok())
}

/// Takes the presses that `hand_over` sends.
pub fn listen(app: &Shared) -> std::io::Result<()> {
    let Some(path) = socket() else { return Ok(()) };
    let _ = std::fs::remove_file(&path);
    let listener = UnixListener::bind(path)?;
    let engine = app.engine.clone();
    let last: Mutex<Option<Instant>> = Mutex::new(None);
    std::thread::spawn(move || {
        for mut stream in listener.incoming().flatten() {
            let mut action = String::new();
            let _ = stream.set_read_timeout(Some(Duration::from_millis(200)));
            let _ = stream.read_to_string(&mut action);
            let repeated = last.lock().unwrap().replace(Instant::now()).is_some_and(|l| l.elapsed() < REPEAT);
            if let Some(action) = Action::parse(&action).filter(|_| !repeated) {
                let _ = engine.send(Msg::Press(action, Instant::now()));
            }
        }
    });
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn shortcuts_are_written_the_gnome_way() {
        assert_eq!(gnome_name("Ctrl+Alt+Space").as_deref(), Some("<Control><Alt>space"));
        assert_eq!(gnome_name("Ctrl+Alt+Shift+Space").as_deref(), Some("<Control><Alt><Shift>space"));
        assert_eq!(gnome_name("Super+E").as_deref(), Some("<Super>e"));
        assert_eq!(gnome_name("Ctrl+ArrowUp").as_deref(), Some("<Control>Up"));
        assert_eq!(gnome_name("Alt+Numpad1").as_deref(), Some("<Alt>KP_1"));
        assert_eq!(gnome_name("F8").as_deref(), Some("F8"));
        for bad in ["", "E", "Shift+E", "Ctrl+", "Ctrl+Nope"] {
            assert_eq!(gnome_name(bad), None, "{bad}");
        }
    }

    #[test]
    fn quotes_in_a_program_path_are_escaped() {
        assert_eq!(quoted(r#""/home/o'neil/saytype" --press edit"#), r#"'"/home/o\'neil/saytype" --press edit'"#);
    }

    #[test]
    fn the_list_of_custom_shortcuts_is_read() {
        assert!(paths("@as []").is_empty());
        assert_eq!(paths("['/a/', '/b/']"), ["/a/", "/b/"]);
    }
}
