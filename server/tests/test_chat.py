import json

URL = "/v1/chat/completions"
MESSAGES = [
    {"role": "system", "content": "Fix capitalization and punctuation. Reply with the corrected text only."},
    {"role": "user", "content": "see you on thursday at the office"},
]


def test_non_stream_shape(client, auth):
    r = client.post(URL, headers=auth, json={"model": "gpt-4o-mini", "messages": MESSAGES, "temperature": 0.2, "max_tokens": 50})
    assert r.status_code == 200
    body = r.json()
    assert body["object"] == "chat.completion"
    assert body["id"].startswith("chatcmpl-")
    choice = body["choices"][0]
    assert choice["finish_reason"] == "stop"
    assert choice["message"]["role"] == "assistant"
    assert "Thursday" in choice["message"]["content"]


def test_content_parts_and_multi_turn_are_accepted(client, auth):
    messages = [
        {"role": "developer", "content": [{"type": "text", "text": "Answer with one word."}]},
        {"role": "user", "content": "Name a color."},
        {"role": "assistant", "content": "Blue."},
        {"role": "user", "content": [{"type": "text", "text": "Now name a different color."}]},
    ]
    r = client.post(URL, headers=auth, json={"messages": messages})
    assert r.status_code == 200
    assert r.json()["choices"][0]["message"]["content"].strip()


def test_stream_shape(client, auth):
    with client.stream("POST", URL, headers=auth, json={"messages": MESSAGES, "stream": True}) as r:
        assert r.status_code == 200
        assert r.headers["content-type"].startswith("text/event-stream")
        lines = [line for line in r.iter_lines() if line]
    assert all(line.startswith("data: ") for line in lines)
    assert lines[-1] == "data: [DONE]"
    chunks = [json.loads(line.removeprefix("data: ")) for line in lines[:-1]]
    assert {c["object"] for c in chunks} == {"chat.completion.chunk"}
    assert len({c["id"] for c in chunks}) == 1
    assert chunks[0]["choices"][0]["delta"]["role"] == "assistant"
    assert chunks[-1]["choices"][0] == {"index": 0, "delta": {}, "finish_reason": "stop"}
    text = "".join(c["choices"][0]["delta"].get("content", "") for c in chunks)
    assert "Thursday" in text


def test_invalid_requests_are_400(client, auth):
    for body in ({"messages": []}, {"messages": [{"role": "tool", "content": "x"}]}, {}):
        r = client.post(URL, headers=auth, json=body)
        assert r.status_code == 400
        assert r.json()["error"]["type"] == "invalid_request_error"
