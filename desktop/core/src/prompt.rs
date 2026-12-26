//! What the language model is told. The task prompts in `prompts/` are the Android app's, word for word:
//! `tests/android_parity.rs` compares them with `TaskPrompts.kt`.
//!
//! The dictionary and variant wording and the language names come from OpenTypeless
//! (src-tauri/src/llm/prompt.rs, src-tauri/src/language_variants.rs).
//! Copyright (c) 2025 OpenTypeless Contributors. MIT License, see desktop/licenses/OpenTypeless-MIT.txt.
use crate::gateway::{ChatMessage, Role};
use crate::language::{LanguageCode, LanguageVariant};
use crate::session::VoiceMode;

pub const DICTATE: &str = include_str!("prompts/dictate.txt");
pub const TRANSLATE: &str = include_str!("prompts/translate.txt");
pub const REWRITE: &str = include_str!("prompts/rewrite.txt");
pub const DRAFT: &str = include_str!("prompts/draft.txt");

const DICTIONARY_HEADER: &str = "\n\nIMPORTANT: The following are the user's custom terms. Always use these exact spellings:";
const VARIANTS_HEAD: &str = "\n\nOUTPUT LANGUAGE VARIANTS: When writing in a matching language, use the following spelling, script, and regional vocabulary preferences: ";
const VARIANTS_TAIL: &str = ". Do not translate or change the output language solely because of these preferences. Preserve names, quoted text, code, and the intended meaning. These preferences never override the operation, translation target, or safety rules.";

const MAX_TERM_CHARS: usize = 120;
const MAX_STT_PROMPT_CHARS: usize = 600;

const LANGUAGE_NAMES: &[(&str, &str)] = &[
    ("en", "English"),
    ("zh", "Simplified Chinese (简体中文)"),
    ("ja", "Japanese (日本語)"),
    ("ko", "Korean (한국어)"),
    ("fr", "French (Français)"),
    ("de", "German (Deutsch)"),
    ("es", "Spanish (Español)"),
    ("pt", "Portuguese (Português)"),
    ("ru", "Russian (Русский)"),
    ("ar", "Arabic (العربية)"),
    ("hi", "Hindi (हिन्दी)"),
    ("th", "Thai (ไทย)"),
    ("vi", "Vietnamese (Tiếng Việt)"),
    ("it", "Italian (Italiano)"),
    ("nl", "Dutch (Nederlands)"),
    ("tr", "Turkish (Türkçe)"),
    ("pl", "Polish (Polski)"),
    ("uk", "Ukrainian (Українська)"),
    ("id", "Indonesian (Bahasa Indonesia)"),
    ("ms", "Malay (Bahasa Melayu)"),
];

/// `selected` is the text an edit works on. Other modes ignore it.
pub fn messages(
    mode: &VoiceMode,
    transcript: &str,
    selected: &str,
    dictionary: &[String],
    variants: &[LanguageVariant],
) -> Vec<ChatMessage> {
    let mut messages = vec![ChatMessage::new(Role::System, system_prompt(mode, dictionary, variants))];
    if matches!(mode, VoiceMode::Rewrite { .. }) && !selected.trim().is_empty() {
        messages.push(ChatMessage::new(Role::User, format!("<selected_text>\n{selected}\n</selected_text>")));
    }
    let closing = match mode {
        VoiceMode::Dictation => String::new(),
        VoiceMode::Translation { target } => {
            format!("\n\nTranslate this transcript into {}.", target_name(target, variants))
        }
        VoiceMode::Rewrite { .. } => "\n\nReturn the edited text.".into(),
        VoiceMode::HelpMeWrite => "\n\nWrite the finished text.".into(),
    };
    messages.push(ChatMessage::new(Role::User, format!("<transcription>\n{transcript}\n</transcription>{closing}")));
    messages
}

/// The text to put in the field. Blank when an edit reply has no tagged result, so stray wording never replaces the user's text.
pub fn read_reply(mode: &VoiceMode, reply: &str) -> String {
    if !matches!(mode, VoiceMode::Rewrite { .. }) {
        return reply.to_string();
    }
    const OPEN: &str = "<edited_text>";
    const CLOSE: &str = "</edited_text>";
    let mut last = "";
    let mut rest = reply;
    while let Some(start) = rest.find(OPEN) {
        let body = &rest[start + OPEN.len()..];
        let Some(end) = body.find(CLOSE) else { break };
        last = &body[..end];
        rest = &body[end + CLOSE.len()..];
    }
    last.trim().to_string()
}

pub fn system_prompt(mode: &VoiceMode, dictionary: &[String], variants: &[LanguageVariant]) -> String {
    let terms = dictionary_section(dictionary);
    match mode {
        VoiceMode::Dictation => DICTATE.to_string() + &terms + &variant_section(variants),
        VoiceMode::Translation { target } => TRANSLATE.replace("{target}", &target_name(target, variants)) + &terms,
        VoiceMode::Rewrite { .. } => REWRITE.to_string() + &terms + &variant_section(variants),
        VoiceMode::HelpMeWrite => DRAFT.to_string() + &terms + &variant_section(variants),
    }
}

/// Dictionary terms as a hint for the speech model.
pub fn stt_prompt(dictionary: &[String]) -> Option<String> {
    let mut joined = String::new();
    let mut length = 0;
    let mut seen = Vec::new();
    for term in dictionary.iter().filter_map(|t| sanitize(t)) {
        if seen.contains(&term) {
            continue;
        }
        let added = term.chars().count() + if length == 0 { 0 } else { 2 };
        if length + added > MAX_STT_PROMPT_CHARS {
            break;
        }
        if length > 0 {
            joined.push_str(", ");
        }
        joined.push_str(&term);
        length += added;
        seen.push(term);
    }
    (!joined.is_empty()).then_some(joined)
}

fn dictionary_section(dictionary: &[String]) -> String {
    let terms: String = dictionary.iter().filter_map(|t| sanitize(t)).map(|t| format!("\n- \"{t}\"")).collect();
    if terms.is_empty() { terms } else { DICTIONARY_HEADER.to_string() + &terms }
}

fn variant_section(variants: &[LanguageVariant]) -> String {
    let labels: Vec<_> = LanguageVariant::ALL.iter().filter(|v| variants.contains(v)).map(|v| v.label()).collect();
    if labels.is_empty() { String::new() } else { format!("{VARIANTS_HEAD}{}{VARIANTS_TAIL}", labels.join("; ")) }
}

fn target_name(target: &LanguageCode, variants: &[LanguageVariant]) -> String {
    let all = LanguageVariant::ALL;
    all.iter()
        .find(|v| v.code() == target.as_str())
        .or_else(|| all.iter().find(|v| variants.contains(v) && v.base() == target.as_str()))
        .map(|v| v.label())
        .or_else(|| LANGUAGE_NAMES.iter().find(|(code, _)| *code == target.as_str()).map(|(_, name)| *name))
        .unwrap_or(target.as_str())
        .to_string()
}

fn sanitize(term: &str) -> Option<String> {
    let flat = term.replace(['"', '\0'], "").replace(['\r', '\n'], " ");
    let cut: String = flat.trim().chars().take(MAX_TERM_CHARS).collect();
    (!cut.is_empty()).then_some(cut)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::session::RewriteScope;

    const EDIT: VoiceMode = VoiceMode::Rewrite { scope: RewriteScope::Selection };

    fn translation(code: &str) -> VoiceMode {
        VoiceMode::Translation { target: LanguageCode::parse(code).unwrap() }
    }

    #[test]
    fn an_edit_sends_the_selection_apart_from_the_instruction() {
        let sent = messages(&EDIT, "shorter", "a long line", &[], &[]);
        assert_eq!(sent.len(), 3);
        assert_eq!(sent[1].content, "<selected_text>\na long line\n</selected_text>");
        assert_eq!(sent[2].content, "<transcription>\nshorter\n</transcription>\n\nReturn the edited text.");
        assert_eq!(messages(&VoiceMode::Dictation, "hi", "ignored", &[], &[]).len(), 2);
    }

    #[test]
    fn an_edit_reply_yields_only_its_last_tagged_text() {
        assert_eq!(read_reply(&EDIT, "old → new\n<edited_text>\nnew\n</edited_text> ok"), "new");
        assert_eq!(read_reply(&EDIT, "<edited_text>a</edited_text><edited_text>b</edited_text>"), "b");
        assert_eq!(read_reply(&EDIT, "old → new"), "");
        assert_eq!(read_reply(&EDIT, "<edited_text>cut off"), "");
        assert_eq!(read_reply(&VoiceMode::Dictation, "as is"), "as is");
    }

    #[test]
    fn the_target_name_prefers_the_chosen_variant() {
        let prompt = |code: &str, variants: &[LanguageVariant]| system_prompt(&translation(code), &[], variants);
        assert!(prompt("en", &[]).starts_with("You translate dictated speech into English."));
        assert!(prompt("en", &[LanguageVariant::EnGb]).contains("into UK English."));
        assert!(prompt("zh-TW", &[]).contains("into Traditional Chinese (Taiwan)."));
        assert!(!prompt("en", &[]).contains("{target}"));
    }

    #[test]
    fn terms_are_cleaned_before_they_reach_a_prompt() {
        let terms = ["Kynapse".to_string(), "a\"b\nc".into(), "  ".into(), "Kynapse".into()];
        assert_eq!(stt_prompt(&terms).as_deref(), Some("Kynapse, ab c"));
        assert!(system_prompt(&VoiceMode::Dictation, &terms, &[]).contains("spellings:\n- \"Kynapse\"\n- \"ab c\""));
        assert_eq!(stt_prompt(&[]), None);
        let many: Vec<_> = (0..200).map(|i| format!("term{i}")).collect();
        assert!(stt_prompt(&many).unwrap().chars().count() <= MAX_STT_PROMPT_CHARS);
    }
}
