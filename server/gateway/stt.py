"""Speech to text with faster-whisper, loaded once and kept on the GPU."""

import os
import threading
from dataclasses import dataclass
from pathlib import Path
from typing import BinaryIO

from .config import SttConfig


def add_cuda_dll_dirs() -> None:
    """Let ctranslate2 load cuBLAS and cuDNN from the nvidia-* pip wheels in the venv."""
    if os.name != "nt":
        return
    import nvidia

    for base in nvidia.__path__:
        for lib in ("cublas", "cudnn"):
            bin_dir = Path(base) / lib / "bin"
            if bin_dir.is_dir():
                os.add_dll_directory(str(bin_dir))


class InputError(ValueError):
    """The request carried audio or options that cannot be transcribed."""


@dataclass(frozen=True)
class Transcript:
    text: str
    language: str
    duration: float
    segments: list  # faster_whisper.transcribe.Segment


class Transcriber:
    def __init__(self, cfg: SttConfig):
        add_cuda_dll_dirs()
        from faster_whisper import WhisperModel

        self.model = WhisperModel(cfg.model, device=cfg.device, compute_type=cfg.compute_type)
        self.gpu = threading.Lock()  # one transcription on the GPU at a time

    def transcribe(
        self,
        audio: BinaryIO,
        language: str | None = None,
        prompt: str | None = None,
        temperature: float | None = None,
    ) -> Transcript:
        import av
        from faster_whisper import decode_audio
        from faster_whisper.tokenizer import _LANGUAGE_CODES

        if language is not None and language not in _LANGUAGE_CODES:
            raise InputError(f"unsupported language code: {language!r}")
        try:
            samples = decode_audio(audio)
        except av.error.FFmpegError as e:
            raise InputError(f"could not decode audio: {e}") from None
        options = {"temperature": temperature} if temperature else {}
        with self.gpu:
            segments, info = self.model.transcribe(
                samples, language=language, initial_prompt=prompt, vad_filter=True, **options
            )
            segments = list(segments)  # decoding runs while the generator is consumed
        text = "".join(s.text for s in segments).strip()
        return Transcript(text, info.language, info.duration, segments)
