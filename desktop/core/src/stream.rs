//! Reads the server-sent events of a chat reply.
use crate::gateway::GatewayError;
use crate::session::ErrorKind;
use serde_json::Value;

fn unknown(message: &str) -> GatewayError {
    GatewayError::new(ErrorKind::Unknown, message)
}

#[derive(Default)]
pub struct ChatStreamParser {
    data: String,
    has_data: bool,
    started: bool,
    content: bool,
    reasoning: String,
    pub finished: bool,
}

impl ChatStreamParser {
    /// Takes one line without its line ending and returns the text it completes.
    pub fn line(&mut self, raw: &str) -> Result<Option<String>, GatewayError> {
        let line = if self.started { raw } else { raw.trim_start_matches('\u{FEFF}') };
        self.started = true;
        if line.is_empty() {
            return self.dispatch();
        }
        if let Some(value) = line.strip_prefix("data:") {
            if self.has_data {
                self.data.push('\n');
            }
            self.data.push_str(value.strip_prefix(' ').unwrap_or(value));
            self.has_data = true;
        }
        Ok(None)
    }

    /// Call when the stream closes. Returns the reasoning text when the model sent nothing else.
    pub fn end(&self) -> Result<Option<String>, GatewayError> {
        if !self.finished {
            return Err(GatewayError::new(ErrorKind::Network, "LLM stream is incomplete"));
        }
        Ok((!self.content && !self.reasoning.trim().is_empty()).then(|| self.reasoning.clone()))
    }

    fn dispatch(&mut self) -> Result<Option<String>, GatewayError> {
        let event = std::mem::take(&mut self.data);
        if !std::mem::take(&mut self.has_data) || event.is_empty() || self.finished {
            return Ok(None);
        }
        if event == "[DONE]" {
            self.finished = true;
            return Ok(None);
        }
        let body: Value = serde_json::from_str(&event).map_err(|_| unknown("Invalid LLM stream event"))?;
        if !body.is_object() {
            return Err(unknown("Invalid LLM stream event"));
        }
        if !body["error"].is_null() {
            return Err(unknown("LLM stream reported an error"));
        }
        let choice = &body["choices"][0];
        match choice["finish_reason"].as_str() {
            None => {}
            Some("stop") => self.finished = true,
            Some("length") => return Err(unknown("LLM response was truncated")),
            Some(reason) => return Err(unknown(&format!("LLM stopped with {reason}"))),
        }
        if let Some(text) = choice["delta"]["reasoning_content"].as_str() {
            self.reasoning.push_str(text);
        }
        match choice["delta"]["content"].as_str() {
            Some(text) if !text.is_empty() => {
                self.content = true;
                Ok(Some(text.to_string()))
            }
            _ => Ok(None),
        }
    }
}

/// Drops `<think>…</think>` blocks that some models put in their answer.
pub fn strip_think(text: &str) -> String {
    let mut out = String::new();
    let mut rest = text;
    while let Some(start) = rest.find("<think>") {
        out.push_str(&rest[..start]);
        match rest[start..].find("</think>") {
            Some(end) => rest = &rest[start + end + "</think>".len()..],
            None => return out,
        }
    }
    out + rest
}

#[cfg(test)]
mod tests {
    use super::*;

    fn run(lines: &[&str]) -> Result<String, GatewayError> {
        let mut parser = ChatStreamParser::default();
        let mut out = String::new();
        for line in lines {
            out.extend(parser.line(line)?);
        }
        out.extend(parser.end()?);
        Ok(out)
    }

    fn delta(text: &str) -> String {
        format!(r#"data: {{"choices":[{{"delta":{{"content":"{text}"}}}}]}}"#)
    }

    #[test]
    fn joins_deltas_until_done() {
        let (a, b) = (delta("안녕"), delta("하세요"));
        assert_eq!(run(&["\u{FEFF}: ping", &a, "", &b, "", "data: [DONE]", ""]).unwrap(), "안녕하세요");
    }

    #[test]
    fn a_cut_or_failed_stream_is_an_error() {
        let a = delta("hi");
        assert_eq!(run(&[&a, ""]).unwrap_err().kind, ErrorKind::Network);
        for bad in [r#"data: {"error":{"message":"x"}}"#, "data: nope", r#"data: {"choices":[{"finish_reason":"length"}]}"#] {
            assert_eq!(run(&[bad, ""]).unwrap_err().kind, ErrorKind::Unknown, "{bad}");
        }
    }

    #[test]
    fn reasoning_is_used_only_when_there_is_no_answer() {
        let thought = r#"data: {"choices":[{"delta":{"reasoning_content":"hm"}}]}"#;
        let a = delta("hi");
        assert_eq!(run(&[thought, "", "data: [DONE]", ""]).unwrap(), "hm");
        assert_eq!(run(&[thought, "", &a, "", "data: [DONE]", ""]).unwrap(), "hi");
    }

    #[test]
    fn think_blocks_are_removed() {
        assert_eq!(strip_think("a<think>x</think>b<think>y</think>c"), "abc");
        assert_eq!(strip_think("a<think>never closed"), "a");
        assert_eq!(strip_think("1 < 2"), "1 < 2");
    }
}
