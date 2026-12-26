//! The client for the gateway, or any other server that speaks the OpenAI wire format.
use crate::session::ErrorKind;
use crate::settings::ServerSettings;
use crate::stream::{ChatStreamParser, strip_think};
use futures_util::StreamExt;
use reqwest::{Client, RequestBuilder, Response, StatusCode, multipart};
use serde::Serialize;
use serde_json::{Value, json};
use std::time::Duration;
use url::Url;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Role {
    System,
    User,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct ChatMessage {
    pub role: Role,
    pub content: String,
}

impl ChatMessage {
    pub fn new(role: Role, content: impl Into<String>) -> Self {
        Self { role, content: content.into() }
    }
}

#[derive(Debug, Clone, thiserror::Error)]
#[error("{message}")]
pub struct GatewayError {
    pub kind: ErrorKind,
    pub message: String,
}

impl GatewayError {
    pub fn new(kind: ErrorKind, message: impl Into<String>) -> Self {
        Self { kind, message: message.into() }
    }
}

impl From<reqwest::Error> for GatewayError {
    fn from(error: reqwest::Error) -> Self {
        let kind = if error.is_timeout() { ErrorKind::Timeout } else { ErrorKind::Network };
        // The URL stays out of the message: messages reach the log.
        Self::new(kind, error.without_url().to_string())
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Health {
    pub stt_model: Option<String>,
    pub stt_loaded: Option<bool>,
    pub llm_model: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
#[serde(tag = "kind", rename_all = "camelCase")]
pub enum ServerCheck {
    #[serde(rename_all = "camelCase")]
    Ready {
        stt_model: Option<String>,
        llm_model: Option<String>,
    },
    BadAddress,
    Unreachable,
    WrongAddress,
    ModelNotReady,
    NoToken,
    WrongToken,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[serde(rename_all = "camelCase")]
pub enum AddressProblem {
    Empty,
    NotHttp,
    Malformed,
}

pub fn parse_address(raw: &str) -> Result<Url, AddressProblem> {
    let raw = raw.trim();
    if raw.is_empty() {
        return Err(AddressProblem::Empty);
    }
    let lower = raw.to_ascii_lowercase();
    if !lower.starts_with("http://") && !lower.starts_with("https://") {
        return Err(AddressProblem::NotHttp);
    }
    Url::parse(raw).ok().filter(|u| u.host().is_some()).ok_or(AddressProblem::Malformed)
}

const BACKOFF: [Duration; 2] = [Duration::from_secs(1), Duration::from_secs(2)];
const REQUEST_TIMEOUT: Duration = Duration::from_secs(60);
const PROBE_TIMEOUT: Duration = Duration::from_secs(10);

#[derive(Clone)]
pub struct Gateway {
    client: Client,
    base: Url,
    token: String,
    stt_model: String,
    llm_model: String,
    backoff: [Duration; 2],
}

impl Gateway {
    pub fn new(client: Client, server: &ServerSettings) -> Result<Self, GatewayError> {
        let base = parse_address(&server.base_url)
            .map_err(|_| GatewayError::new(ErrorKind::Network, "Server URL is not a valid http(s) URL"))?;
        Ok(Self {
            client,
            base,
            token: server.token.trim().into(),
            stt_model: server.stt_model.trim().into(),
            llm_model: server.llm_model.trim().into(),
            backoff: BACKOFF,
        })
    }

    pub async fn health(&self) -> Result<Health, GatewayError> {
        let mut root = self.segments();
        if root.last().is_some_and(|s| s == "v1") {
            root.pop();
        }
        let request = self.client.get(self.url(&root, &["health"])).timeout(PROBE_TIMEOUT);
        let body = read_json(send(request).await?).await?;
        Ok(Health {
            stt_model: body["stt_model"].as_str().map(Into::into),
            stt_loaded: body["stt_loaded"].as_bool(),
            llm_model: body["llm_model"].as_str().map(Into::into),
        })
    }

    pub async fn models(&self) -> Result<(), GatewayError> {
        let body =
            read_json(send(self.authorized(self.client.get(self.endpoint(&["models"]))).timeout(PROBE_TIMEOUT)).await?).await?;
        if body["data"].is_array() { Ok(()) } else { Err(GatewayError::new(ErrorKind::Unknown, "models response has no data")) }
    }

    /// Finds out whether dictation would work, and if not, what the user has to fix.
    pub async fn check(&self) -> ServerCheck {
        let health = match self.health().await {
            Ok(health) => health,
            Err(e) if matches!(e.kind, ErrorKind::Network | ErrorKind::Timeout) => return ServerCheck::Unreachable,
            Err(_) => return ServerCheck::WrongAddress,
        };
        match self.models().await {
            Ok(()) if health.stt_loaded == Some(false) => ServerCheck::ModelNotReady,
            Ok(()) => ServerCheck::Ready { stt_model: health.stt_model, llm_model: health.llm_model },
            Err(e) if e.kind == ErrorKind::Auth && self.token.is_empty() => ServerCheck::NoToken,
            Err(e) if e.kind == ErrorKind::Auth => ServerCheck::WrongToken,
            Err(e) if matches!(e.kind, ErrorKind::Network | ErrorKind::Timeout) => ServerCheck::Unreachable,
            Err(_) => ServerCheck::WrongAddress,
        }
    }

    pub async fn transcribe(&self, wav: Vec<u8>, language: Option<&str>, prompt: Option<&str>) -> Result<String, GatewayError> {
        let build = || {
            let file = multipart::Part::bytes(wav.clone()).file_name("audio.wav").mime_str("audio/wav").expect("valid mime type");
            let mut form = multipart::Form::new().text("model", self.stt_model.clone()).part("file", file);
            if let Some(language) = language {
                form = form.text("language", language.to_string());
            }
            if let Some(prompt) = prompt.filter(|p| !p.trim().is_empty()) {
                form = form.text("prompt", prompt.to_string());
            }
            self.authorized(self.client.post(self.endpoint(&["audio", "transcriptions"])))
                .multipart(form)
                .timeout(REQUEST_TIMEOUT)
        };
        let body = read_json(self.send_with_retry(build, false).await?).await?;
        if !body["error"].is_null() {
            return Err(GatewayError::new(ErrorKind::Unknown, "Transcription service returned an error response"));
        }
        body["text"]
            .as_str()
            .map(|t| t.trim().to_string())
            .ok_or_else(|| GatewayError::new(ErrorKind::Unknown, "Transcription response has no text"))
    }

    pub async fn complete(&self, messages: &[ChatMessage]) -> Result<String, GatewayError> {
        let payload = json!({
            "model": self.llm_model, "messages": messages, "stream": true, "max_tokens": 4096, "temperature": 0.3,
        });
        let build = || {
            self.authorized(self.client.post(self.endpoint(&["chat", "completions"])))
                .header("Accept", "text/event-stream")
                .json(&payload)
                .timeout(REQUEST_TIMEOUT)
        };
        let mut stream = self.send_with_retry(build, true).await?.bytes_stream();
        let mut parser = ChatStreamParser::default();
        let mut pending = Vec::new();
        let mut text = String::new();
        while !parser.finished {
            let Some(chunk) = stream.next().await else {
                // A last line without a line ending still counts.
                if !pending.is_empty() {
                    text.extend(parser.line(&decode(&std::mem::take(&mut pending)))?);
                }
                text.extend(parser.line("")?);
                break;
            };
            pending.extend_from_slice(&chunk?);
            while let Some(end) = pending.iter().position(|b| *b == b'\n') {
                let line: Vec<u8> = pending.drain(..=end).collect();
                text.extend(parser.line(&decode(&line))?);
            }
        }
        text.extend(parser.end()?);
        let answer = strip_think(&text).trim().to_string();
        if answer.is_empty() {
            return Err(GatewayError::new(ErrorKind::Unknown, "LLM returned an empty answer"));
        }
        Ok(answer)
    }

    fn segments(&self) -> Vec<String> {
        self.base.path_segments().into_iter().flatten().filter(|s| !s.is_empty()).map(Into::into).collect()
    }

    fn endpoint(&self, path: &[&str]) -> Url {
        self.url(&self.segments(), path)
    }

    fn url(&self, root: &[String], path: &[&str]) -> Url {
        let mut url = self.base.clone();
        let all: Vec<&str> = root.iter().map(String::as_str).chain(path.iter().copied()).collect();
        url.set_path(&all.join("/"));
        url
    }

    fn authorized(&self, request: RequestBuilder) -> RequestBuilder {
        if self.token.is_empty() { request } else { request.bearer_auth(&self.token) }
    }

    /// Retries server errors and timeouts. A lost connection is retried only when `retry_connect` is set.
    async fn send_with_retry(&self, build: impl Fn() -> RequestBuilder, retry_connect: bool) -> Result<Response, GatewayError> {
        let mut waits = self.backoff.iter();
        loop {
            let error = match send(build()).await {
                Ok(response) => return Ok(response),
                Err(Failure { error, retryable }) => match retryable {
                    Retry::Never => return Err(error),
                    Retry::OnConnect if !retry_connect => return Err(error),
                    _ => error,
                },
            };
            match waits.next() {
                Some(wait) => tokio::time::sleep(*wait).await,
                None => return Err(error),
            }
        }
    }
}

enum Retry {
    Never,
    OnConnect,
    Always,
}

struct Failure {
    error: GatewayError,
    retryable: Retry,
}

impl From<Failure> for GatewayError {
    fn from(failure: Failure) -> Self {
        failure.error
    }
}

async fn send(request: RequestBuilder) -> Result<Response, Failure> {
    let response = request.send().await.map_err(|e| {
        let error = GatewayError::from(e);
        let retryable = if error.kind == ErrorKind::Timeout { Retry::Always } else { Retry::OnConnect };
        Failure { error, retryable }
    })?;
    let status = response.status();
    if status.is_success() {
        return Ok(response);
    }
    let kind = match status {
        StatusCode::UNAUTHORIZED | StatusCode::FORBIDDEN => ErrorKind::Auth,
        _ => ErrorKind::Unknown,
    };
    let retryable = if status.is_server_error() { Retry::Always } else { Retry::Never };
    Err(Failure { error: GatewayError::new(kind, format!("HTTP {}", status.as_u16())), retryable })
}

async fn read_json(response: Response) -> Result<Value, GatewayError> {
    let bytes = response.bytes().await?;
    serde_json::from_slice::<Value>(&bytes)
        .ok()
        .filter(Value::is_object)
        .ok_or_else(|| GatewayError::new(ErrorKind::Unknown, "Server answered with something that is not JSON"))
}

fn decode(line: &[u8]) -> String {
    String::from_utf8_lossy(line).trim_end_matches(['\r', '\n']).to_string()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::{Arc, Mutex};
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;

    /// Answers one connection per reply and records what it was sent.
    async fn server(replies: Vec<(u16, &'static str)>) -> (Gateway, Arc<Mutex<Vec<String>>>) {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let address = listener.local_addr().unwrap();
        let seen = Arc::new(Mutex::new(Vec::new()));
        let log = seen.clone();
        tokio::spawn(async move {
            for (status, body) in replies {
                let (mut socket, _) = listener.accept().await.unwrap();
                let mut data = Vec::new();
                let mut buffer = [0; 4096];
                loop {
                    let read = socket.read(&mut buffer).await.unwrap();
                    data.extend_from_slice(&buffer[..read]);
                    let text = String::from_utf8_lossy(&data).to_string();
                    if let Some((head, sent)) = text.split_once("\r\n\r\n") {
                        let length = head
                            .lines()
                            .find_map(|l| l.to_lowercase().strip_prefix("content-length: ").map(|v| v.parse::<usize>().unwrap()));
                        if read == 0 || sent.len() >= length.unwrap_or(0) {
                            log.lock().unwrap().push(text);
                            break;
                        }
                    }
                }
                let reply = format!("HTTP/1.1 {status} X\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len());
                socket.write_all(reply.as_bytes()).await.unwrap();
            }
        });
        let settings = ServerSettings { base_url: format!("http://{address}/v1/"), token: "secret".into(), ..Default::default() };
        let mut gateway = Gateway::new(Client::new(), &settings).unwrap();
        gateway.backoff = [Duration::from_millis(1); 2];
        (gateway, seen)
    }

    const HEALTH: &str = r#"{"status":"ok","stt_model":"turbo","stt_loaded":true,"llm_model":"haiku"}"#;

    #[tokio::test]
    async fn transcribe_sends_the_clip_and_retries_a_server_error() {
        let (gateway, seen) = server(vec![(503, "{}"), (200, r#"{"text":" 안녕 "}"#)]).await;
        assert_eq!(gateway.transcribe(b"RIFF".to_vec(), Some("ko"), Some("Kynapse")).await.unwrap(), "안녕");
        let seen = seen.lock().unwrap();
        assert_eq!(seen.len(), 2);
        assert!(seen[1].starts_with("POST /v1/audio/transcriptions "));
        for part in ["authorization: Bearer secret", "name=\"language\"\r\n\r\nko", "name=\"prompt\"\r\n\r\nKynapse", "RIFF"] {
            assert!(seen[1].contains(part), "{part}");
        }
    }

    #[tokio::test]
    async fn a_wrong_token_is_not_retried() {
        let (gateway, seen) = server(vec![(401, "{}"), (200, "{}")]).await;
        assert_eq!(gateway.complete(&[]).await.unwrap_err().kind, ErrorKind::Auth);
        assert_eq!(seen.lock().unwrap().len(), 1);
    }

    #[tokio::test]
    async fn complete_joins_the_stream() {
        let body = "data: {\"choices\":[{\"delta\":{\"content\":\"<think>x</think>Hel\"}}]}\r\n\r\ndata: {\"choices\":[{\"delta\":{\"content\":\"lo\"}}]}\r\n\r\ndata: [DONE]";
        let (gateway, seen) = server(vec![(200, body)]).await;
        assert_eq!(gateway.complete(&[ChatMessage::new(Role::User, "hi")]).await.unwrap(), "Hello");
        assert!(
            seen.lock().unwrap()[0].contains(r#"{"content":"hi","role":"user"}"#)
                || seen.lock().unwrap()[0].contains(r#"{"role":"user","content":"hi"}"#)
        );
    }

    #[tokio::test]
    async fn check_names_the_problem() {
        let cases = [
            (
                vec![(200, HEALTH), (200, r#"{"data":[]}"#)],
                ServerCheck::Ready { stt_model: Some("turbo".into()), llm_model: Some("haiku".into()) },
            ),
            (vec![(200, HEALTH), (401, "{}")], ServerCheck::WrongToken),
            (vec![(200, r#"{"stt_loaded":false}"#), (200, r#"{"data":[]}"#)], ServerCheck::ModelNotReady),
            (vec![(200, "<html>")], ServerCheck::WrongAddress),
            (vec![], ServerCheck::Unreachable),
        ];
        for (replies, expected) in cases {
            let (gateway, seen) = server(replies).await;
            assert_eq!(gateway.check().await, expected);
            assert!(seen.lock().unwrap().iter().take(1).all(|first| first.starts_with("GET /health ")));
        }
    }

    #[test]
    fn addresses_are_explained() {
        assert_eq!(parse_address(" "), Err(AddressProblem::Empty));
        assert_eq!(parse_address("100.64.0.1:8787"), Err(AddressProblem::NotHttp));
        assert_eq!(parse_address("http://"), Err(AddressProblem::Malformed));
        assert!(parse_address(" http://100.64.0.1:8787/v1 ").is_ok());
    }
}
