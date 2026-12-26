//! Watches a field for a while after a dictation, and learns the words the user corrects in it.
use crate::app::{Notice, Shared, now_ms};
use crate::desk;
use crate::engine::blocking;
use saytype_core::dictionary;
use saytype_core::storage::TermSource;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tauri::async_runtime::{JoinHandle, spawn};
use tokio::sync::Notify;

const MAX_AGE: Duration = Duration::from_secs(10 * 60);
const POLL: Duration = Duration::from_millis(1_500);
/// A correction counts as finished when the text has not changed for this long.
const PAUSE: Duration = Duration::from_secs(8);

pub struct Watch {
    task: JoinHandle<()>,
    finish: Arc<Notify>,
}

impl Watch {
    pub fn start(app: Shared, window: u64, inserted: String) -> Self {
        let finish = Arc::new(Notify::new());
        let task = spawn(watch(app, window, inserted, finish.clone()));
        Self { task, finish }
    }

    /// Learns from what is there now, then stops.
    pub fn finish(self) {
        self.finish.notify_one();
    }

    /// Stops without learning.
    pub fn drop(self) {
        self.task.abort();
    }
}

async fn watch(app: Shared, window: u64, inserted: String, finish: Arc<Notify>) {
    let start = Instant::now();
    let mut id: Option<String> = None;
    let mut settled = String::new();
    let mut seen = String::new();
    let mut changed = Instant::now();
    while start.elapsed() < MAX_AGE {
        let last = tokio::select! {
            () = tokio::time::sleep(POLL) => false,
            () = finish.notified() => true,
        };
        let field = blocking(move || (desk::window().id == window).then(desk::field).flatten()).await.flatten();
        let Some(field) = field.filter(|f| !f.password && id.as_ref().is_none_or(|id| *id == f.id)) else { break };
        let text = field.text();
        if id.is_none() {
            id = Some(field.id);
            settled = text.clone();
            seen = text;
        } else if !text.trim().is_empty() && text != seen {
            seen = text;
            changed = Instant::now();
        }
        if last {
            break;
        }
        if seen != settled && changed.elapsed() >= PAUSE {
            settled = seen.clone();
            learn(&app, &inserted, &seen).await;
        }
    }
    if seen != settled {
        learn(&app, &inserted, &seen).await;
    }
}

async fn learn(app: &Shared, inserted: &str, edited: &str) {
    let candidates = dictionary::candidates(inserted, edited, &app.term_list());
    if candidates.is_empty() {
        return;
    }
    let reply = match app.complete(&dictionary::confirm_messages(&candidates)).await {
        Ok(reply) => reply,
        Err(kind) => return log::info!("skipped dictionary learning: {kind:?}"),
    };
    let words: Vec<String> = dictionary::parse_confirmed(&reply, &candidates)
        .into_iter()
        .filter(|word| app.with_db(|db| db.add_term(word, TermSource::Auto, now_ms())).unwrap_or(false))
        .collect();
    if !words.is_empty() {
        app.records_changed();
        app.notify(Notice::Learned { words });
    }
}
