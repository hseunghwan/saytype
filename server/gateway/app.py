"""OpenAI-compatible HTTP API: /v1/audio/transcriptions and /v1/chat/completions."""

import io
import json
import logging
import secrets
import time
import uuid
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from typing import Literal

from fastapi import APIRouter, Depends, FastAPI, File, Form, Request, UploadFile
from fastapi.concurrency import run_in_threadpool
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse, PlainTextResponse, StreamingResponse
from pydantic import BaseModel, Field

from .config import Config
from .llm import ClaudeCli, LlmError, flatten
from .stt import InputError, Transcriber

log = logging.getLogger("gateway")


class ApiError(Exception):
    def __init__(self, status: int, message: str, type_: str = "invalid_request_error", code: str | None = None):
        self.status, self.message, self.type, self.code = status, message, type_, code


def error_body(message: str, type_: str, code: str | None = None) -> dict:
    return {"error": {"message": message, "type": type_, "param": None, "code": code}}


# OpenAI wire shapes for chat. Unknown request fields are accepted and ignored.


class TextPart(BaseModel):
    type: Literal["text"]
    text: str


class ChatMessage(BaseModel):
    role: Literal["system", "developer", "user", "assistant"]
    content: str | list[TextPart] | None = None

    def text(self) -> str:
        if isinstance(self.content, list):
            return "".join(p.text for p in self.content)
        return self.content or ""


class ChatRequest(BaseModel):
    model: str | None = None  # ignored: the configured llm.model always answers
    messages: list[ChatMessage] = Field(min_length=1)
    stream: bool = False
    temperature: float | None = None  # accepted, ignored: the CLI has no flag for it
    max_tokens: int | None = None  # accepted, ignored: the CLI has no flag for it


def create_app(cfg: Config, transcriber: Transcriber | None = None, llm: ClaudeCli | None = None) -> FastAPI:
    state: dict = {"transcriber": transcriber, "llm": llm or ClaudeCli(cfg.llm)}

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        if state["transcriber"] is None:
            start = time.perf_counter()
            state["transcriber"] = await run_in_threadpool(Transcriber, cfg.stt)
            log.info("loaded %s on %s in %.1f s", cfg.stt.model, cfg.stt.device, time.perf_counter() - start)
        yield
        await state["llm"].aclose()

    app = FastAPI(title="SayType gateway", lifespan=lifespan)

    @app.exception_handler(ApiError)
    async def on_api_error(request: Request, e: ApiError) -> JSONResponse:
        return JSONResponse(error_body(e.message, e.type, e.code), status_code=e.status)

    @app.exception_handler(RequestValidationError)
    async def on_validation_error(request: Request, e: RequestValidationError) -> JSONResponse:
        detail = "; ".join(f"{'.'.join(map(str, err['loc']))}: {err['msg']}" for err in e.errors())
        return JSONResponse(error_body(detail, "invalid_request_error"), status_code=400)

    def require_token(request: Request) -> None:
        scheme, _, token = request.headers.get("authorization", "").partition(" ")
        if scheme.lower() != "bearer" or not secrets.compare_digest(token.encode(), cfg.token.encode()):
            raise ApiError(401, "missing or invalid bearer token", code="invalid_api_key")

    @app.get("/health")
    async def health() -> dict:
        return {
            "status": "ok",
            "stt_model": cfg.stt.model,
            "stt_loaded": state["transcriber"] is not None,
            "llm_backend": cfg.llm.backend.value,
            "llm_model": cfg.llm.model,
        }

    v1 = APIRouter(prefix="/v1", dependencies=[Depends(require_token)])

    @v1.get("/models")
    async def models() -> dict:
        ids = [cfg.stt.model, "whisper-1", cfg.llm.model]
        return {
            "object": "list",
            "data": [{"id": i, "object": "model", "created": 0, "owned_by": "saytype"} for i in ids],
        }

    @v1.post("/audio/transcriptions")
    async def transcriptions(
        file: UploadFile = File(...),
        model: str = Form("whisper-1"),  # ignored: the configured stt.model always answers
        language: str | None = Form(None),
        prompt: str | None = Form(None),
        temperature: float | None = Form(None),
        response_format: Literal["json", "text", "verbose_json"] = Form("json"),
    ):
        audio = io.BytesIO(await file.read())
        start = time.perf_counter()
        try:
            result = await run_in_threadpool(
                state["transcriber"].transcribe, audio, language or None, prompt or None, temperature
            )
        except InputError as e:
            raise ApiError(400, str(e)) from None
        log.info("transcribed %.1f s of audio in %.2f s", result.duration, time.perf_counter() - start)
        if response_format == "text":
            return PlainTextResponse(result.text)
        if response_format == "json":
            return {"text": result.text}
        return {
            "task": "transcribe",
            "language": result.language,
            "duration": result.duration,
            "text": result.text,
            "segments": [
                {
                    "id": s.id,
                    "seek": s.seek,
                    "start": s.start,
                    "end": s.end,
                    "text": s.text,
                    "tokens": s.tokens,
                    "temperature": s.temperature,
                    "avg_logprob": s.avg_logprob,
                    "compression_ratio": s.compression_ratio,
                    "no_speech_prob": s.no_speech_prob,
                }
                for s in result.segments
            ],
        }

    @v1.post("/chat/completions")
    async def chat_completions(body: ChatRequest):
        roles = {"developer": "system"}
        prompt = flatten([(roles.get(m.role, m.role), m.text()) for m in body.messages])
        completion_id = f"chatcmpl-{uuid.uuid4().hex}"
        created = int(time.time())
        start = time.perf_counter()

        if not body.stream:
            try:
                text = await state["llm"].complete(prompt)
            except LlmError as e:
                raise ApiError(502, str(e), "server_error") from None
            log.info("chat completion in %.2f s", time.perf_counter() - start)
            return {
                "id": completion_id,
                "object": "chat.completion",
                "created": created,
                "model": cfg.llm.model,
                "choices": [
                    {"index": 0, "message": {"role": "assistant", "content": text}, "finish_reason": "stop"}
                ],
            }

        def chunk(delta: dict, finish_reason: str | None = None) -> str:
            payload = {
                "id": completion_id,
                "object": "chat.completion.chunk",
                "created": created,
                "model": cfg.llm.model,
                "choices": [{"index": 0, "delta": delta, "finish_reason": finish_reason}],
            }
            return f"data: {json.dumps(payload)}\n\n"

        deltas = state["llm"].stream(prompt)
        # Wait for the first delta before sending headers, so a CLI failure is still an HTTP error.
        try:
            first = await anext(deltas, None)
        except LlmError as e:
            raise ApiError(502, str(e), "server_error") from None

        async def events() -> AsyncIterator[str]:
            yield chunk({"role": "assistant", "content": ""})
            try:
                if first is not None:
                    yield chunk({"content": first})
                async for delta in deltas:
                    yield chunk({"content": delta})
                yield chunk({}, "stop")
                log.info("streamed chat completion in %.2f s", time.perf_counter() - start)
            except LlmError as e:
                yield f"data: {json.dumps(error_body(str(e), 'server_error'))}\n\n"
            finally:
                await deltas.aclose()
            yield "data: [DONE]\n\n"

        return StreamingResponse(events(), media_type="text/event-stream")

    app.include_router(v1)
    return app
