"""Speech to text with faster-whisper, loaded once and kept on the GPU."""

import logging
import os
import threading
from dataclasses import dataclass
from pathlib import Path
from typing import BinaryIO

from .config import SttConfig

log = logging.getLogger("gateway")

SAMPLE_RATE = 16000
# Whisper retries a window it is unsure of with more and more randomness. Above 0.4 it writes words nobody said.
TEMPERATURES = (0.0, 0.2, 0.4)
# The shortest real word measured 0.29 s of speech; the leftovers that Whisper filled with invented text up to 0.16 s.
MIN_ENDING_SPEECH_S = 0.2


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


def log_quality(segments: list, dropped: int) -> None:
    """Numbers that show where a bad transcript came from. Never the text."""
    if segments:
        log.info(
            "quality: %d windows, temperature up to %.1f, logprob from %.2f, compression up to %.1f, dropped %d segments",
            len({s.seek for s in segments}),
            max(s.temperature for s in segments),
            min(s.avg_logprob for s in segments),
            max(s.compression_ratio for s in segments),
            dropped,
        )


def drop_invented_ending(segments: list, samples) -> list:
    """Remove the text of the last window when nothing was said in it.

    Whisper reads long audio in windows. A pause before the speaker stops can leave a last window that holds only
    silence, and Whisper fills it with a phrase such as "Thank you."
    """
    from faster_whisper.vad import VadOptions, get_speech_timestamps

    if not segments or segments[-1].seek == 0:  # a single window, which the voice filter has already checked
        return segments
    ending = [s for s in segments if s.seek == segments[-1].seek]
    tail = samples[int(ending[0].start * SAMPLE_RATE) :]
    speech = get_speech_timestamps(tail, VadOptions(min_silence_duration_ms=100, speech_pad_ms=0))
    if sum(c["end"] - c["start"] for c in speech) >= MIN_ENDING_SPEECH_S * SAMPLE_RATE:
        return segments
    return segments[: -len(ending)]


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
        with self.gpu:
            segments, info = self.model.transcribe(
                samples,
                language=language,
                initial_prompt=prompt,
                vad_filter=True,
                # With the text so far as context, a nearly silent last window makes Whisper repeat or invent text.
                condition_on_previous_text=False,
                temperature=temperature or TEMPERATURES,
            )
            decoded = list(segments)  # decoding runs while the generator is consumed
        segments = drop_invented_ending(decoded, samples)
        log_quality(decoded, len(decoded) - len(segments))
        text = "".join(s.text for s in segments).strip()
        return Transcript(text, info.language, info.duration, segments)
