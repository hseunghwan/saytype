//! What every part of the app shares: settings, records, the gateway client and the events the windows listen to.
use crate::engine::{Msg, View};
use crate::hotkeys::Hotkeys;
use crate::local_server::LocalServer;
use crate::recorder::Recording;
use saytype_core::gateway::{ChatMessage, Gateway, GatewayError};
use saytype_core::session::{ErrorKind, HistoryDraft, VoiceMode};
use saytype_core::settings::{Retention, Settings};
use saytype_core::storage::{Database, HistoryEntry, HistoryStatus};
use saytype_core::{prompt, stats, storage};
use serde::Serialize;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use tauri::{AppHandle, Emitter};
use tokio::sync::mpsc::UnboundedSender;

pub type Shared = Arc<App>;

pub struct App {
    pub handle: AppHandle,
    pub dir: PathBuf,
    settings: Mutex<Settings>,
    db: Mutex<Database>,
    pub http: reqwest::Client,
    pub engine: UnboundedSender<Msg>,
    pub hotkeys: Hotkeys,
    pub server: LocalServer,
    pub mic_test: Mutex<Option<Recording>>,
    session: Mutex<View>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
pub enum Notice {
    LimitWarning,
    LimitReached,
    PolishFailed,
    Learned { words: Vec<String> },
    SelectFirst,
    PasswordField,
    NoTargets,
    MicrophoneLost,
    ClipboardBusy,
}

pub fn now_ms() -> i64 {
    chrono::Utc::now().timestamp_millis()
}

impl App {
    pub fn open(handle: AppHandle, dir: PathBuf, engine: UnboundedSender<Msg>) -> Result<Shared, Box<dyn std::error::Error>> {
        std::fs::create_dir_all(dir.join("audio"))?;
        let settings = Settings::load(&dir.join("settings.json"))?;
        let app = Arc::new(Self {
            handle,
            db: Mutex::new(Database::open(&dir.join("saytype.db"))?),
            settings: Mutex::new(settings),
            http: reqwest::Client::builder().connect_timeout(std::time::Duration::from_secs(5)).no_proxy().build()?,
            engine,
            hotkeys: Hotkeys::default(),
            server: LocalServer::default(),
            mic_test: Mutex::new(None),
            session: Mutex::new(View::Idle),
            dir,
        });
        app.sweep();
        Ok(app)
    }

    // ---- Settings --------------------------------------------------------------------------------------------------

    pub fn settings(&self) -> Settings {
        self.settings.lock().unwrap().clone()
    }

    pub fn save_settings(&self, settings: Settings) -> std::io::Result<Settings> {
        let settings = settings.normalized();
        settings.save(&self.dir.join("settings.json"))?;
        *self.settings.lock().unwrap() = settings.clone();
        self.emit("settings", &settings);
        Ok(settings)
    }

    // ---- Events ----------------------------------------------------------------------------------------------------

    pub fn emit(&self, name: &str, payload: impl Serialize + Clone) {
        if let Err(error) = self.handle.emit(name, payload) {
            log::warn!("cannot send {name}: {error}");
        }
    }

    pub fn notify(&self, notice: Notice) {
        self.emit("notice", notice);
    }

    pub fn records_changed(&self) {
        self.emit("records", ());
    }

    pub fn publish_levels(&self, bars: [f32; 5]) {
        self.emit("levels", bars);
    }

    pub fn publish_session(&self, view: View) {
        *self.session.lock().unwrap() = view.clone();
        self.emit("session", view);
    }

    pub fn session(&self) -> View {
        self.session.lock().unwrap().clone()
    }

    pub fn send(&self, message: Msg) {
        // The queue only closes when the app does.
        let _ = self.engine.send(message);
    }

    // ---- Records ---------------------------------------------------------------------------------------------------

    pub fn with_db<T>(&self, work: impl FnOnce(&Database) -> storage::Result<T>) -> storage::Result<T> {
        let result = work(&self.db.lock().unwrap());
        if let Err(error) = &result {
            log::error!("database: {error}");
        }
        result
    }

    pub fn term_list(&self) -> Vec<String> {
        self.with_db(Database::term_list).unwrap_or_default()
    }

    pub fn new_audio_path(&self) -> PathBuf {
        self.dir.join("audio").join(format!("{}.wav", chrono::Local::now().format("%Y%m%d-%H%M%S-%3f")))
    }

    pub fn save_history(&self, draft: HistoryDraft, app: Option<String>) {
        let audio_path = draft.clip.as_ref().map(|c| c.path.clone());
        if self.settings().retention == Retention::Never {
            // A failed one can still be retried for a few seconds, so its recording goes at the next start.
            if draft.status != HistoryStatus::Failed {
                delete_audio(audio_path.as_deref());
            }
            return;
        }
        let counted = if draft.refined_text.is_empty() { &draft.raw_text } else { &draft.refined_text };
        let entry = HistoryEntry {
            id: 0,
            created_at: now_ms(),
            word_count: stats::count_words(counted),
            duration_ms: draft.clip.as_ref().map_or(0, |c| c.duration_ms),
            mode: draft.mode,
            raw_text: draft.raw_text,
            refined_text: draft.refined_text,
            audio_path,
            status: draft.status,
            app,
        };
        if self.with_db(|db| db.add_entry(&entry)).is_ok() {
            self.records_changed();
        }
    }

    pub fn delete_entries(&self, ids: impl IntoIterator<Item = i64>) -> storage::Result<()> {
        for id in ids {
            if let Some(entry) = self.with_db(|db| db.delete_entry(id))? {
                delete_audio(entry.audio_path.as_deref());
            }
        }
        self.records_changed();
        Ok(())
    }

    /// Deletes what the retention setting no longer keeps, and recordings that no entry points to.
    pub fn sweep(&self) {
        let retention = self.settings().retention;
        let expired = self.with_db(|db| db.expired(retention, now_ms())).unwrap_or_default();
        if !expired.is_empty() {
            let _ = self.delete_entries(expired.into_iter().map(|e| e.id));
        }
        let Ok(kept) = self.with_db(Database::history) else { return };
        let kept: Vec<PathBuf> = kept.into_iter().filter_map(|e| e.audio_path).map(PathBuf::from).collect();
        for file in std::fs::read_dir(self.dir.join("audio")).into_iter().flatten().flatten() {
            if !kept.contains(&file.path()) && matches!(self.session(), View::Idle) {
                let _ = std::fs::remove_file(file.path());
            }
        }
    }

    // ---- Gateway ---------------------------------------------------------------------------------------------------

    pub fn gateway(&self) -> Result<Gateway, GatewayError> {
        Gateway::new(self.http.clone(), &self.settings().server)
    }

    pub async fn transcribe(&self, wav: Vec<u8>) -> Result<String, ErrorKind> {
        let hint = prompt::stt_prompt(&self.term_list());
        let language = self.settings().recognition_language;
        let work = async { self.gateway()?.transcribe(wav, language.as_ref().map(|l| l.base()), hint.as_deref()).await };
        work.await.map_err(explain)
    }

    pub async fn refine(&self, mode: &VoiceMode, transcript: &str, selected: &str) -> Result<String, ErrorKind> {
        let messages = prompt::messages(mode, transcript, selected, &self.term_list(), &self.settings().language_variants);
        self.complete(&messages).await
    }

    pub async fn complete(&self, messages: &[ChatMessage]) -> Result<String, ErrorKind> {
        let work = async { self.gateway()?.complete(messages).await };
        work.await.map_err(explain)
    }

    /// Transcribes a saved recording again. An edit cannot be repeated, because the text it edited is gone.
    pub async fn redo(&self, id: i64) -> Result<HistoryEntry, ErrorKind> {
        let entry = self.with_db(|db| db.entry(id)).ok().flatten().ok_or(ErrorKind::Unknown)?;
        if matches!(entry.mode, VoiceMode::Rewrite { .. }) {
            return Err(ErrorKind::Unknown);
        }
        let wav = entry.audio_path.as_ref().and_then(|p| std::fs::read(p).ok()).ok_or(ErrorKind::AudioFailed)?;
        let raw = self.transcribe(wav).await?;
        let (refined, status) = if raw.is_empty() {
            (String::new(), HistoryStatus::Silent)
        } else if entry.mode == VoiceMode::Dictation && !self.settings().polish_enabled {
            (raw.clone(), HistoryStatus::Ok)
        } else {
            match self.refine(&entry.mode, &raw, "").await {
                Ok(refined) => (refined, HistoryStatus::Ok),
                Err(_) if entry.mode == VoiceMode::Dictation => (raw.clone(), HistoryStatus::Ok),
                Err(kind) => return Err(kind),
            }
        };
        let words = stats::count_words(&refined);
        self.with_db(|db| db.update_result(id, &raw, &refined, status, words)).map_err(|_| ErrorKind::Unknown)?;
        self.records_changed();
        self.with_db(|db| db.entry(id)).ok().flatten().ok_or(ErrorKind::Unknown)
    }
}

fn explain(error: GatewayError) -> ErrorKind {
    log::warn!("gateway: {error}");
    error.kind
}

fn delete_audio(path: Option<&str>) {
    if let Some(path) = path {
        let _ = std::fs::remove_file(path);
    }
}
