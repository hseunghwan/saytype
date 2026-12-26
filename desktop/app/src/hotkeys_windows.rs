use crate::app::Shared;
use crate::engine::{Action, Msg};
use saytype_core::settings::Shortcuts;
use serde::Serialize;
use std::sync::Mutex;
use std::time::Instant;
use tauri_plugin_global_shortcut::{Code, GlobalShortcutExt, Modifiers, Shortcut, ShortcutState};

pub const CAN_HOLD: bool = true;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Problem {
    Invalid,
    Duplicate,
    Taken,
}

#[derive(Default)]
pub struct Hotkeys {
    active: Mutex<Vec<Shortcut>>,
    cancel: Mutex<bool>,
}

fn parse(text: &str) -> Option<Shortcut> {
    let shortcut: Shortcut = text.parse().ok()?;
    let function_key = format!("{:?}", shortcut.key).strip_prefix('F').is_some_and(|n| n.parse::<u8>().is_ok());
    let modified = shortcut.mods.intersects(Modifiers::CONTROL | Modifiers::ALT | Modifiers::SUPER);
    (modified || function_key).then_some(shortcut)
}

fn escape() -> Shortcut {
    Shortcut::new(None, Code::Escape)
}

impl Hotkeys {
    /// Replaces the registered shortcuts. One that another program already owns is skipped and logged.
    pub fn apply(&self, app: &Shared, shortcuts: &Shortcuts) {
        let mut active = self.active.lock().unwrap();
        let manager = app.handle.global_shortcut();
        for shortcut in active.drain(..) {
            let _ = manager.unregister(shortcut);
        }
        let bindings =
            [(&shortcuts.dictate, Action::Dictate), (&shortcuts.edit, Action::Edit), (&shortcuts.translate, Action::Translate)];
        for (text, action) in bindings {
            let Some(shortcut) = parse(text) else { continue };
            let engine = app.engine.clone();
            let registered = manager.on_shortcut(shortcut, move |_, _, event| {
                let now = Instant::now();
                let _ = engine.send(match event.state() {
                    ShortcutState::Pressed => Msg::Press(action, now),
                    ShortcutState::Released => Msg::Release(action, now),
                });
            });
            match registered {
                Ok(()) => active.push(shortcut),
                Err(error) => log::warn!("cannot register {text}: {error}"),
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

    /// Esc belongs to other apps, so it is taken only while a session runs.
    pub fn set_cancel(&self, app: &Shared, wanted: bool) {
        let mut on = self.cancel.lock().unwrap();
        if *on == wanted {
            return;
        }
        let manager = app.handle.global_shortcut();
        let changed = if wanted {
            let engine = app.engine.clone();
            manager.on_shortcut(escape(), move |_, _, event| {
                if event.state() == ShortcutState::Pressed {
                    let _ = engine.send(Msg::Cancel);
                }
            })
        } else {
            manager.unregister(escape())
        };
        match changed {
            Ok(()) => *on = wanted,
            Err(error) => log::warn!("Esc: {error}"),
        }
    }

    pub fn problem(&self, app: &Shared, wanted: &str, others: [&str; 2]) -> Option<Problem> {
        let Some(shortcut) = parse(wanted) else { return Some(Problem::Invalid) };
        if others.iter().any(|o| parse(o) == Some(shortcut)) {
            return Some(Problem::Duplicate);
        }
        if self.active.lock().unwrap().contains(&shortcut) {
            return None;
        }
        let manager = app.handle.global_shortcut();
        match manager.register(shortcut) {
            Ok(()) => {
                let _ = manager.unregister(shortcut);
                None
            }
            Err(_) => Some(Problem::Taken),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_shortcut_needs_a_modifier_or_a_function_key() {
        for good in ["Ctrl+Alt+Space", "Ctrl+Alt+E", "Super+Shift+D", "F8", "Ctrl+Shift+Period", "Alt+Backquote"] {
            assert!(parse(good).is_some(), "{good}");
        }
        for bad in ["", "E", "Shift+E", "Ctrl+Alt", "nonsense"] {
            assert!(parse(bad).is_none(), "{bad}");
        }
    }
}
