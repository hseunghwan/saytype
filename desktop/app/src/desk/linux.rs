//! GNOME on Wayland. No app may look at or type into another one directly, so this uses three services:
//! AT-SPI (the accessibility bus) to read the focused field, the X11 clipboard through XWayland, which GNOME mirrors
//! to every app, and the Remote Desktop portal to press the paste keys after the user has allowed it.
//! In an X11 session the last one is not needed, and X11 itself knows which window has the focus.
use super::{Field, MAX_SIDE, Turn, Window, x11};
use arboard::{Clipboard, LinuxClipboardKind, SetExtLinux};
use ashpd::desktop::PersistMode;
use ashpd::desktop::remote_desktop::{DeviceType, KeyState, RemoteDesktop, SelectDevicesOptions};
use ashpd::zbus::message::Type;
use ashpd::zbus::{self, Connection, MatchRule, Message, MessageStream, OwnedObjectPath, OwnedVariant, Variant};
use futures_util::StreamExt;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};
use std::thread::{sleep, spawn};
use std::time::Duration;
use tauri::async_runtime::block_on;
use tokio::time::timeout;

const READ_TIMEOUT: Duration = Duration::from_millis(400);
const RESTORE_DELAY: Duration = Duration::from_millis(700);
/// The user needs time to read the permission dialog.
const DIALOG_TIMEOUT: Duration = Duration::from_secs(180);
const PASTE_TIMEOUT: Duration = Duration::from_secs(5);

// Key codes from linux/input-event-codes.h.
const KEY_LEFTCTRL: i32 = 29;
const KEY_A: i32 = 30;
const KEY_LEFTSHIFT: i32 = 42;
const KEY_Z: i32 = 44;
const KEY_INSERT: i32 = 110;

// ---- Reading -------------------------------------------------------------------------------------------------------

/// An object on the accessibility bus.
#[derive(Debug, Clone, PartialEq, Eq)]
struct Node {
    app: String,
    path: String,
}

#[derive(Default)]
struct Focus {
    field: Option<Node>,
    window: Option<Node>,
    own_window: bool,
    /// Goes up whenever another window gets the focus.
    changes: u64,
}

static FOCUS: Mutex<Focus> = Mutex::new(Focus { field: None, window: None, own_window: false, changes: 0 });

/// The last field that had the focus in one app.
#[derive(Debug, Clone)]
struct Recent {
    field: Node,
    program: Program,
    /// Its app said that the focus went away.
    lost: bool,
}

/// Only for X11, newest last. While a shortcut is held there, every app says its field and window lost the focus,
/// although they did not. So the active window decides which of these fields counts.
static RECENT: Mutex<Vec<Recent>> = Mutex::new(Vec::new());
const MAX_RECENT: usize = 32;
const FOCUS_CHECKS: u32 = 25;
static BUS: OnceLock<Connection> = OnceLock::new();

const TEXT: &str = "org.a11y.atspi.Text";
const ACCESSIBLE: &str = "org.a11y.atspi.Accessible";
const ROLE_PASSWORD_TEXT: u32 = 40;
const ROLE_TERMINAL: u32 = 60;
/// Bit of `ATSPI_STATE_EDITABLE` in the state set.
const STATE_EDITABLE: u32 = 7;

/// Follows the focus from now on. Without the accessibility bus SayType still types, but cannot read fields.
pub async fn watch_focus() {
    if let Err(error) = follow_focus().await {
        log::warn!("accessibility bus: {error}");
    }
}

async fn follow_focus() -> zbus::Result<()> {
    let session = Connection::session().await?;
    let reply = session.call_method(Some("org.a11y.Bus"), "/org/a11y/bus", Some("org.a11y.Bus"), "GetAddress", &()).await?;
    let address: String = reply.body().deserialize()?;
    let bus = zbus::connection::Builder::address(address.as_str()).build().await?;
    for event in ["object:state-changed:focused", "window:activate", "window:deactivate"] {
        bus.call_method(
            Some("org.a11y.atspi.Registry"),
            "/org/a11y/atspi/registry",
            Some("org.a11y.atspi.Registry"),
            "RegisterEvent",
            &(event, Vec::<String>::new(), ""),
        )
        .await?;
    }
    let focused = MatchRule::builder()
        .msg_type(Type::Signal)
        .interface("org.a11y.atspi.Event.Object")
        .member("StateChanged")
        .arg(0, "focused")
        .build()?;
    let activated = MatchRule::builder().msg_type(Type::Signal).interface("org.a11y.atspi.Event.Window").build()?;
    let _ = BUS.set(bus.clone());
    // One stream for both, because their order matters.
    let mut events = MessageStream::from(&bus);
    let filter = zbus::fdo::DBusProxy::new(&bus).await?;
    filter.add_match_rule(focused).await?;
    filter.add_match_rule(activated).await?;
    let mut programs = HashMap::new();
    while let Some(Ok(message)) = events.next().await {
        let header = message.header();
        let (Some(app), Some(path), Some(member)) = (header.sender(), header.path(), header.member()) else { continue };
        let node = Node { app: app.to_string(), path: path.to_string() };
        let program = match programs.get(&node.app) {
            Some(program) => *program,
            None => {
                let program = program(&filter, app).await;
                programs.insert(node.app.clone(), program);
                program
            }
        };
        if x11::is_session() {
            if member.as_str().eq_ignore_ascii_case("statechanged") {
                remember(&mut RECENT.lock().unwrap(), node, program, gained(&message));
            }
            continue;
        }
        let is_own = program.belongs_to(std::process::id());
        let mut focus = FOCUS.lock().unwrap();
        // GTK 4 writes these names in lower case, the others with a capital.
        match member.as_str().to_ascii_lowercase().as_str() {
            "activate" => {
                // The field of the window before this one no longer has the focus.
                if focus.field.as_ref().is_some_and(|f| f.app != node.app) {
                    focus.field = None;
                }
                focus.window = Some(node);
                focus.own_window = is_own;
                focus.changes += 1;
            }
            "deactivate" if focus.window.as_ref() == Some(&node) => {
                *focus = Focus { changes: focus.changes + 1, ..Default::default() };
            }
            // A click on the overlay moves the focus inside it, but the user's window keeps the keyboard.
            "statechanged" if is_own && !focus.own_window => {}
            "statechanged" if gained(&message) => focus.field = Some(node),
            "statechanged" if focus.field.as_ref() == Some(&node) => focus.field = None,
            _ => {}
        }
    }
    Ok(())
}

/// The process behind a name on the bus, and the one that started it.
#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
struct Program {
    pid: u32,
    parent: u32,
}

impl Program {
    /// Web pages can come from a helper process, while the window belongs to the browser that started it.
    fn belongs_to(self, pid: u32) -> bool {
        self.pid == pid || self.parent == pid
    }
}

async fn program(bus: &zbus::fdo::DBusProxy<'_>, name: &zbus::names::UniqueName<'_>) -> Program {
    let Ok(pid) = bus.get_connection_unix_process_id(name.clone().into()).await else { return Program::default() };
    let parent = std::fs::read_to_string(format!("/proc/{pid}/stat")).ok().and_then(|stat| {
        // The name in brackets can hold spaces, so count from its end.
        stat.rsplit_once(')')?.1.split_whitespace().nth(1)?.parse::<u32>().ok()
    });
    Program { pid, parent: parent.unwrap_or(0) }
}

fn remember(recent: &mut Vec<Recent>, field: Node, program: Program, gained: bool) {
    if !gained {
        recent.iter_mut().filter(|r| r.field == field).for_each(|r| r.lost = true);
        return;
    }
    recent.retain(|r| r.field.app != field.app);
    recent.push(Recent { field, program, lost: false });
    if recent.len() > MAX_RECENT {
        recent.remove(0);
    }
}

fn recent_of(recent: &[Recent], pid: u32) -> Option<&Recent> {
    recent.iter().rev().find(|r| r.program.belongs_to(pid))
}

/// Whether the field in the active window has its focus back. A field that nobody described counts as focused.
fn field_is_focused() -> bool {
    x11::active_pid().is_none_or(|pid| recent_of(&RECENT.lock().unwrap(), pid).is_none_or(|r| !r.lost))
}

/// The focused field as an object on the bus.
fn field_node() -> Option<Node> {
    if x11::is_session() {
        let pid = x11::active_pid()?;
        return recent_of(&RECENT.lock().unwrap(), pid).map(|r| r.field.clone());
    }
    FOCUS.lock().unwrap().field.clone()
}

/// The event starts with the state name and 1 for gained or 0 for lost. What follows depends on the toolkit.
fn gained(event: &Message) -> bool {
    let body = event.body();
    body.deserialize::<(String, i32, i32, Variant, HashMap<String, OwnedVariant>)>().is_ok_and(|b| b.1 == 1)
        || body.deserialize::<(String, i32, i32, Variant, (String, OwnedObjectPath))>().is_ok_and(|b| b.1 == 1)
}

/// Asks the accessibility bus and gives up when the app does not answer.
fn ask<T>(work: impl Future<Output = zbus::Result<T>>) -> Option<T> {
    block_on(async { timeout(READ_TIMEOUT, work).await.ok()?.ok() })
}

async fn call<B, R>(node: &Node, interface: &str, method: &str, body: &B) -> zbus::Result<R>
where
    B: serde::ser::Serialize + zbus::wire::DynamicType,
    R: for<'a> zbus::wire::DynamicDeserialize<'a>,
{
    let bus = BUS.get().ok_or(zbus::Error::InterfaceNotFound)?;
    let reply = bus.call_method(Some(node.app.as_str()), node.path.as_str(), Some(interface), method, body).await?;
    reply.body().deserialize()
}

async fn property<T: TryFrom<OwnedVariant>>(node: &Node, interface: &str, name: &str) -> zbus::Result<T> {
    let value: OwnedVariant = call(node, "org.freedesktop.DBus.Properties", "Get", &(interface, name)).await?;
    T::try_from(value).map_err(|_| zbus::Error::InterfaceNotFound)
}

pub fn window() -> Window {
    if x11::is_session() {
        let id = x11::active();
        return Window { id: id.into(), app: x11::class(id) };
    }
    let (node, id) = front();
    let app = node.and_then(|node| {
        let root = Node { path: "/org/a11y/atspi/accessible/root".into(), ..node };
        ask(property::<String>(&root, ACCESSIBLE, "Name")).filter(|n| !n.is_empty())
    });
    Window { id, app }
}

/// The window with the focus and its id. An app without accessibility has no node. Its id then changes when the focus
/// moves through an app that has it, which is all that can be known.
fn front() -> (Option<Node>, u64) {
    let focus = FOCUS.lock().unwrap();
    let mut hash = std::hash::DefaultHasher::new();
    match &focus.window {
        Some(node) => std::hash::Hash::hash(&(&node.app, &node.path), &mut hash),
        None => std::hash::Hash::hash(&focus.changes, &mut hash),
    }
    (focus.window.clone(), std::hash::Hasher::finish(&hash))
}

/// The focused field, or `None` when the app does not describe it.
pub fn field() -> Option<Field> {
    let node = field_node()?;
    ask(read(node))
}

async fn read(node: Node) -> zbus::Result<Field> {
    let id = format!("{}{}", node.app, node.path);
    let role: u32 = call(&node, ACCESSIBLE, "GetRole", &()).await?;
    if role == ROLE_PASSWORD_TEXT {
        return Ok(Field { id, password: true, ..Default::default() });
    }
    if role == ROLE_TERMINAL {
        // The text is the whole screen, which is not what a dictation continues or an edit changes.
        return Ok(Field { id, ..Default::default() });
    }
    let length: i32 = property(&node, TEXT, "CharacterCount").await?;
    let caret: i32 = property(&node, TEXT, "CaretOffset").await?;
    let states: Vec<u32> = call(&node, ACCESSIBLE, "GetState", &()).await?;
    let selections: i32 = call(&node, TEXT, "GetNSelections", &()).await?;
    let (start, end) = match selections {
        0 => (caret, caret),
        _ => call::<_, (i32, i32)>(&node, TEXT, "GetSelection", &(0i32)).await?,
    };
    let (start, end) = (start.min(end).clamp(0, length), start.max(end).clamp(0, length));
    let side = MAX_SIDE as i32;
    let (from, to) = ((start - side).max(0), (end + side).min(length));
    let text = async |a: i32, b: i32| call::<_, String>(&node, TEXT, "GetText", &(a, b)).await;
    Ok(Field {
        id,
        before: clean(text(from, start).await?),
        selected: clean(text(start, end).await?),
        after: clean(text(end, to).await?),
        read_only: states.first().is_some_and(|s| s & (1 << STATE_EDITABLE) == 0),
        complete: from == 0 && to == length,
        ..Default::default()
    })
}

fn clean(text: String) -> String {
    text.replace(['\u{FFFC}', '\u{200B}'], "")
}

// ---- Keys ----------------------------------------------------------------------------------------------------------

/// Where GNOME's answer to the permission dialog is kept. Newer versions replace the token at every use.
static TOKEN: OnceLock<PathBuf> = OnceLock::new();

pub fn set_data_dir(dir: &Path) {
    let _ = TOKEN.set(dir.join("paste-token"));
}

fn token() -> Option<String> {
    std::fs::read_to_string(TOKEN.get()?).ok().filter(|t| !t.is_empty())
}

fn keep_token(token: &str) {
    use std::io::Write;
    use std::os::unix::fs::OpenOptionsExt;
    let Some(path) = TOKEN.get() else { return };
    let file = std::fs::OpenOptions::new().write(true).create(true).truncate(true).mode(0o600).open(path);
    if let Err(error) = file.and_then(|mut f| f.write_all(token.as_bytes())) {
        log::error!("cannot keep the paste permission: {error}");
    }
}

enum Pressed {
    Done,
    /// The user switched to another window before the keys went out.
    Moved,
}

/// Opens a portal session, presses `keys` together and closes it. GNOME shows its dialog when no token is left.
/// With `home` it presses nothing unless that window still has the focus.
async fn press(keys: &[i32], home: Option<u64>, limit: Duration) -> Option<Pressed> {
    let portal = RemoteDesktop::new().await.map_err(|e| log::warn!("remote desktop portal: {e}")).ok()?;
    let session = portal.create_session(Default::default()).await.map_err(|e| log::warn!("portal session: {e}")).ok()?;
    let work = async {
        let options = SelectDevicesOptions::default()
            .set_devices(DeviceType::KEYBOARD)
            .set_persist_mode(PersistMode::ExplicitlyRevoked)
            .set_restore_token(token().as_deref());
        portal.select_devices(&session, options).await?.response()?;
        let granted = portal.start(&session, None, Default::default()).await?.response()?;
        if let Some(token) = granted.restore_token() {
            keep_token(token);
        }
        if home.is_some_and(|home| front().1 != home) {
            return Ok(Pressed::Moved);
        }
        for key in keys {
            portal.notify_keyboard_keycode(&session, *key, KeyState::Pressed, Default::default()).await?;
        }
        for key in keys.iter().rev() {
            portal.notify_keyboard_keycode(&session, *key, KeyState::Released, Default::default()).await?;
        }
        Ok::<_, ashpd::Error>(Pressed::Done)
    };
    let result = timeout(limit, work).await;
    // Also takes away a dialog that is still open.
    let _ = session.close().await;
    match result {
        Ok(Ok(pressed)) => Some(pressed),
        Ok(Err(error)) => {
            log::warn!("remote desktop portal: {error}");
            if matches!(error, ashpd::Error::Response(_)) {
                forget_token();
            }
            None
        }
        // With a valid token GNOME answers at once, so it was asking the user again.
        Err(_) => {
            log::warn!("the paste permission is no longer valid");
            forget_token();
            None
        }
    }
}

fn forget_token() {
    if let Some(path) = TOKEN.get() {
        let _ = std::fs::remove_file(path);
    }
}

fn press_now(keys: &[i32], home: u64) -> bool {
    if x11::is_session() {
        let focused = (0..FOCUS_CHECKS).any(|_| {
            let focused = field_is_focused();
            if !focused {
                sleep(Duration::from_millis(20));
            }
            focused
        });
        return focused && x11::press(keys, home);
    }
    // Without a token GNOME would open its dialog in the middle of the user's work.
    token().is_some() && matches!(block_on(press(keys, Some(home), PASTE_TIMEOUT)), Some(Pressed::Done))
}

pub fn select_all(home: u64) -> bool {
    press_now(&[KEY_LEFTCTRL, KEY_A], home)
}

pub fn select_all_directly() -> bool {
    let Some(node) = field_node() else { return false };
    ask(async {
        let length: i32 = property(&node, TEXT, "CharacterCount").await?;
        call::<_, bool>(&node, TEXT, "AddSelection", &(0i32, length)).await
    })
    .unwrap_or(false)
}

pub fn undo(home: u64) -> bool {
    press_now(&[KEY_LEFTCTRL, KEY_Z], home)
}

// ---- Clipboard -----------------------------------------------------------------------------------------------------

/// The X11 clipboard lives in the process that filled it, so this one stays open.
static CLIPBOARD: Mutex<Option<Clipboard>> = Mutex::new(None);

fn with_clipboard<T>(work: impl FnOnce(&mut Clipboard) -> Result<T, arboard::Error>) -> Option<T> {
    let mut clipboard = CLIPBOARD.lock().unwrap();
    if clipboard.is_none() {
        *clipboard = Clipboard::new().map_err(|e| log::warn!("clipboard: {e}")).ok();
    }
    work(clipboard.as_mut()?).ok()
}

enum Saved {
    Files(Vec<PathBuf>),
    Html(String, String),
    Text(String),
    Image(arboard::ImageData<'static>),
}

fn save() -> Option<Saved> {
    if let Some(files) = with_clipboard(|c| c.get().file_list()).filter(|f| !f.is_empty()) {
        return Some(Saved::Files(files));
    }
    let text = with_clipboard(|c| c.get_text());
    match (with_clipboard(|c| c.get().html()), text) {
        (Some(html), Some(text)) => Some(Saved::Html(html, text)),
        (_, Some(text)) => Some(Saved::Text(text)),
        _ => with_clipboard(|c| c.get_image()).map(Saved::Image),
    }
}

fn restore(saved: Option<Saved>) {
    with_clipboard(|c| match saved {
        Some(Saved::Files(files)) => c.set().file_list(&files),
        Some(Saved::Html(html, text)) => c.set_html(html, Some(text)),
        Some(Saved::Text(text)) => c.set_text(text),
        Some(Saved::Image(image)) => c.set_image(image),
        None => c.clear(),
    });
}

/// Pastes `text` in the focused field of the window `home` with Shift+Insert, which also works in terminals.
/// When that fails, the text stays on the clipboard.
pub fn paste(text: &str, home: u64, over_selection: bool) -> bool {
    let turn = Turn::take();
    let saved = save();
    // Terminals take Shift+Insert from the primary selection. Filling that makes other apps drop their selection.
    let primary = !over_selection && may_be_terminal();
    let set = with_clipboard(|c| {
        if primary {
            c.set().clipboard(LinuxClipboardKind::Primary).text(text)?;
        }
        // Clipboard managers would keep every dictation otherwise.
        c.set().exclude_from_history().text(text)
    });
    if set.is_none() {
        return false;
    }
    sleep(Duration::from_millis(60)); // GNOME needs a moment to pass the clipboard on to Wayland apps.
    if !press_now(&[KEY_LEFTSHIFT, KEY_INSERT], home) {
        return false;
    }
    let ours = text.to_string();
    spawn(move || {
        sleep(RESTORE_DELAY);
        if with_clipboard(|c| c.get_text()).as_ref() == Some(&ours) {
            restore(saved);
        }
        drop(turn);
    });
    true
}

fn may_be_terminal() -> bool {
    let Some(node) = field_node() else { return true };
    ask(call::<_, u32>(&node, ACCESSIBLE, "GetRole", &())).is_none_or(|role| role == ROLE_TERMINAL)
}

/// Copies the selection of an app that does not describe its text. `None` when nothing is selected.
/// Uses Ctrl+Insert, because Ctrl+C would stop a program running in a terminal.
pub fn copy_selection(home: u64) -> Option<String> {
    const EMPTY: &str = "\u{200B}";
    let _turn = Turn::take();
    let saved = save();
    with_clipboard(|c| c.set_text(EMPTY))?;
    sleep(Duration::from_millis(60));
    let pressed = press_now(&[KEY_LEFTCTRL, KEY_INSERT], home);
    sleep(Duration::from_millis(150));
    let text = pressed.then(|| with_clipboard(|c| c.get().text())).flatten();
    restore(saved);
    text.filter(|t| t != EMPTY).filter(|t| super::is_selection(t))
}

pub fn copy_text(text: &str) -> bool {
    let _turn = Turn::take();
    with_clipboard(|c| c.set_text(text)).is_some()
}

// ---- Permission ----------------------------------------------------------------------------------------------------

/// Whether GNOME asks the user before SayType may press keys.
pub fn needs_paste_permission() -> bool {
    !x11::is_session()
}

pub async fn paste_permission() -> bool {
    !needs_paste_permission() || token().is_some()
}

/// Shows GNOME's dialog. Pressing Shift alone does nothing, so it is a harmless way to ask.
pub async fn request_paste_permission() -> bool {
    !needs_paste_permission() || press(&[KEY_LEFTSHIFT], None, DIALOG_TIMEOUT).await.is_some() && token().is_some()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn node(app: &str, path: &str) -> Node {
        Node { app: app.into(), path: path.into() }
    }

    #[test]
    fn a_held_shortcut_does_not_lose_the_field_on_x11() {
        let (editor, shell) = (Program { pid: 10, parent: 1 }, Program { pid: 20, parent: 1 });
        let mut recent = Vec::new();
        remember(&mut recent, node(":1", "/text"), editor, true);
        remember(&mut recent, node(":2", "/button"), shell, true);
        remember(&mut recent, node(":1", "/text"), editor, false);
        let found = recent_of(&recent, 10).unwrap();
        assert_eq!((found.field.path.as_str(), found.lost), ("/text", true));
        remember(&mut recent, node(":1", "/other"), editor, true);
        let found = recent_of(&recent, 10).unwrap();
        assert_eq!((found.field.path.as_str(), found.lost), ("/other", false));
        assert!(recent_of(&recent, 30).is_none(), "an app that does not describe its fields");
    }

    #[test]
    fn a_web_page_belongs_to_the_browser_that_started_its_process() {
        let mut recent = Vec::new();
        remember(&mut recent, node(":1", "/page"), Program { pid: 11, parent: 10 }, true);
        assert_eq!(recent_of(&recent, 10).unwrap().field.path, "/page");
        remember(&mut recent, node(":2", "/address"), Program { pid: 10, parent: 1 }, true);
        assert_eq!(recent_of(&recent, 10).unwrap().field.path, "/address");
    }

    /// Needs a GNOME session and someone to answer its dialog: `cargo test -- --ignored gnome`.
    #[test]
    #[ignore = "needs a GNOME session"]
    fn gnome_grants_the_paste_permission_and_keeps_it() {
        let dir = std::env::var_os("SAYTYPE_DATA_DIR").expect("SAYTYPE_DATA_DIR");
        set_data_dir(Path::new(&dir));
        assert!(block_on(request_paste_permission()));
        assert!(press_now(&[KEY_LEFTSHIFT], front().1), "the second time needs no dialog");
    }
}
