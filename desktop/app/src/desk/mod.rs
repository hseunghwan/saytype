//! The other apps on the screen: which field has the focus, what it holds, and how to put text in it.
//! Every function here can block, so call them from a blocking task.
#[cfg(target_os = "linux")]
mod linux;
#[cfg(target_os = "linux")]
pub use linux::*;
#[cfg(windows)]
mod windows;
#[cfg(target_os = "linux")]
mod x11;
#[cfg(windows)]
pub use windows::*;

use std::sync::{Condvar, Mutex};

static BUSY: Mutex<bool> = Mutex::new(false);
static FREED: Condvar = Condvar::new();

/// Only one paste or copy uses the clipboard at a time, including the wait before it is restored.
struct Turn;

impl Turn {
    fn take() -> Self {
        let mut busy = FREED.wait_while(BUSY.lock().unwrap(), |busy| *busy).unwrap();
        *busy = true;
        Self
    }
}

impl Drop for Turn {
    fn drop(&mut self) {
        *BUSY.lock().unwrap() = false;
        FREED.notify_one();
    }
}

/// How much text to read on each side of the cursor.
pub const MAX_SIDE: usize = 4_000;

/// The focused field. The default value is a field that could not be read.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Field {
    /// Stays the same while the same field has the focus.
    pub id: String,
    pub before: String,
    pub selected: String,
    pub after: String,
    /// The app says the user cannot type here, such as the body of a web page.
    pub read_only: bool,
    /// `before` and `after` reach both ends of the text.
    pub complete: bool,
    pub password: bool,
    /// Only the text is known, not the cursor or the selection. All of it is in `before`.
    pub cursor_unknown: bool,
}

impl Field {
    pub fn text(&self) -> String {
        format!("{}{}{}", self.before, self.selected, self.after)
    }
}

/// The window that had the focus.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Window {
    pub id: u64,
    pub app: Option<String>,
}

/// Code editors copy the whole line when nothing is selected.
fn is_selection(copied: &str) -> bool {
    !copied.trim().is_empty() && !(copied.ends_with('\n') && copied.matches('\n').count() == 1)
}
