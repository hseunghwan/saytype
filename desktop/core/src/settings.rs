use crate::language::{LanguageCode, LanguageVariant};
use crate::session::SessionConfig;
use serde::{Deserialize, Serialize};
use std::fs;
use std::io;
use std::path::Path;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum Appearance {
    #[default]
    System,
    Light,
    Dark,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum UiLanguage {
    En,
    Ko,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum Retention {
    Never,
    Day,
    Week,
    Month,
    Year,
    #[default]
    Forever,
}

impl Retention {
    /// Entries created before this moment go. `None` keeps everything.
    pub fn cutoff(self, now_ms: i64) -> Option<i64> {
        const DAY: i64 = 86_400_000;
        match self {
            Self::Never => Some(i64::MAX),
            Self::Day => Some(now_ms - DAY),
            Self::Week => Some(now_ms - 7 * DAY),
            Self::Month => Some(now_ms - 30 * DAY),
            Self::Year => Some(now_ms - 365 * DAY),
            Self::Forever => None,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum SetupStep {
    Privacy,
    Server,
    Microphone,
    Permissions,
    Shortcuts,
    PracticeDictate,
    PracticeEdit,
    PracticeSelection,
    Targets,
    PracticeTranslate,
    Summary,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct ServerSettings {
    pub base_url: String,
    pub token: String,
    pub stt_model: String,
    pub llm_model: String,
    /// The folder of a gateway this app starts on this PC. `None` means the gateway runs elsewhere.
    pub local_folder: Option<String>,
}

impl Default for ServerSettings {
    fn default() -> Self {
        Self {
            base_url: String::new(),
            token: String::new(),
            stt_model: "whisper-1".into(),
            llm_model: "default".into(),
            local_folder: None,
        }
    }
}

/// Accelerators such as `Ctrl+Alt+Space`.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Shortcuts {
    pub dictate: String,
    pub edit: String,
    pub translate: String,
}

impl Default for Shortcuts {
    fn default() -> Self {
        Self { dictate: "Ctrl+Alt+Space".into(), edit: "Ctrl+Alt+E".into(), translate: "Ctrl+Alt+Shift+Space".into() }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Onboarding {
    pub privacy_accepted: bool,
    pub passed: Vec<SetupStep>,
    pub practiced: Vec<SetupStep>,
    pub finished: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Settings {
    pub server: ServerSettings,
    pub recognition_language: Option<LanguageCode>,
    pub translation_targets: Vec<LanguageCode>,
    pub language_variants: Vec<LanguageVariant>,
    pub appearance: Appearance,
    pub ui_language: Option<UiLanguage>,
    pub retention: Retention,
    pub recording_limit_seconds: u32,
    pub polish_enabled: bool,
    pub shortcuts: Shortcuts,
    /// Name of the microphone. `None` follows the system default.
    pub microphone: Option<String>,
    /// Keeps a small button on screen while nothing is being recorded.
    pub floating_button: bool,
    pub launch_at_login: bool,
    pub onboarding: Onboarding,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            server: Default::default(),
            recognition_language: None,
            translation_targets: vec![],
            language_variants: vec![],
            appearance: Default::default(),
            ui_language: None,
            retention: Default::default(),
            recording_limit_seconds: 900,
            polish_enabled: true,
            shortcuts: Default::default(),
            microphone: None,
            floating_button: false,
            launch_at_login: true,
            onboarding: Default::default(),
        }
    }
}

pub const MAX_TRANSLATION_TARGETS: usize = 3;

impl Settings {
    pub fn session_config(&self) -> SessionConfig {
        SessionConfig { recording_limit_ms: u64::from(self.recording_limit_seconds) * 1000, polish_enabled: self.polish_enabled }
    }

    pub fn normalized(mut self) -> Self {
        let mut targets: Vec<LanguageCode> = vec![];
        for target in self.translation_targets {
            if !targets.contains(&target) && targets.len() < MAX_TRANSLATION_TARGETS {
                targets.push(target);
            }
        }
        self.translation_targets = targets;
        // One spelling per language. The last choice wins.
        let mut variants: Vec<LanguageVariant> = vec![];
        for variant in self.language_variants {
            variants.retain(|v| v.base() != variant.base());
            variants.push(variant);
        }
        self.language_variants = variants;
        self.recording_limit_seconds = self.recording_limit_seconds.clamp(60, 1_800);
        self
    }

    /// Reads the file. A missing file gives the defaults, and a damaged one is kept as `settings.json.bad`.
    pub fn load(path: &Path) -> io::Result<Self> {
        let text = match fs::read_to_string(path) {
            Ok(text) => text,
            Err(e) if e.kind() == io::ErrorKind::NotFound => return Ok(Self::default()),
            Err(e) => return Err(e),
        };
        match serde_json::from_str::<Self>(&text) {
            Ok(settings) => Ok(settings.normalized()),
            Err(_) => {
                fs::rename(path, path.with_extension("json.bad"))?;
                Ok(Self::default())
            }
        }
    }

    /// Writes through a temporary file, so a crash never leaves half a file. Only the user can read it: it holds the token.
    pub fn save(&self, path: &Path) -> io::Result<()> {
        let temporary = path.with_extension("json.tmp");
        let mut options = fs::OpenOptions::new();
        options.write(true).create(true).truncate(true);
        #[cfg(unix)]
        std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
        let mut file = options.open(&temporary)?;
        io::Write::write_all(&mut file, &serde_json::to_vec_pretty(self)?)?;
        file.sync_all()?;
        drop(file);
        fs::rename(temporary, path)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn settings_survive_a_restart() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("settings.json");
        assert_eq!(Settings::load(&path).unwrap(), Settings::default());
        let saved = Settings { polish_enabled: false, recognition_language: LanguageCode::parse("ko"), ..Default::default() };
        saved.save(&path).unwrap();
        saved.save(&path).unwrap();
        assert_eq!(Settings::load(&path).unwrap(), saved);
    }

    #[test]
    fn a_partial_file_gets_defaults_and_a_damaged_one_is_set_aside() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("settings.json");
        fs::write(&path, r#"{"polishEnabled":false,"unknown":1}"#).unwrap();
        assert_eq!(Settings::load(&path).unwrap(), Settings { polish_enabled: false, ..Default::default() });
        fs::write(&path, "{oops").unwrap();
        assert_eq!(Settings::load(&path).unwrap(), Settings::default());
        assert!(dir.path().join("settings.json.bad").exists());
    }

    #[test]
    fn normalizing_limits_targets_variants_and_time() {
        let code = |c: &str| LanguageCode::parse(c).unwrap();
        let settings = Settings {
            translation_targets: vec![code("en"), code("en"), code("ja"), code("fr"), code("de")],
            language_variants: vec![LanguageVariant::EnUs, LanguageVariant::FrCa, LanguageVariant::EnGb],
            recording_limit_seconds: 5,
            ..Default::default()
        }
        .normalized();
        assert_eq!(settings.translation_targets, vec![code("en"), code("ja"), code("fr")]);
        assert_eq!(settings.language_variants, vec![LanguageVariant::FrCa, LanguageVariant::EnGb]);
        assert_eq!(settings.recording_limit_seconds, 60);
    }
}
