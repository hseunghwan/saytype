"""Chat completions through the locally logged-in `claude` CLI, locked down to text only.

Every request gets its own CLI process. The process runs with no tools, no MCP servers,
no settings files, no plugins, hooks, or CLAUDE.md, no saved session, and an empty
temporary working directory, so the untrusted prompt can only produce text.
"""

import asyncio
import json
import shutil
import tempfile
import time
from collections.abc import AsyncIterator
from dataclasses import dataclass
from pathlib import Path

from .config import LlmConfig

# Verified against `claude --help` for v2.1.358. Each flag removes one way for the
# model or the local configuration to do more than produce text.
LOCKDOWN_FLAGS = [
    "--print",
    "--tools", "",                                          # no built-in tools
    "--strict-mcp-config", "--mcp-config", '{"mcpServers":{}}',  # no MCP servers
    "--setting-sources", "",                                # no user, project, or local settings
    "--safe-mode",                                          # no CLAUDE.md, skills, plugins, hooks, agents
    "--disable-slash-commands",
    "--no-session-persistence",                             # nothing saved to disk
    "--permission-mode", "dontAsk",                         # deny anything not pre-approved
]

DEFAULT_SYSTEM_PROMPT = "You are a helpful assistant."

# A prewarmed process older than this is replaced instead of used.
SPARE_MAX_AGE_S = 15 * 60


class LlmError(Exception):
    pass


@dataclass(frozen=True)
class Prompt:
    system: str
    user: str


def flatten(messages: list[tuple[str, str]]) -> Prompt:
    """Turn OpenAI (role, content) messages into one system prompt and one user turn."""
    system = "\n\n".join(c for r, c in messages if r == "system") or DEFAULT_SYSTEM_PROMPT
    turns = [(r, c) for r, c in messages if r != "system"]
    if len(turns) == 1 and turns[0][0] == "user":
        return Prompt(system, turns[0][1])
    transcript = "\n\n".join(f"<{r}>\n{c}\n</{r}>" for r, c in turns)
    return Prompt(system, f"{transcript}\n\nWrite the assistant's reply to the last user message.")


def claude_argv(cfg: LlmConfig, system_prompt_file: Path) -> list[str]:
    command = shutil.which(cfg.command) or cfg.command
    return [
        command,
        *LOCKDOWN_FLAGS,
        "--model", cfg.model,
        "--name", "saytype-gateway",  # a fixed name skips the extra session-title API call
        "--system-prompt-file", str(system_prompt_file),
        "--input-format", "stream-json",
        "--output-format", "stream-json",
        "--verbose",
        "--include-partial-messages",
    ]


class ClaudeProcess:
    """One CLI process that answers exactly one user turn."""

    def __init__(self, proc: asyncio.subprocess.Process, tmp: tempfile.TemporaryDirectory):
        self.proc = proc
        self.tmp = tmp
        self.started = time.monotonic()
        self.init: dict | None = None  # the CLI's "init" event: tools, MCP servers, model
        self.result: dict | None = None  # the CLI's final "result" event
        self.stderr = bytearray()
        self.stderr_task = asyncio.create_task(self._drain_stderr())

    @classmethod
    async def spawn(cls, cfg: LlmConfig, system: str) -> "ClaudeProcess":
        tmp = tempfile.TemporaryDirectory(prefix="saytype-llm-")
        root = Path(tmp.name)
        prompt_file = root / "system.txt"
        prompt_file.write_text(system, encoding="utf-8")
        workdir = root / "work"  # stays empty: the CLI's cwd
        workdir.mkdir()
        proc = await asyncio.create_subprocess_exec(
            *claude_argv(cfg, prompt_file),
            cwd=workdir,
            stdin=asyncio.subprocess.PIPE,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
            limit=16 * 1024 * 1024,
        )
        return cls(proc, tmp)

    @property
    def usable(self) -> bool:
        return self.proc.returncode is None and time.monotonic() - self.started < SPARE_MAX_AGE_S

    async def _drain_stderr(self) -> None:
        while chunk := await self.proc.stderr.read(65536):
            self.stderr += chunk

    async def run(self, user: str, timeout_s: float) -> AsyncIterator[str]:
        """Send the user turn and yield text deltas until the CLI reports a result."""
        deadline = time.monotonic() + timeout_s
        message = {"type": "user", "message": {"role": "user", "content": user}}
        self.proc.stdin.write(json.dumps(message).encode() + b"\n")
        await self.proc.stdin.drain()
        self.proc.stdin.close()
        emitted = False
        while True:
            remaining = deadline - time.monotonic()
            try:
                line = await asyncio.wait_for(self.proc.stdout.readline(), max(remaining, 0))
            except TimeoutError:
                raise LlmError(f"claude CLI did not finish within {timeout_s:g} s") from None
            if not line:
                break
            try:
                event = json.loads(line)
            except json.JSONDecodeError:
                continue
            if event.get("subtype") == "init":
                self.init = event
                if event.get("tools") or event.get("mcp_servers"):
                    raise LlmError("claude CLI started with tools or MCP servers; refusing to run")
            elif event.get("type") == "stream_event":
                inner = event.get("event", {})
                delta = inner.get("delta", {})
                if inner.get("content_block", {}).get("type") == "tool_use":
                    raise LlmError("claude CLI attempted a tool call; aborted")
                if inner.get("type") == "content_block_delta" and delta.get("type") == "text_delta":
                    emitted = True
                    yield delta["text"]
            elif event.get("type") == "result":
                self.result = event
                if event.get("is_error"):
                    raise LlmError(f"claude CLI error: {event.get('result') or event.get('subtype')}")
                if not emitted and event.get("result"):
                    yield event["result"]
                return
        await self.proc.wait()
        await self.stderr_task
        detail = self.stderr.decode(errors="replace").strip()[-500:]
        raise LlmError(f"claude CLI exited with code {self.proc.returncode} without a result: {detail}")

    async def close(self) -> None:
        if self.proc.returncode is None:
            self.proc.kill()
        await self.proc.wait()
        await self.stderr_task
        self.tmp.cleanup()


class ClaudeCli:
    """Runs one CLI process per request, optionally from a pool of prewarmed spares.

    A spare is a process already started with a given system prompt and waiting on stdin.
    It still answers only one request, so no conversation state crosses requests.
    """

    def __init__(self, cfg: LlmConfig):
        self.cfg = cfg
        self.spares: dict[str, ClaudeProcess] = {}

    async def _take(self, system: str) -> ClaudeProcess:
        process = self.spares.pop(system, None)
        if process is not None and not process.usable:
            await process.close()
            process = None
        process = process or await ClaudeProcess.spawn(self.cfg, system)
        if self.cfg.prewarm:
            await self._replenish(system)
        return process

    async def _replenish(self, system: str) -> None:
        # Keep spares for the two most recent system prompts only.
        while len(self.spares) >= 2:
            oldest = next(iter(self.spares))
            await self.spares.pop(oldest).close()
        self.spares[system] = await ClaudeProcess.spawn(self.cfg, system)

    async def stream(self, prompt: Prompt) -> AsyncIterator[str]:
        process = await self._take(prompt.system)
        try:
            async for delta in process.run(prompt.user, self.cfg.timeout_s):
                yield delta
        finally:
            await process.close()

    async def complete(self, prompt: Prompt) -> str:
        return "".join([delta async for delta in self.stream(prompt)])

    async def aclose(self) -> None:
        for spare in self.spares.values():
            await spare.close()
        self.spares.clear()
