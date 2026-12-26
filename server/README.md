# SayType gateway

The gateway is a Python server for the SayType apps. It runs on a Windows PC with an NVIDIA GPU. It transcribes speech with faster-whisper (`large-v3-turbo`) on the GPU. It polishes the text with the `claude` CLI that is logged in on the PC. It speaks the OpenAI wire format, so any Whisper or OpenAI-compatible client can use it.

## Run the gateway

On Windows, the [desktop app](../desktop/README.md) can do all of this for you. To run the gateway by hand, you need Python 3.11 on `PATH`, an NVIDIA driver with CUDA 12 support, and a logged-in `claude` CLI. Check the login with `claude auth status`.

1. Start the gateway from the repository root:

	```powershell
	powershell -ExecutionPolicy Bypass -File server\run.ps1
	```

	The script creates `server\.venv` if it is missing, installs `requirements.txt`, and runs `python -m gateway`. The first run downloads the Whisper model (about 1.6 GB) to `%USERPROFILE%\.cache\huggingface`.

2. Read the startup log. It lists each address that it bound and the bearer token:

	```
	INFO gateway: listening on http://127.0.0.1:8787/v1
	INFO gateway: listening on http://100.64.0.1:8787/v1
	INFO gateway: bearer token (from C:\...\server\config.toml or SAYTYPE_TOKEN): ...
	INFO gateway: loaded large-v3-turbo on cuda in 2.3 s
	```

3. Check that it answers:

	```powershell
	curl.exe http://127.0.0.1:8787/health
	```

If an address cannot be bound, the gateway logs a warning and serves the other addresses. That happens when Tailscale is down. The gateway exits only when it can bind no address.

## Configuration

The gateway reads `server/config.toml`, then applies `SAYTYPE_*` environment variables on top. The first run creates `config.toml` with a random token. Git ignores the file. Every key except `token` is optional.

```toml
token = "generated on first run"

[server]
hosts = ["127.0.0.1", "tailscale"]
port = 8787

[stt]
model = "large-v3-turbo"
device = "cuda"
compute_type = "float16"

[llm]
backend = "claude"
command = "claude"
model = "haiku"
timeout_s = 60
prewarm = true
```

| Key | Environment variable | Meaning |
| --- | --- | --- |
| `token` | `SAYTYPE_TOKEN` | Bearer token for every `/v1` route. |
| `server.hosts` | `SAYTYPE_HOSTS` (comma separated) | Addresses to bind. The word `tailscale` stands for this PC's Tailscale address, which the gateway looks up when it starts. Do not use `0.0.0.0`. |
| `server.port` | `SAYTYPE_PORT` | Port on every address. |
| `stt.model` | `SAYTYPE_STT_MODEL` | faster-whisper model name or local path. |
| `stt.device` | `SAYTYPE_STT_DEVICE` | `cuda` or `cpu`. |
| `stt.compute_type` | `SAYTYPE_STT_COMPUTE_TYPE` | ctranslate2 compute type, such as `float16` or `int8`. |
| `llm.backend` | `SAYTYPE_LLM_BACKEND` | `claude`. The value `codex` is refused. See [Why codex is disabled](#why-codex-is-disabled). |
| `llm.command` | `SAYTYPE_LLM_COMMAND` | The `claude` executable. |
| `llm.model` | `SAYTYPE_LLM_MODEL` | Model alias or name passed to `claude --model`. |
| `llm.timeout_s` | `SAYTYPE_LLM_TIMEOUT_S` | Seconds before a chat request fails with 502. |
| `llm.prewarm` | `SAYTYPE_LLM_PREWARM` | Keep a started CLI process ready. See [Latency](#latency). |

## Point a client at the gateway

Use these base URLs:

| Client | Base URL |
| --- | --- |
| Phone on Tailscale | the `100.x.y.z` address in the startup log, such as `http://100.64.0.1:8787/v1` |
| Android emulator on this PC | `http://10.0.2.2:8787/v1` (the emulator's name for host `127.0.0.1`) |
| This PC | `http://127.0.0.1:8787/v1` |

Send `Authorization: Bearer <token>` on every `/v1` request. OpenAI SDKs send it when you set the API key to the token. The examples below read the token from `$env:SAYTYPE_TOKEN`. Copy the value from `server\config.toml`.

Transcribe a file:

```powershell
curl.exe http://127.0.0.1:8787/v1/audio/transcriptions -H "Authorization: Bearer $env:SAYTYPE_TOKEN" -F file=@speech.m4a -F language=en -F "prompt=SayType, Tailscale"
```

Polish text:

```powershell
$body = @{ messages = @(@{ role = 'system'; content = 'Fix punctuation. Reply with the text only.' }, @{ role = 'user'; content = 'see you thursday' }) } | ConvertTo-Json -Depth 4
Invoke-RestMethod http://127.0.0.1:8787/v1/chat/completions -Method Post -Headers @{ Authorization = "Bearer $env:SAYTYPE_TOKEN" } -ContentType 'application/json' -Body $body
```

Windows PowerShell 5.1 breaks JSON with escaped quotes when it passes the JSON to `curl.exe`, so this example uses `Invoke-RestMethod`.

Use the OpenAI Python SDK:

```python
from openai import OpenAI

client = OpenAI(base_url="http://127.0.0.1:8787/v1", api_key=TOKEN)
text = client.audio.transcriptions.create(model="whisper-1", file=open("speech.wav", "rb")).text
```

## Endpoints

| Route | Auth | Behavior |
| --- | --- | --- |
| `GET /health` | none | `status`, `stt_model`, `stt_loaded`, `llm_backend`, `llm_model`. |
| `GET /v1/models` | token | The STT model, `whisper-1`, and the LLM model. |
| `POST /v1/audio/transcriptions` | token | Multipart `file` in WAV, Ogg Opus, M4A, MP3, or WebM. The gateway ignores `model`. `language` is an ISO code, and an absent value means auto-detect. `prompt` is Whisper's initial prompt, which suits dictionary terms. A `temperature` above 0 fixes the sampling temperature, and 0 or an absent value lets Whisper retry an unsure passage at up to 0.4. `response_format` is `json`, `text`, or `verbose_json`. |
| `POST /v1/chat/completions` | token | `messages` with `system`, `developer`, `user`, and `assistant` roles. `stream` true returns server-sent events in OpenAI chunk format, ending with `data: [DONE]`. The gateway accepts `model`, `temperature`, and `max_tokens` and ignores them, because the `claude` CLI has no flags for them. `llm.model` always answers. |

Errors use the OpenAI shape `{"error": {"message", "type", "param", "code"}}`. A missing or wrong token returns 401. Bad audio, an unknown language code, or an invalid body returns 400. A CLI failure or timeout returns 502.

Transcription keeps the model loaded on the GPU and runs one transcription at a time. A voice activity filter drops silence, so silent audio returns `{"text": ""}` instead of an invented sentence.

## Security model

The gateway passes the transcript, which is untrusted input, to an agentic CLI. A spoken "delete my files" must only ever produce text. Three layers enforce that.

1. The network layer. The gateway binds `127.0.0.1` and the Tailscale address only, never `0.0.0.0`. Every `/v1` route needs the bearer token. `/health` needs no token and returns only the model names.
2. The CLI flags. Every request starts `claude` with the flags below and an empty temporary working directory. The flags are in `LOCKDOWN_FLAGS` in `gateway/llm.py`.

	| Flag | Effect |
	| --- | --- |
	| `--tools ""` | No built-in tools: no shell, no file read or write, no web fetch, no subagents. |
	| `--strict-mcp-config --mcp-config '{"mcpServers":{}}'` | No MCP servers from any configuration. |
	| `--setting-sources ""` | No user, project, or local settings files, so no settings hooks or permission rules. |
	| `--safe-mode` | No CLAUDE.md, skills, installed plugins, plugin hooks, or claude.ai connectors. |
	| `--disable-slash-commands` | No skills or commands. |
	| `--no-session-persistence` | Nothing is saved to disk. |
	| `--permission-mode dontAsk` | Anything not pre-approved is denied without a prompt. |

3. A runtime check. The CLI reports its tools and MCP servers in its first `init` event. If that list is not empty, or the model emits a `tool_use` block, the gateway kills the process and returns 502.

`tests/test_lockdown.py` proves this against the real CLI. It asks the model to run a shell command that writes a file and to read a secret file. It asserts that the `init` event lists no tools and no MCP servers, that the run took one turn, that the file was not written, and that the secret is not in the reply. It also removes `--tools ""` and asserts that the runtime check refuses to run.

The built-in Anthropic plugins of the CLI, such as telemetry, still load. They add no tools.

### Why codex is disabled

`codex exec` cannot run with zero tools in codex-cli 0.180.0. The test command used `--ignore-user-config`, `--ignore-rules`, `--ephemeral`, `--sandbox read-only`, `--web-search disabled`, `--no-subagents`, and `--disable` for `shell_tool`, `unified_exec`, `code_mode_host`, `apps`, `plugins`, `hooks`, and the browser and computer-use features. The model still received an `exec` tool and called it. The call failed only because the code-mode host was off. A read-only sandbox still lets a tool read any file. Configuration that sets `llm.backend = "codex"` fails at startup with this reason.

## Latency

These figures were measured on a PC with an RTX 4070 SUPER on 2026-12-24 with `claude` 2.1.358 and Haiku. The prompt was a 44-word dictation polish. Rerun the measurement with `.venv\Scripts\python -m scripts.bench_llm`.

| Path | Wall time, median of 7 [range] |
| --- | --- |
| Plain `claude -p --model haiku`, no lockdown flags | 2.45 s [2.28 to 3.88] |
| Gateway, process started when the request arrives (cold) | 1.49 s [1.16 to 1.85] |
| Gateway, prewarmed process (warm) | 0.98 s [0.71 to 1.49], first text at 0.72 s |

The API round trip limits the warm path. In one traced run, the CLI's debug log showed the API request leaving 33 ms after the prompt arrived. The first byte came 746 ms later, and the rest of the reply took 137 ms. A cold start adds about 0.5 s of CLI startup. The lockdown flags save about 1 s over plain `claude -p`. They skip settings, plugins, and MCP loading, and they send a small system prompt instead of Claude Code's large default prompt. The fixed `--name` skips a second API call that the CLI otherwise makes to title the session.

The prewarm keeps one started process for each of the two most recent system prompts. Each process answers one request and then exits, so no conversation state passes between requests. The first request with a new system prompt is cold. A spare process older than 15 minutes is replaced instead of used.

Transcription of 10.8 s of speech takes 0.31 s with the model warm (median of 5) and 0.54 s on the first call.

## Run the tests

```powershell
cd server
.venv\Scripts\python -m pytest
```

The tests load the real model on the GPU and call the real `claude` CLI. They synthesize English speech with Windows SAPI (`System.Speech`) and need the en-US voice, which Windows includes.

## Troubleshooting

- If the phone cannot connect over Tailscale, Windows Firewall may block inbound TCP 8787. Add an inbound rule for that port on the Tailscale interface.
- If `claude` prints that the sign-in ends soon, run `claude auth login` again. For unattended use, `claude setup-token` creates a long-lived token.
