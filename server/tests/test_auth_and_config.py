import pydantic
import pytest

from gateway import __main__ as entry
from gateway.config import LlmBackend, load_config

V1_ROUTES = [
    ("get", "/v1/models", {}),
    ("post", "/v1/audio/transcriptions", {"files": {"file": ("a.wav", b"x")}}),
    ("post", "/v1/chat/completions", {"json": {"messages": [{"role": "user", "content": "hi"}]}}),
]


def test_health_needs_no_token(client):
    body = client.get("/health").json()
    assert body["status"] == "ok"
    assert body["stt_loaded"] is True
    assert body["llm_backend"] == "claude"


@pytest.mark.parametrize("method,path,kwargs", V1_ROUTES)
@pytest.mark.parametrize("header", [None, "Bearer wrong-token", "Basic dGVzdA=="])
def test_v1_routes_reject_missing_or_wrong_token(client, method, path, kwargs, header):
    headers = {"Authorization": header} if header else {}
    r = getattr(client, method)(path, headers=headers, **kwargs)
    assert r.status_code == 401
    assert r.json()["error"]["code"] == "invalid_api_key"


def test_models_lists_whisper_and_llm(client, auth):
    ids = [m["id"] for m in client.get("/v1/models", headers=auth).json()["data"]]
    assert {"whisper-1", "large-v3-turbo", "haiku"} <= set(ids)


def test_first_run_writes_a_token_that_stays_stable(tmp_path):
    path = tmp_path / "config.toml"
    first = load_config(path, env={})
    assert len(first.token) >= 32
    assert load_config(path, env={}).token == first.token


def test_existing_config_without_token_gets_one_and_keeps_settings(tmp_path):
    path = tmp_path / "config.toml"
    path.write_text('[server]\nport = 9000\n', encoding="utf-8")
    cfg = load_config(path, env={})
    assert cfg.server.port == 9000
    assert load_config(path, env={}).token == cfg.token


def test_env_overrides_file(tmp_path):
    path = tmp_path / "config.toml"
    path.write_text('token = "file-token-0123456789"\n[server]\nport = 9000\n', encoding="utf-8")
    cfg = load_config(path, env={"SAYTYPE_PORT": "9100", "SAYTYPE_HOSTS": "127.0.0.1, 10.0.0.5", "SAYTYPE_LLM_MODEL": "sonnet"})
    assert cfg.server.port == 9100
    assert cfg.server.hosts == ["127.0.0.1", "10.0.0.5"]
    assert cfg.llm.model == "sonnet"
    assert cfg.llm.backend is LlmBackend.CLAUDE


def test_codex_backend_is_refused(tmp_path):
    with pytest.raises(pydantic.ValidationError, match="codex backend is disabled"):
        load_config(tmp_path / "config.toml", env={"SAYTYPE_LLM_BACKEND": "codex"})


@pytest.mark.parametrize("address,expected", [("100.64.0.7", ["127.0.0.1", "100.64.0.7"]), (None, ["127.0.0.1"])])
def test_tailscale_host_becomes_the_address_or_is_skipped(monkeypatch, address, expected):
    monkeypatch.setattr(entry, "tailscale_address", lambda: address)
    assert entry.resolve(["127.0.0.1", "tailscale"]) == expected
