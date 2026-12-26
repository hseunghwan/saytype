//! Adds a space around inserted text where the neighbouring words need one.
use unicode_script::{Script, UnicodeScript};

const CLOSING: &str = ".,!?;:)]}\"'”’…%";
const OPENING: &str = "([{“‘";

pub fn fit(text: &str, before: &str, after: &str) -> String {
    let lead = if needs_space(before, text) { " " } else { "" };
    let trail = if needs_space(text, after) { " " } else { "" };
    format!("{lead}{text}{trail}")
}

fn needs_space(left: &str, right: &str) -> bool {
    let (Some(last), Some(first)) = (left.chars().next_back(), right.chars().next()) else { return false };
    !unspaced(last)
        && !unspaced(first)
        && (last.is_alphanumeric() || (CLOSING.contains(last) && !opens_quote(left)))
        && (first.is_alphanumeric() || OPENING.contains(first))
}

fn opens_quote(left: &str) -> bool {
    let mut chars = left.chars().rev();
    matches!(chars.next(), Some('"' | '\'')) && chars.next().is_none_or(|c| c.is_whitespace() || "([{".contains(c))
}

fn unspaced(c: char) -> bool {
    matches!(
        c.script(),
        Script::Han | Script::Hiragana | Script::Katakana | Script::Thai | Script::Lao | Script::Khmer | Script::Myanmar
    )
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn spaces_follow_the_script_and_punctuation() {
        for (before, text, after, expected) in [
            ("", "Hi.", "", "Hi."),
            ("Hello.", "Next", "", " Next"),
            ("Hello ", "there", "friend", "there "),
            ("안녕하세요.", "반갑습니다.", "", " 반갑습니다."),
            ("你好", "世界", "", "世界"),
            ("(", "note", ")", "note"),
            ("say \"", "hi", "\"", "hi"),
            ("he said \"hi\"", "then", "", " then"),
            ("line\n", "Next", "", "Next"),
            ("word", ", and", "", ", and"),
        ] {
            assert_eq!(fit(text, before, after), expected, "{before:?} {text:?} {after:?}");
        }
    }
}
