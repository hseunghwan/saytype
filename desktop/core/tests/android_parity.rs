//! The phone and the desktop must tell the model the same thing. A prompt changed in one app has to change in the other.
use saytype_core::prompt;

const TASK_PROMPTS: &str =
    concat!(env!("CARGO_MANIFEST_DIR"), "/../../android/app/src/main/java/com/saytype/android/core/prompt/TaskPrompts.kt");

fn kotlin_prompt(source: &str, name: &str) -> String {
    let start = source.find(name).unwrap_or_else(|| panic!("{name} is gone from TaskPrompts.kt"));
    let open = start + source[start..].find("\"\"\"").unwrap() + 3;
    let close = open + source[open..].find("\"\"\"").unwrap();
    source[open..close].to_string()
}

fn expand(raw: &str) -> String {
    let mut text = raw.replace("$target", "{target}");
    if let Some(at) = text.find("${replyOnly(\"") {
        let rest = &text[at + "${replyOnly(\"".len()..];
        let what = rest[..rest.find('"').unwrap()].to_string();
        text = format!(
            "{}Your reply is pasted straight into the user's text field. Reply with the {what} and nothing else: \
             no preface, no comment, no question, no quotation marks around it, no alternatives.",
            &text[..at]
        );
    }
    text
}

#[test]
fn prompts_match_the_android_app() {
    let source = std::fs::read_to_string(TASK_PROMPTS).unwrap().replace("\r\n", "\n");
    for (name, ours) in [
        ("val DICTATE", prompt::DICTATE),
        ("fun translate", prompt::TRANSLATE),
        ("const val REWRITE", prompt::REWRITE),
        ("val DRAFT", prompt::DRAFT),
    ] {
        assert_eq!(expand(&kotlin_prompt(&source, name)), ours.replace("\r\n", "\n"), "{name}");
    }
}
