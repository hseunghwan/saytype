//! Learns words from the corrections a user makes right after dictating.
use crate::gateway::{ChatMessage, Role};
use regex::Regex;
use std::sync::LazyLock;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Correction {
    pub original: String,
    pub replacement: String,
}

const MAX_WORDS: usize = 3;
const MAX_CANDIDATES: usize = 10;
/// The comparison is quadratic, so very long fields are not compared.
const MAX_COMPARED_WORDS: usize = 1_500;

static WORD: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"[\p{L}\p{N}]+(?:['’._\-][\p{L}\p{N}]+)*").expect("valid pattern"));

const CONFIRM_PROMPT: &str = "You review corrections a user made right after dictating text by voice. \
Each line shows what the speech recognizer wrote and what the user changed it to. \
Pick the corrected words that a speech recognizer should learn: names of people, places, brands or products, \
technical terms, acronyms, and words with an unusual spelling or capitalization. \
Skip ordinary words, grammar or punctuation fixes, rewording, and changes of meaning. \
Reply with each picked word exactly as the user wrote it, one per line, and nothing else. \
If none qualify, reply with NONE.";

pub fn corrections(inserted: &str, field: &str) -> Vec<Correction> {
    let words = |text| WORD.find_iter(text).map(|m| m.as_str()).collect::<Vec<&str>>();
    let (a, b) = (words(inserted), words(field));
    if a.is_empty() || a.len() > MAX_COMPARED_WORDS || b.len() > MAX_COMPARED_WORDS {
        return vec![];
    }
    let matches = common(&a, &b);
    if matches.len() * 2 < a.len() {
        return vec![];
    }
    let mut found: Vec<Correction> = vec![];
    let mut gap = |from: &[&str], to: &[&str]| {
        if from.is_empty() || to.is_empty() || from.len() > MAX_WORDS || to.len() > MAX_WORDS {
            return;
        }
        let item = Correction { original: from.join(" "), replacement: to.join(" ") };
        if item.original != item.replacement && item.replacement.chars().any(char::is_alphabetic) && !found.contains(&item) {
            found.push(item);
        }
    };
    let (first_a, first_b) = matches[0];
    gap(&a[..first_a], &b[first_b.saturating_sub(first_a)..first_b]);
    for pair in matches.windows(2) {
        gap(&a[pair[0].0 + 1..pair[1].0], &b[pair[0].1 + 1..pair[1].1]);
    }
    let (last_a, last_b) = matches[matches.len() - 1];
    let trailing = a.len() - last_a - 1;
    gap(&a[last_a + 1..], &b[last_b + 1..b.len().min(last_b + 1 + trailing)]);
    found
}

fn common(a: &[&str], b: &[&str]) -> Vec<(usize, usize)> {
    let width = b.len() + 1;
    let mut table = vec![0u32; (a.len() + 1) * width];
    for i in (0..a.len()).rev() {
        for j in (0..b.len()).rev() {
            table[i * width + j] = if a[i] == b[j] {
                table[(i + 1) * width + j + 1] + 1
            } else {
                table[(i + 1) * width + j].max(table[i * width + j + 1])
            };
        }
    }
    let (mut i, mut j, mut pairs) = (0, 0, vec![]);
    while i < a.len() && j < b.len() {
        if a[i] == b[j] {
            pairs.push((i, j));
            i += 1;
            j += 1;
        } else if table[(i + 1) * width + j] >= table[i * width + j + 1] {
            i += 1;
        } else {
            j += 1;
        }
    }
    pairs
}

/// Corrections worth asking the model about.
pub fn candidates(inserted: &str, field: &str, known: &[String]) -> Vec<Correction> {
    let known: Vec<String> = known.iter().map(|k| k.to_lowercase()).collect();
    corrections(inserted, field)
        .into_iter()
        .filter(|c| !known.contains(&c.replacement.to_lowercase()))
        .take(MAX_CANDIDATES)
        .collect()
}

pub fn confirm_messages(candidates: &[Correction]) -> Vec<ChatMessage> {
    let lines: Vec<_> = candidates.iter().map(|c| format!("\"{}\" -> \"{}\"", c.original, c.replacement)).collect();
    vec![ChatMessage::new(Role::System, CONFIRM_PROMPT), ChatMessage::new(Role::User, lines.join("\n"))]
}

/// Accepts only words that were offered, so the model cannot add its own.
pub fn parse_confirmed(reply: &str, candidates: &[Correction]) -> Vec<String> {
    let mut words: Vec<String> = vec![];
    for line in reply.lines() {
        let word = line.trim().trim_start_matches(['-', '*', '•', ' ']).trim_matches([' ', '"', '“', '”', '\'']);
        if candidates.iter().any(|c| c.replacement == word) && !words.iter().any(|w| w == word) {
            words.push(word.to_string());
        }
    }
    words
}

#[cfg(test)]
mod tests {
    use super::*;

    fn found(inserted: &str, field: &str) -> Vec<(String, String)> {
        corrections(inserted, field).into_iter().map(|c| (c.original, c.replacement)).collect()
    }

    fn pair(a: &str, b: &str) -> Vec<(String, String)> {
        vec![(a.into(), b.into())]
    }

    #[test]
    fn finds_the_changed_word_wherever_it_is() {
        assert_eq!(found("Send it to Kynaps today.", "Hi! Send it to Kynapse today. Thanks"), pair("Kynaps", "Kynapse"));
        assert_eq!(found("Mina wrote it down", "Minah wrote it down"), pair("Mina", "Minah"));
        assert_eq!(found("ask the team at Kynaps", "ask the team at Kynapse"), pair("Kynaps", "Kynapse"));
        assert_eq!(found("오늘 신압소프트 회의", "오늘 사이냅소프트 회의"), pair("신압소프트", "사이냅소프트"));
    }

    #[test]
    fn ignores_rewrites_removals_and_numbers() {
        assert!(found("one two three four", "five six seven eight").is_empty());
        assert!(found("meet me at noon today", "meet me today").is_empty());
        assert!(found("meet at 3 today", "meet at 4 today").is_empty());
        assert!(found("same text", "same text and more").is_empty());
        assert!(found("", "x").is_empty());
    }

    #[test]
    fn the_model_can_only_confirm_offered_words() {
        let offered = candidates("to Kynaps and Mina now", "to Kynapse and Minah now", &["minah".into()]);
        assert_eq!(offered.len(), 1);
        assert_eq!(parse_confirmed("- \"Kynapse\"\nBanana\nKynapse", &offered), ["Kynapse"]);
        assert!(parse_confirmed("NONE", &offered).is_empty());
    }
}
