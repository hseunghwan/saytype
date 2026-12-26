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
LONG_SPOKEN = [
    "Please move the design meeting to Thursday afternoon.",
    "The quick brown fox jumps over the lazy dog.",
    "Mina will bring the final drawings, and Tom will book the large room.",
    "We still need a price from the printer.",
    "If they do not answer by noon, call the shop on Green Street.",
    "The kitchen tap is leaking again, so I wrote to the landlord.",
    "My train leaves at half past six, and I will read the report on the way.",
    "Remember to water the plants while I am gone.",
    "The spare key is under the blue pot next to the door.",
    "Dinner on Friday is at the small Italian place near the station.",
]


@pytest.fixture(scope="session")
def client():
    with TestClient(create_app(Config(token=TOKEN))) as c:  # loads the real model on the GPU
        yield c


@pytest.fixture(scope="session")
def auth():
    return {"Authorization": f"Bearer {TOKEN}"}


def speak(path, text: str) -> bytes:
    """Real speech, synthesized with Windows SAPI at test setup."""
    script = (
        "Add-Type -AssemblyName System.Speech;"
        "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer;"
        "$s.SelectVoiceByHints('NotSet', 'NotSet', 0, [Globalization.CultureInfo]'en-US');"
        f"$s.SetOutputToWaveFile('{path}');"
        f"$s.Speak('{text}');"
        "$s.Dispose()"
    )
    subprocess.run(["powershell", "-NoProfile", "-Command", script], check=True)
    return path.read_bytes()


@pytest.fixture(scope="session")
def speech_wav(tmp_path_factory) -> bytes:
    return speak(tmp_path_factory.mktemp("speech") / "speech.wav", SPOKEN)


@pytest.fixture(scope="session")
def long_speech_wav(tmp_path_factory) -> bytes:
    """More than a minute of dictation that ends in the middle of a sentence and then a pause."""
    with wave.open(io.BytesIO(speak(tmp_path_factory.mktemp("speech") / "long.wav", " ".join(LONG_SPOKEN)))) as w:
        rate, frames = w.getframerate(), w.readframes(w.getnframes())
        assert (w.getnchannels(), w.getsampwidth()) == (1, 2)

    def silence(seconds: float) -> bytes:
        return bytes(2 * int(seconds * rate))

    said = (frames + silence(0.8)) * 2
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(rate)
        w.writeframes(said[: -2 * int(5.0 * rate)] + silence(1.0))
    return buf.getvalue()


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
