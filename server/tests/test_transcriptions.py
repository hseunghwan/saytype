import pytest

from conftest import ENCODINGS, tone_wav, transcode

URL = "/v1/audio/transcriptions"


def post(client, auth, audio: bytes, filename="audio.wav", **form):
    return client.post(URL, headers=auth, files={"file": (filename, audio)}, data=form)


def words(text: str) -> str:
    return text.lower().replace(".", " ").replace(",", " ")


def test_tone_and_silence_return_empty_text(client, auth):
    for audio in (tone_wav(), tone_wav(amplitude=0.0)):
        r = post(client, auth, audio)
        assert r.status_code == 200
        assert r.json() == {"text": ""}


def test_speech_json(client, auth, speech_wav):
    r = post(client, auth, speech_wav, model="whisper-1")
    assert r.status_code == 200
    assert set(r.json()) == {"text"}
    text = words(r.json()["text"])
    for word in ("thursday", "fox", "lazy", "dog"):
        assert word in text


def test_speech_text_format_is_plain_text(client, auth, speech_wav):
    r = post(client, auth, speech_wav, response_format="text")
    assert r.status_code == 200
    assert r.headers["content-type"].startswith("text/plain")
    assert "thursday" in words(r.text)


def test_speech_verbose_json(client, auth, speech_wav):
    r = post(client, auth, speech_wav, response_format="verbose_json", language="en")
    body = r.json()
    assert r.status_code == 200
    assert body["language"] == "en"
    assert 3 < body["duration"] < 15
    assert "fox" in words(body["text"])
    segment = body["segments"][0]
    assert {"id", "start", "end", "text", "tokens", "avg_logprob", "no_speech_prob"} <= set(segment)
    assert segment["end"] > segment["start"]


def test_language_is_detected_when_absent(client, auth, speech_wav):
    assert post(client, auth, speech_wav, response_format="verbose_json").json()["language"] == "en"


def test_prompt_and_temperature_are_accepted(client, auth, speech_wav):
    r = post(client, auth, speech_wav, prompt="Thursday, design meeting", temperature="0.2")
    assert r.status_code == 200
    assert "thursday" in words(r.json()["text"])


@pytest.mark.parametrize("ext", sorted(ENCODINGS))
def test_compressed_formats_decode(client, auth, speech_wav, ext):
    r = post(client, auth, transcode(speech_wav, ext), filename=f"audio.{ext}")
    assert r.status_code == 200
    assert "fox" in words(r.json()["text"])


@pytest.mark.parametrize(
    "audio,form",
    [
        (b"this is not audio" * 100, {}),
        (b"", {}),
        (None, {"language": "xx"}),
        (None, {"response_format": "srt"}),
    ],
)
def test_bad_input_is_a_400_in_openai_error_shape(client, auth, audio, form):
    r = post(client, auth, tone_wav() if audio is None else audio, **form)
    assert r.status_code == 400
    assert r.json()["error"]["type"] == "invalid_request_error"
