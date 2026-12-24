import io
import math
import struct
import subprocess
import wave

import av
import pytest
from fastapi.testclient import TestClient

from gateway.app import create_app
from gateway.config import Config

TOKEN = "test-token-0123456789abcdef"
SPOKEN = "Please move the design meeting to Thursday afternoon. The quick brown fox jumps over the lazy dog."


@pytest.fixture(scope="session")
def client():
    with TestClient(create_app(Config(token=TOKEN))) as c:  # loads the real model on the GPU
        yield c


@pytest.fixture(scope="session")
def auth():
    return {"Authorization": f"Bearer {TOKEN}"}


@pytest.fixture(scope="session")
def speech_wav(tmp_path_factory) -> bytes:
    """Real speech, synthesized with Windows SAPI at test setup."""
    path = tmp_path_factory.mktemp("speech") / "speech.wav"
    script = (
        "Add-Type -AssemblyName System.Speech;"
        "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer;"
        "$s.SelectVoiceByHints('NotSet', 'NotSet', 0, [Globalization.CultureInfo]'en-US');"
        f"$s.SetOutputToWaveFile('{path}');"
        f"$s.Speak('{SPOKEN}');"
        "$s.Dispose()"
    )
    subprocess.run(["powershell", "-NoProfile", "-Command", script], check=True)
    return path.read_bytes()


def tone_wav(seconds: float = 2.0, freq: float = 440.0, amplitude: float = 0.1, rate: int = 16000) -> bytes:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        frames = (int(amplitude * 32767 * math.sin(2 * math.pi * freq * i / rate)) for i in range(int(seconds * rate)))
        w.writeframes(b"".join(struct.pack("<h", f) for f in frames))
    return buf.getvalue()


# container format, codec, sample rate
ENCODINGS = {
    "ogg": ("ogg", "libopus", 48000),
    "webm": ("webm", "libopus", 48000),
    "m4a": ("mp4", "aac", 44100),
    "mp3": ("mp3", "libmp3lame", 44100),
}


def transcode(wav: bytes, ext: str) -> bytes:
    container, codec, rate = ENCODINGS[ext]
    out = io.BytesIO()
    with av.open(io.BytesIO(wav)) as src, av.open(out, "w", format=container) as dst:
        stream = dst.add_stream(codec, rate=rate)
        stream.layout = "mono"
        resampler = av.AudioResampler(format=stream.format.name, layout="mono", rate=rate)
        for frame in src.decode(audio=0):
            for resampled in resampler.resample(frame):
                for packet in stream.encode(resampled):
                    dst.mux(packet)
        for packet in stream.encode(None):
            dst.mux(packet)
    return out.getvalue()
