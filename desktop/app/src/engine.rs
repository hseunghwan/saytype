//! Runs a voice session: feeds `saytype_core::session` with events and carries out its effects.
//! Everything goes through one queue, so shortcuts, clicks and replies never race each other.
use crate::app::{Notice, Shared};
use crate::desk::{self, Field, Window};
use crate::learn::Watch;
use crate::recorder::Recording;
use saytype_core::audio;
use saytype_core::language::LanguageCode;
use saytype_core::session::{self, AudioClip, Effect, ErrorKind, Event, Phase, RewriteScope, State, VoiceMode, reduce};
use saytype_core::{prompt, spacing};
use serde::{Deserialize, Serialize};
use std::time::{Duration, Instant};
use tauri::async_runtime::{JoinHandle, spawn, spawn_blocking};
use tokio::sync::mpsc::{UnboundedReceiver, UnboundedSender};

/// A shortcut held longer than this stops the recording when it is let go.
const HOLD: Duration = Duration::from_millis(400);
const TICK: Duration = Duration::from_millis(100);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum Action {
    Dictate,
    Edit,
    Translate,
}

impl Action {
    pub fn parse(text: &str) -> Option<Self> {
        match text {
            "dictate" => Some(Self::Dictate),
            "edit" => Some(Self::Edit),
            "translate" => Some(Self::Translate),
            _ => None,
        }
    }
}

pub enum Msg {
    /// A shortcut went down. It starts a recording, or ends the one that is running.
    /// The time counts from the key itself, because reading the field can keep the queue waiting.
    Press(Action, Instant),
    /// GNOME reports only presses.
    #[cfg_attr(target_os = "linux", expect(dead_code))]
    Release(Action, Instant),
    Start {
        action: Action,
        target: Option<LanguageCode>,
    },
    SetTarget(LanguageCode),
    Stop,
    Cancel,
    Retry,
    Undo,
    RecorderOpened {
        run: u64,
        result: Result<Recording, ErrorKind>,
    },
    /// The microphone went away or the system changed it.
    MicrophoneLost {
        run: u64,
    },
    /// Something a session asked for has happened. `run` tells sessions apart.
    Done {
        run: u64,
        event: Event,
    },
    Tick,
    Reset {
        timer: u64,
    },
}

#[derive(Debug, Clone, Serialize)]
#[serde(tag = "state", rename_all = "camelCase", rename_all_fields = "camelCase")]
pub enum View {
    Idle,
    Starting { mode: VoiceMode },
    Recording { mode: VoiceMode, elapsed_ms: u64, limit_ms: u64 },
    Processing { mode: VoiceMode, phase: Phase },
    Success { mode: VoiceMode, can_undo: bool, copied: bool },
    Error { error: ErrorKind, can_retry: bool },
}

pub struct Engine {
    app: Shared,
    queue: UnboundedSender<Msg>,
    started: Instant,
    state: State,
    run: u64,
    recording: Option<Recording>,
    /// Where the user was when the session started.
    window: Window,
    /// What the field held then. `None` when the app does not describe it.
    field: Option<Field>,
    pressed: Option<(Action, Instant)>,
    work: Option<JoinHandle<()>>,
    ticker: Option<JoinHandle<()>>,
    timer: u64,
    copied: bool,
    watch: Option<Watch>,
}

impl Engine {
    pub fn spawn(app: Shared, queue: UnboundedSender<Msg>, mut messages: UnboundedReceiver<Msg>) {
        let mut engine = Self {
            app,
            queue,
            started: Instant::now(),
            state: State::Idle,
            run: 0,
            recording: None,
            window: Window::default(),
            field: None,
            pressed: None,
            work: None,
            ticker: None,
            timer: 0,
            copied: false,
            watch: None,
        };
        spawn(async move {
            while let Some(message) = messages.recv().await {
                engine.handle(message).await;
            }
        });
    }

    fn now(&self) -> u64 {
        self.started.elapsed().as_millis() as u64
    }

    async fn handle(&mut self, message: Msg) {
        match message {
            Msg::Press(action, at) => {
                if matches!(self.state, State::Recording(_)) {
                    self.pressed = None;
                    self.dispatch(Event::Stop { now: self.now() }).await;
                } else if !self.state.is_busy() {
                    self.pressed = Some((action, at));
                    self.start(action, None).await;
                }
            }
            Msg::Release(action, at) => {
                let held = self.pressed.take_if(|(a, _)| *a == action).is_some_and(|(_, since)| at.duration_since(since) >= HOLD);
                if held && matches!(self.state, State::Starting { .. } | State::Recording(_)) {
                    self.dispatch(Event::Stop { now: self.now() }).await;
                }
            }
            Msg::Start { action, target } if !self.state.is_busy() => self.start(action, target).await,
            Msg::Start { .. } => {}
            Msg::SetTarget(target) => {
                if matches!(&self.state, State::Recording(r) if matches!(r.mode, VoiceMode::Translation { .. })) {
                    self.dispatch(Event::ModeResolved(VoiceMode::Translation { target })).await;
                }
            }
            Msg::Stop => self.dispatch(Event::Stop { now: self.now() }).await,
            Msg::Cancel => self.dispatch(Event::Cancel).await,
            Msg::Retry => self.dispatch(Event::Retry).await,
            Msg::Undo => self.undo().await,
            Msg::RecorderOpened { run, result } => match result {
                Ok(recording) if run == self.run && matches!(self.state, State::Starting { .. }) => {
                    self.recording = Some(recording);
                    self.dispatch(Event::RecorderStarted { now: self.now() }).await;
                }
                Ok(recording) => close(recording),
                Err(kind) if run == self.run => self.dispatch(Event::RecorderFailed(kind)).await,
                Err(_) => {}
            },
            Msg::MicrophoneLost { run } if run == self.run => {
                if matches!(self.state, State::Recording(_)) {
                    // What was said so far is still there.
                    self.app.notify(Notice::MicrophoneLost);
                    self.dispatch(Event::Stop { now: self.now() }).await;
                } else {
                    self.dispatch(Event::RecorderFailed(ErrorKind::AudioFailed)).await;
                }
            }
            Msg::MicrophoneLost { .. } => {}
            Msg::Done { run, event } if run == self.run => self.dispatch(event).await,
            Msg::Done { .. } => {}
            Msg::Tick if matches!(self.state, State::Recording(_)) => self.dispatch(Event::Tick { now: self.now() }).await,
            Msg::Tick => {}
            Msg::Reset { timer } if timer == self.timer => self.dispatch(Event::ResetElapsed).await,
            Msg::Reset { .. } => {}
        }
    }

    async fn start(&mut self, action: Action, target: Option<LanguageCode>) {
        let settings = self.app.settings();
        if let Some(watch) = self.watch.take() {
            watch.finish();
        }
        let (window, field) = blocking(|| (desk::window(), desk::field())).await.unwrap_or_default();
        log::debug!(
            "start {action:?} with {:?}",
            field.as_ref().map(|f| (f.before.chars().count(), f.selected.chars().count(), f.after.chars().count(), f.complete))
        );
        if field.as_ref().is_some_and(|f| f.password) {
            return self.app.notify(Notice::PasswordField);
        }
        let mode = match action {
            Action::Dictate => VoiceMode::Dictation,
            Action::Translate => match target.or_else(|| settings.translation_targets.first().cloned()) {
                Some(target) => VoiceMode::Translation { target },
                None => return self.app.notify(Notice::NoTargets),
            },
            Action::Edit => match edit_mode(field.as_ref()) {
                Some(mode) => mode,
                None => return self.app.notify(Notice::SelectFirst),
            },
        };
        self.run += 1;
        self.window = window;
        self.field = field;
        self.dispatch(Event::Start { mode, config: settings.session_config() }).await;
    }

    async fn dispatch(&mut self, event: Event) {
        let tick = matches!(event, Event::Tick { .. });
        let (state, effects) = reduce(std::mem::take(&mut self.state), event);
        self.state = state;
        let quiet = tick && effects.is_empty();
        for effect in effects {
            self.run_effect(effect).await;
        }
        if !quiet {
            self.publish();
        }
    }

    fn publish(&mut self) {
        let recording = matches!(self.state, State::Recording(_));
        if recording && self.ticker.is_none() {
            let queue = self.queue.clone();
            self.ticker = Some(spawn(async move {
                while queue.send(Msg::Tick).is_ok() {
                    tokio::time::sleep(TICK).await;
                }
            }));
        } else if !recording && let Some(ticker) = self.ticker.take() {
            ticker.abort();
        }
        self.app.hotkeys.set_cancel(&self.app, self.state.is_busy());
        self.app.publish_session(self.view());
    }

    fn view(&self) -> View {
        match &self.state {
            State::Idle => View::Idle,
            State::Starting { mode, .. } => View::Starting { mode: mode.clone() },
            State::Recording(r) => View::Recording {
                mode: r.mode.clone(),
                elapsed_ms: self.now().saturating_sub(r.started_at),
                limit_ms: r.config.recording_limit_ms,
            },
            State::Processing(p) => View::Processing { mode: p.mode.clone(), phase: p.phase },
            State::Success { mode, .. } => View::Success { mode: mode.clone(), can_undo: !self.copied, copied: self.copied },
            State::Error { kind, retry } => View::Error { error: *kind, can_retry: retry.is_some() },
        }
    }

    async fn run_effect(&mut self, effect: Effect) {
        match effect {
            Effect::StartRecorder => {
                let (run, queue, name) = (self.run, self.queue.clone(), self.app.settings().microphone);
                let app = self.app.clone();
                spawn_blocking(move || {
                    let lost = queue.clone();
                    let result = Recording::start(
                        name,
                        Box::new(move |bars| app.publish_levels(bars)),
                        Box::new(move || {
                            let _ = lost.send(Msg::MicrophoneLost { run });
                        }),
                    );
                    let _ = queue.send(Msg::RecorderOpened { run, result });
                });
            }
            Effect::StopRecorder => self.finish_recording().await,
            Effect::DiscardRecorder => {
                if let Some(recording) = self.recording.take() {
                    close(recording);
                }
            }
            Effect::Transcribe(clip) => {
                let app = self.app.clone();
                self.work(async move {
                    let wav = match std::fs::read(&clip.path) {
                        Ok(wav) => wav,
                        Err(_) => return Event::Failed(ErrorKind::AudioFailed),
                    };
                    match app.transcribe(wav).await {
                        Ok(text) => Event::Transcribed(text),
                        Err(kind) => Event::Failed(kind),
                    }
                });
            }
            Effect::Refine { mode, transcript } => {
                let app = self.app.clone();
                let selected = match (&mode, &self.field) {
                    (VoiceMode::Rewrite { scope: RewriteScope::Selection }, Some(field)) => field.selected.clone(),
                    (VoiceMode::Rewrite { scope: RewriteScope::All }, Some(field)) => field.text(),
                    _ => String::new(),
                };
                self.work(async move {
                    match app.refine(&mode, &transcript, &selected).await {
                        Ok(reply) => Event::Refined(prompt::read_reply(&mode, &reply)),
                        Err(kind) => Event::Failed(kind),
                    }
                });
            }
            Effect::CancelWork => {
                if let Some(work) = self.work.take() {
                    work.abort();
                }
            }
            Effect::Insert(text) => self.place(text, None).await,
            Effect::Replace { scope, text } => self.place(text, Some(scope)).await,
            Effect::SaveHistory(draft) => self.app.save_history(draft, self.window.app.clone()),
            Effect::Notify(notice) => self.app.notify(match notice {
                session::Notice::LimitWarning => Notice::LimitWarning,
                session::Notice::LimitReached => Notice::LimitReached,
                session::Notice::PolishFailed => Notice::PolishFailed,
            }),
            Effect::ScheduleReset(delay) => {
                self.timer += 1;
                let (timer, queue) = (self.timer, self.queue.clone());
                spawn(async move {
                    tokio::time::sleep(Duration::from_millis(delay)).await;
                    let _ = queue.send(Msg::Reset { timer });
                });
            }
            Effect::CancelReset => self.timer += 1,
        }
    }

    fn work(&mut self, job: impl Future<Output = Event> + Send + 'static) {
        let (run, queue) = (self.run, self.queue.clone());
        self.work = Some(spawn(async move {
            let event = job.await;
            let _ = queue.send(Msg::Done { run, event });
        }));
    }

    async fn finish_recording(&mut self) {
        let Some(recording) = self.recording.take() else { return };
        let (run, queue) = (self.run, self.queue.clone());
        // An app that does not describe its field may still have a selection. Copying it needs the keyboard,
        // which is free only now that the shortcut has been let go.
        let blind = self.field.as_ref().is_none_or(|f| f.cursor_unknown);
        let whole = VoiceMode::Rewrite { scope: RewriteScope::All };
        if blind && matches!(&self.state, State::Processing(p) if p.mode == VoiceMode::HelpMeWrite || p.mode == whole) {
            let home = self.window.id;
            let copied = blocking(move || desk::copy_selection(home)).await.flatten();
            if let Some(selected) = copied {
                self.field = Some(Field { selected, cursor_unknown: true, ..Default::default() });
                let mode = VoiceMode::Rewrite { scope: RewriteScope::Selection };
                let _ = queue.send(Msg::Done { run, event: Event::ModeResolved(mode) });
            }
        }
        let path = self.app.new_audio_path();
        spawn_blocking(move || {
            let samples = recording.stop();
            let clip = AudioClip { path: path.to_string_lossy().into(), duration_ms: audio::duration_ms(samples.len()) };
            let event = match std::fs::write(&path, audio::wav(&samples)) {
                Ok(()) => Event::AudioCaptured(clip),
                Err(error) => {
                    log::error!("cannot save the recording: {error}");
                    Event::RecorderFailed(ErrorKind::AudioFailed)
                }
            };
            let _ = queue.send(Msg::Done { run, event });
        });
    }

    /// Puts the text where the user was. When that place is gone, the text goes to the clipboard instead.
    async fn place(&mut self, text: String, scope: Option<RewriteScope>) {
        let (home, original) = (self.window.id, self.field.clone());
        let words = text.clone();
        let placed = blocking(move || {
            let mut now = desk::field();
            if now.is_none() && original.as_ref().is_some_and(|f| !f.cursor_unknown) {
                now = desk::field(); // An app that was busy may answer the second time.
            }
            let fits = desk::window().id == home
                && still_fits(original.as_ref(), now.as_ref(), scope)
                && (scope != Some(RewriteScope::All) || select_whole(original.as_ref(), home));
            let fitted = match (&now, scope) {
                (Some(field), None) if !field.cursor_unknown => spacing::fit(&text, &field.before, &field.after),
                _ => text.clone(),
            };
            if fits && desk::paste(&fitted, home, scope.is_some()) {
                return Some(true);
            }
            desk::copy_text(&text).then_some(false)
        })
        .await
        .flatten();
        if placed.is_none() {
            self.app.notify(Notice::ClipboardBusy);
        }
        let placed = placed.unwrap_or(false);
        self.copied = !placed;
        if placed && self.app.settings().polish_enabled {
            self.watch = Some(Watch::start(self.app.clone(), home, words));
        }
    }

    async fn undo(&mut self) {
        if !matches!(self.state, State::Success { .. }) || self.copied {
            return;
        }
        if let Some(watch) = self.watch.take() {
            watch.drop();
        }
        let home = self.window.id;
        blocking(move || desk::undo(home)).await;
        self.dispatch(Event::ResetElapsed).await;
    }
}

/// What the edit shortcut does here. `None`: the text is too long to rewrite as a whole.
fn edit_mode(field: Option<&Field>) -> Option<VoiceMode> {
    let Some(field) = field else { return Some(VoiceMode::HelpMeWrite) };
    if !field.selected.trim().is_empty() {
        Some(VoiceMode::Rewrite { scope: RewriteScope::Selection })
    } else if field.read_only || field.text().trim().is_empty() {
        Some(VoiceMode::HelpMeWrite)
    } else if field.complete {
        Some(VoiceMode::Rewrite { scope: RewriteScope::All })
    } else {
        None
    }
}

/// Selects the whole field and checks that it worked, so an edit never lands in the middle of the old text.
fn select_whole(original: Option<&Field>, home: u64) -> bool {
    let selected = || {
        std::thread::sleep(Duration::from_millis(40));
        match (desk::field(), original) {
            (Some(now), Some(original)) if !now.cursor_unknown => now.selected.trim() == original.text().trim(),
            (Some(_), _) => true,
            (None, original) => original.is_none_or(|f| f.cursor_unknown),
        }
    };
    desk::select_all(home) && (selected() || (desk::select_all_directly() && selected()))
}

/// Whether pasting now does what the user asked for: the same field, if that can be known. An edit also needs the same text to still be there.
fn still_fits(original: Option<&Field>, now: Option<&Field>, scope: Option<RewriteScope>) -> bool {
    // A field that could be read before and cannot now is probably another one.
    let Some(now) = now else { return original.is_none_or(|f| f.cursor_unknown) };
    if original.is_some_and(|f| !f.id.is_empty() && !now.id.is_empty() && f.id != now.id) {
        return false;
    }
    if now.password || now.read_only {
        return false;
    }
    match (scope, original) {
        (Some(RewriteScope::Selection), Some(original)) => {
            now.cursor_unknown || original.cursor_unknown || now.selected == original.selected
        }
        (Some(RewriteScope::All), Some(original)) => now.text() == original.text(),
        _ => true,
    }
}

fn close(recording: Recording) {
    spawn_blocking(move || drop(recording));
}

pub async fn blocking<T: Send + 'static>(work: impl FnOnce() -> T + Send + 'static) -> Option<T> {
    spawn_blocking(work).await.ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn field(before: &str, selected: &str) -> Field {
        Field { before: before.into(), selected: selected.into(), complete: true, ..Default::default() }
    }

    #[test]
    fn the_edit_shortcut_follows_the_field() {
        let all = Some(VoiceMode::Rewrite { scope: RewriteScope::All });
        let selection = Some(VoiceMode::Rewrite { scope: RewriteScope::Selection });
        let draft = Some(VoiceMode::HelpMeWrite);
        assert_eq!(edit_mode(None), draft);
        assert_eq!(edit_mode(Some(&field("", ""))), draft);
        assert_eq!(edit_mode(Some(&field("a line", ""))), all);
        assert_eq!(edit_mode(Some(&field("a ", "line"))), selection);
        assert_eq!(edit_mode(Some(&Field { complete: false, ..field("a book", "") })), None);
        assert_eq!(edit_mode(Some(&Field { complete: false, ..field("a book", "word") })), selection);
        assert_eq!(edit_mode(Some(&Field { read_only: true, ..field("a page", "") })), draft);
    }

    #[test]
    fn an_edit_is_not_pasted_over_other_text() {
        let original = field("a ", "line");
        let selection = Some(RewriteScope::Selection);
        assert!(still_fits(Some(&original), Some(&original), selection));
        assert!(!still_fits(Some(&original), Some(&field("a line", "")), selection));
        assert!(!still_fits(Some(&original), None, selection));
        let copied = Field { selected: "line".into(), cursor_unknown: true, ..Default::default() };
        assert!(still_fits(Some(&copied), None, selection));
        let whole = field("a line", "");
        assert!(still_fits(Some(&whole), Some(&field("a ", "line")), Some(RewriteScope::All)));
        assert!(!still_fits(Some(&whole), Some(&field("another", "")), Some(RewriteScope::All)));
        let (one, other) = (Field { id: "1".into(), ..field("", "") }, Field { id: "2".into(), ..field("", "") });
        assert!(still_fits(Some(&one), Some(&one), None));
        assert!(!still_fits(Some(&one), Some(&other), None));
        assert!(still_fits(None, Some(&other), None));
        assert!(!still_fits(None, Some(&Field { password: true, ..Default::default() }), None));
        assert!(!still_fits(None, Some(&Field { read_only: true, ..Default::default() }), None));
    }
}
