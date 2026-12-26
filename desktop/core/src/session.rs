//! The voice session as a pure state machine. The app runs the effects it returns.
use crate::language::LanguageCode;
use crate::storage::HistoryStatus;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum RewriteScope {
    All,
    Selection,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
pub enum VoiceMode {
    Dictation,
    Translation { target: LanguageCode },
    Rewrite { scope: RewriteScope },
    HelpMeWrite,
}

impl VoiceMode {
    /// The form stored in the history table. It matches the Android app.
    pub fn encode(&self) -> String {
        match self {
            Self::Dictation => "dictation".into(),
            Self::HelpMeWrite => "help_me_write".into(),
            Self::Translation { target } => format!("translation:{target}"),
            Self::Rewrite { scope: RewriteScope::All } => "rewrite:all".into(),
            Self::Rewrite { scope: RewriteScope::Selection } => "rewrite:selection".into(),
        }
    }

    pub fn decode(raw: &str) -> Self {
        let (kind, arg) = raw.split_once(':').unwrap_or((raw, ""));
        match kind {
            "translation" => LanguageCode::parse(arg).map(|target| Self::Translation { target }),
            "rewrite" => match arg {
                "all" => Some(Self::Rewrite { scope: RewriteScope::All }),
                "selection" => Some(Self::Rewrite { scope: RewriteScope::Selection }),
                _ => None,
            },
            "help_me_write" => Some(Self::HelpMeWrite),
            _ => None,
        }
        .unwrap_or(Self::Dictation)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum ErrorKind {
    AudioFailed,
    Permission,
    Network,
    Auth,
    Timeout,
    Silent,
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Phase {
    Transcribing,
    Thinking,
}

pub const WARNING_MS: u64 = 60_000;
pub const MIN_CLIP_MS: u64 = 500;
pub const RESET_DELAY_MS: u64 = 3_000;
pub const RETRY_WINDOW_MS: u64 = 10_000;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct SessionConfig {
    pub recording_limit_ms: u64,
    pub polish_enabled: bool,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AudioClip {
    pub path: String,
    pub duration_ms: u64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RetryPoint {
    pub mode: VoiceMode,
    pub clip: AudioClip,
    pub config: SessionConfig,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Processing {
    pub mode: VoiceMode,
    pub phase: Phase,
    pub config: SessionConfig,
    pub clip: Option<AudioClip>,
    pub transcript: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Recording {
    pub mode: VoiceMode,
    pub started_at: u64,
    pub config: SessionConfig,
    pub warned: bool,
}

impl Recording {
    pub fn remaining_ms(&self, now: u64) -> u64 {
        self.config.recording_limit_ms.saturating_sub(now.saturating_sub(self.started_at))
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Default)]
pub enum State {
    #[default]
    Idle,
    Starting {
        mode: VoiceMode,
        config: SessionConfig,
    },
    Recording(Recording),
    Processing(Processing),
    Success {
        mode: VoiceMode,
        output: String,
    },
    Error {
        kind: ErrorKind,
        retry: Option<RetryPoint>,
    },
}

impl State {
    pub fn is_busy(&self) -> bool {
        matches!(self, Self::Starting { .. } | Self::Recording(_) | Self::Processing(_))
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Event {
    Start {
        mode: VoiceMode,
        config: SessionConfig,
    },
    Stop {
        now: u64,
    },
    Cancel,
    Tick {
        now: u64,
    },
    RecorderStarted {
        now: u64,
    },
    RecorderFailed(ErrorKind),
    AudioCaptured(AudioClip),
    /// The user picked another translation language, or the app found out late what an edit works on.
    ModeResolved(VoiceMode),
    Transcribed(String),
    Refined(String),
    Failed(ErrorKind),
    Retry,
    ResetElapsed,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum Notice {
    LimitWarning,
    LimitReached,
    PolishFailed,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct HistoryDraft {
    pub mode: VoiceMode,
    pub raw_text: String,
    pub refined_text: String,
    pub clip: Option<AudioClip>,
    pub status: HistoryStatus,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Effect {
    StartRecorder,
    StopRecorder,
    DiscardRecorder,
    Transcribe(AudioClip),
    Refine { mode: VoiceMode, transcript: String },
    CancelWork,
    Insert(String),
    Replace { scope: RewriteScope, text: String },
    SaveHistory(HistoryDraft),
    Notify(Notice),
    ScheduleReset(u64),
    CancelReset,
}

type Transition = (State, Vec<Effect>);

pub fn reduce(state: State, event: Event) -> Transition {
    match state {
        State::Idle | State::Success { .. } => idle(state, event),
        State::Error { retry: Some(point), .. } if event == Event::Retry => (
            State::Processing(Processing {
                mode: point.mode,
                phase: Phase::Transcribing,
                config: point.config,
                clip: Some(point.clip.clone()),
                transcript: None,
            }),
            vec![Effect::CancelReset, Effect::Transcribe(point.clip)],
        ),
        State::Error { .. } => idle(state, event),
        State::Starting { mode, config } => starting(mode, config, event),
        State::Recording(recording) => while_recording(recording, event),
        State::Processing(processing) => while_processing(processing, event),
    }
}

fn idle(state: State, event: Event) -> Transition {
    match event {
        Event::Start { mode, config } => (State::Starting { mode, config }, vec![Effect::CancelReset, Effect::StartRecorder]),
        Event::ResetElapsed => (State::Idle, vec![]),
        _ => (state, vec![]),
    }
}

fn starting(mode: VoiceMode, config: SessionConfig, event: Event) -> Transition {
    match event {
        Event::RecorderStarted { now } => (State::Recording(Recording { mode, started_at: now, config, warned: false }), vec![]),
        Event::RecorderFailed(kind) => fail(kind, None),
        Event::Stop { .. } | Event::Cancel => (State::Idle, vec![Effect::DiscardRecorder]),
        _ => (State::Starting { mode, config }, vec![]),
    }
}

fn while_recording(state: Recording, event: Event) -> Transition {
    match event {
        Event::Stop { now } => finish(state, now),
        Event::Tick { now } => {
            let remaining = state.remaining_ms(now);
            if remaining == 0 {
                let (next, mut effects) = finish(state, now);
                effects.push(Effect::Notify(Notice::LimitReached));
                (next, effects)
            } else if remaining <= WARNING_MS && !state.warned {
                (State::Recording(Recording { warned: true, ..state }), vec![Effect::Notify(Notice::LimitWarning)])
            } else {
                (State::Recording(state), vec![])
            }
        }
        Event::ModeResolved(mode) => (State::Recording(Recording { mode, ..state }), vec![]),
        Event::Cancel => (State::Idle, vec![Effect::DiscardRecorder]),
        Event::RecorderFailed(kind) => fail(kind, None),
        _ => (State::Recording(state), vec![]),
    }
}

fn finish(state: Recording, now: u64) -> Transition {
    if now.saturating_sub(state.started_at) <= MIN_CLIP_MS {
        return (State::Idle, vec![Effect::DiscardRecorder]);
    }
    let next = Processing { mode: state.mode, phase: Phase::Transcribing, config: state.config, clip: None, transcript: None };
    (State::Processing(next), vec![Effect::StopRecorder])
}

fn while_processing(mut state: Processing, event: Event) -> Transition {
    match event {
        Event::AudioCaptured(clip) if state.clip.is_none() => {
            state.clip = Some(clip.clone());
            (State::Processing(state), vec![Effect::Transcribe(clip)])
        }
        Event::ModeResolved(mode) if state.phase == Phase::Transcribing => {
            state.mode = mode;
            (State::Processing(state), vec![])
        }
        Event::RecorderFailed(kind) => fail(kind, None),
        Event::Transcribed(text) if state.phase == Phase::Transcribing => transcribed(state, text.trim().to_string()),
        Event::Refined(text) if state.phase == Phase::Thinking => {
            if text.trim().is_empty() {
                failed(state, ErrorKind::Unknown)
            } else {
                let transcript = state.transcript.clone().unwrap_or_default();
                succeed(state, transcript, text)
            }
        }
        Event::Failed(kind) => failed(state, kind),
        Event::Cancel => {
            let mut effects = vec![Effect::CancelWork];
            if state.clip.is_some() {
                let raw = state.transcript.clone().unwrap_or_default();
                effects.push(history(&state, raw, String::new(), HistoryStatus::Cancelled));
            }
            (State::Idle, effects)
        }
        _ => (State::Processing(state), vec![]),
    }
}

fn transcribed(mut state: Processing, text: String) -> Transition {
    if text.is_empty() {
        let saved = history(&state, String::new(), String::new(), HistoryStatus::Silent);
        return (State::Error { kind: ErrorKind::Silent, retry: None }, vec![saved, Effect::ScheduleReset(RESET_DELAY_MS)]);
    }
    if state.mode == VoiceMode::Dictation && !state.config.polish_enabled {
        return succeed(state, text.clone(), text);
    }
    state.phase = Phase::Thinking;
    state.transcript = Some(text.clone());
    let refine = Effect::Refine { mode: state.mode.clone(), transcript: text };
    (State::Processing(state), vec![refine])
}

fn failed(state: Processing, kind: ErrorKind) -> Transition {
    if state.phase == Phase::Thinking
        && state.mode == VoiceMode::Dictation
        && let Some(transcript) = state.transcript.clone()
    {
        let (next, mut effects) = succeed(state, transcript.clone(), transcript);
        effects.push(Effect::Notify(Notice::PolishFailed));
        return (next, effects);
    }
    let raw = state.transcript.clone().unwrap_or_default();
    let mut effects = vec![history(&state, raw, String::new(), HistoryStatus::Failed)];
    let retry = state.clip.map(|clip| RetryPoint { mode: state.mode, clip, config: state.config });
    let (next, more) = fail(kind, retry);
    effects.extend(more);
    (next, effects)
}

fn succeed(state: Processing, transcript: String, output: String) -> Transition {
    let apply = match state.mode {
        VoiceMode::Rewrite { scope } => Effect::Replace { scope, text: output.clone() },
        _ => Effect::Insert(output.clone()),
    };
    let saved = history(&state, transcript, output.clone(), HistoryStatus::Ok);
    (State::Success { mode: state.mode, output }, vec![apply, saved, Effect::ScheduleReset(RESET_DELAY_MS)])
}

fn fail(kind: ErrorKind, retry: Option<RetryPoint>) -> Transition {
    let delay = if retry.is_some() { RETRY_WINDOW_MS } else { RESET_DELAY_MS };
    (State::Error { kind, retry }, vec![Effect::ScheduleReset(delay)])
}

fn history(state: &Processing, raw_text: String, refined_text: String, status: HistoryStatus) -> Effect {
    Effect::SaveHistory(HistoryDraft { mode: state.mode.clone(), raw_text, refined_text, clip: state.clip.clone(), status })
}

#[cfg(test)]
mod tests {
    use super::*;

    const CONFIG: SessionConfig = SessionConfig { recording_limit_ms: 120_000, polish_enabled: true };

    fn clip() -> AudioClip {
        AudioClip { path: "a.wav".into(), duration_ms: 2_000 }
    }

    /// Plays the events from Idle and returns the last transition.
    fn play(events: Vec<Event>) -> Transition {
        events.into_iter().fold((State::Idle, vec![]), |(state, _), event| reduce(state, event))
    }

    fn heard(mode: VoiceMode, config: SessionConfig, text: &str) -> Vec<Event> {
        vec![
            Event::Start { mode, config },
            Event::RecorderStarted { now: 0 },
            Event::Stop { now: 2_000 },
            Event::AudioCaptured(clip()),
            Event::Transcribed(text.into()),
        ]
    }

    fn then(mut events: Vec<Event>, event: Event) -> Vec<Event> {
        events.push(event);
        events
    }

    #[test]
    fn a_dictation_is_polished_inserted_and_saved() {
        let (state, effects) = play(then(heard(VoiceMode::Dictation, CONFIG, " um hi "), Event::Refined("Hi.".into())));
        assert_eq!(state, State::Success { mode: VoiceMode::Dictation, output: "Hi.".into() });
        assert_eq!(effects[0], Effect::Insert("Hi.".into()));
        assert!(matches!(&effects[1], Effect::SaveHistory(h) if h.raw_text == "um hi" && h.status == HistoryStatus::Ok));
    }

    #[test]
    fn polish_off_inserts_what_was_heard() {
        let (_, effects) = play(heard(VoiceMode::Dictation, SessionConfig { polish_enabled: false, ..CONFIG }, "um hi"));
        assert_eq!(effects[0], Effect::Insert("um hi".into()));
    }

    #[test]
    fn a_failed_polish_keeps_the_transcript() {
        let (_, effects) = play(then(heard(VoiceMode::Dictation, CONFIG, "hi"), Event::Failed(ErrorKind::Network)));
        assert_eq!(effects[0], Effect::Insert("hi".into()));
        assert_eq!(effects.last(), Some(&Effect::Notify(Notice::PolishFailed)));
    }

    #[test]
    fn a_failed_or_blank_edit_changes_nothing_and_offers_a_retry() {
        let mode = VoiceMode::Rewrite { scope: RewriteScope::Selection };
        for last in [Event::Failed(ErrorKind::Timeout), Event::Refined("  ".into())] {
            let (state, effects) = play(then(heard(mode.clone(), CONFIG, "shorter"), last));
            assert!(matches!(state, State::Error { retry: Some(_), .. }));
            assert!(!effects.iter().any(|e| matches!(e, Effect::Replace { .. } | Effect::Insert(_))));
            let (state, effects) = reduce(state, Event::Retry);
            assert!(matches!(state, State::Processing(_)));
            assert_eq!(effects, vec![Effect::CancelReset, Effect::Transcribe(clip())]);
        }
    }

    #[test]
    fn a_draft_becomes_an_edit_when_a_selection_turns_up() {
        let edit = VoiceMode::Rewrite { scope: RewriteScope::Selection };
        let mut events = heard(VoiceMode::HelpMeWrite, CONFIG, "shorter");
        events.insert(4, Event::ModeResolved(edit.clone()));
        let (state, effects) = play(events);
        assert_eq!(effects, vec![Effect::Refine { mode: edit, transcript: "shorter".into() }]);
        let (_, effects) = reduce(state, Event::Refined("short".into()));
        assert_eq!(effects[0], Effect::Replace { scope: RewriteScope::Selection, text: "short".into() });
    }

    #[test]
    fn silence_a_short_press_and_cancel_insert_nothing() {
        let (state, _) = play(heard(VoiceMode::Dictation, CONFIG, "  "));
        assert_eq!(state, State::Error { kind: ErrorKind::Silent, retry: None });

        let start = vec![Event::Start { mode: VoiceMode::Dictation, config: CONFIG }, Event::RecorderStarted { now: 0 }];
        assert_eq!(play(then(start.clone(), Event::Stop { now: 500 })), (State::Idle, vec![Effect::DiscardRecorder]));
        assert_eq!(play(then(start, Event::Cancel)), (State::Idle, vec![Effect::DiscardRecorder]));

        let (state, effects) = play(then(heard(VoiceMode::Dictation, CONFIG, "hi"), Event::Cancel));
        assert_eq!(state, State::Idle);
        assert!(matches!(&effects[1], Effect::SaveHistory(h) if h.status == HistoryStatus::Cancelled));
        assert_eq!(reduce(state, Event::Refined("Hi.".into())), (State::Idle, vec![]));
    }

    #[test]
    fn the_limit_warns_once_and_then_stops() {
        let start = vec![Event::Start { mode: VoiceMode::Dictation, config: CONFIG }, Event::RecorderStarted { now: 0 }];
        let (state, effects) = play(then(start, Event::Tick { now: 60_000 }));
        assert_eq!(effects, vec![Effect::Notify(Notice::LimitWarning)]);
        let (state, effects) = reduce(state, Event::Tick { now: 60_100 });
        assert!(effects.is_empty());
        let (state, effects) = reduce(state, Event::Tick { now: 120_000 });
        assert!(matches!(state, State::Processing(_)));
        assert_eq!(effects, vec![Effect::StopRecorder, Effect::Notify(Notice::LimitReached)]);
    }

    #[test]
    fn modes_survive_storage() {
        for mode in [
            VoiceMode::Dictation,
            VoiceMode::HelpMeWrite,
            VoiceMode::Translation { target: LanguageCode::parse("zh-TW").unwrap() },
            VoiceMode::Rewrite { scope: RewriteScope::All },
            VoiceMode::Rewrite { scope: RewriteScope::Selection },
        ] {
            assert_eq!(VoiceMode::decode(&mode.encode()), mode);
        }
        assert_eq!(VoiceMode::decode("translation:???"), VoiceMode::Dictation);
    }
}
