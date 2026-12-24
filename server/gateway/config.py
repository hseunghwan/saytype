"""Gateway configuration: server/config.toml, then SAYTYPE_* environment overrides."""

import os
import secrets
import tomllib
from enum import Enum
from pathlib import Path

from pydantic import BaseModel, Field, field_validator

SERVER_DIR = Path(__file__).resolve().parent.parent
DEFAULT_CONFIG_PATH = SERVER_DIR / "config.toml"


class LlmBackend(str, Enum):
    CLAUDE = "claude"
    CODEX = "codex"


class ServerConfig(BaseModel):
    hosts: list[str] = ["127.0.0.1", "tailscale"]  # "tailscale" stands for this PC's Tailscale address
    port: int = 8787

    @field_validator("hosts", mode="before")
    @classmethod
    def split_hosts(cls, value: object) -> object:
        if isinstance(value, str):
            return [h.strip() for h in value.split(",") if h.strip()]
        return value


class SttConfig(BaseModel):
    model: str = "large-v3-turbo"
    device: str = "cuda"
    compute_type: str = "float16"


class LlmConfig(BaseModel):
    backend: LlmBackend = LlmBackend.CLAUDE
    command: str = "claude"
    model: str = "haiku"
    timeout_s: float = 60.0
    prewarm: bool = True

    @field_validator("backend")
    @classmethod
    def reject_codex(cls, value: LlmBackend) -> LlmBackend:
        if value is LlmBackend.CODEX:
            raise ValueError(
                "the codex backend is disabled: codex exec cannot run with zero tools "
                "(it still offers the model an `exec` tool), so a transcript could reach a shell. "
                "See README.md, section 'Why codex is disabled'."
            )
        return value


class Config(BaseModel):
    token: str = Field(min_length=16)
    server: ServerConfig = ServerConfig()
    stt: SttConfig = SttConfig()
    llm: LlmConfig = LlmConfig()


# (environment variable, section, key). A section of None is a top-level key.
ENV_OVERRIDES = [
    ("SAYTYPE_TOKEN", None, "token"),
    ("SAYTYPE_HOSTS", "server", "hosts"),
    ("SAYTYPE_PORT", "server", "port"),
    ("SAYTYPE_STT_MODEL", "stt", "model"),
    ("SAYTYPE_STT_DEVICE", "stt", "device"),
    ("SAYTYPE_STT_COMPUTE_TYPE", "stt", "compute_type"),
    ("SAYTYPE_LLM_BACKEND", "llm", "backend"),
    ("SAYTYPE_LLM_COMMAND", "llm", "command"),
    ("SAYTYPE_LLM_MODEL", "llm", "model"),
    ("SAYTYPE_LLM_TIMEOUT_S", "llm", "timeout_s"),
    ("SAYTYPE_LLM_PREWARM", "llm", "prewarm"),
]


def ensure_token(path: Path) -> None:
    """Create the config file, or add a token to it, so every run has a stable token."""
    if not path.exists():
        path.write_text(f'token = "{secrets.token_urlsafe(32)}"\n', encoding="utf-8")
        return
    text = path.read_text(encoding="utf-8")
    if "token" not in tomllib.loads(text):
        # Top-level keys must precede every [table], so the token goes first.
        path.write_text(f'token = "{secrets.token_urlsafe(32)}"\n{text}', encoding="utf-8")


def load_config(path: Path = DEFAULT_CONFIG_PATH, env: dict[str, str] | None = None) -> Config:
    env = os.environ if env is None else env
    if "SAYTYPE_TOKEN" not in env:
        ensure_token(path)
    data = tomllib.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
    for name, section, key in ENV_OVERRIDES:
        if name in env:
            target = data if section is None else data.setdefault(section, {})
            target[key] = env[name]
    return Config.model_validate(data)
