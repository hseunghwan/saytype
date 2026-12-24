"""Drives a debug build of SayType on an emulator. Needs adb and a running emulator.

    python tools/drive.py say ko "내일 회의는 세 시에 시작해요." speech.wav
    python tools/drive.py --serial emulator-5566 feed speech.wav
    python tools/drive.py --serial emulator-5566 speak speech.wav
    python tools/drive.py --serial emulator-5566 hold "Tap to talk" --x 0.6
    python tools/drive.py --serial emulator-5566 settings appearance=Dark translationTargets='["en","ja"]'
    python tools/drive.py --serial emulator-5566 labels
"""

import argparse
import json
import os
import re
import subprocess
import sys
import time
import tomllib
import xml.etree.ElementTree as ET
from pathlib import Path

PACKAGE = "com.saytype.android"
TALK = ("Tap to talk", "눌러서 말하기")
TALK_LIVE = ("Finish talking", "말하기 끝내기")
SETTINGS = "files/datastore/settings.json"


class Device:
    def __init__(self, serial):
        sdk = os.environ.get("ANDROID_HOME") or os.path.join(os.environ["LOCALAPPDATA"], "Android", "Sdk")
        self.base = [os.path.join(sdk, "platform-tools", "adb"), "-s", serial]

    def shell(self, command):
        done = subprocess.run([*self.base, "shell", command], capture_output=True, check=False)
        return done.stdout.decode("utf-8", "replace").strip()

    def write(self, path, data):
        folder = path.rsplit("/", 1)[0]
        self.shell(f"run-as {PACKAGE} mkdir -p {folder}")
        subprocess.run([*self.base, "exec-in", f"run-as {PACKAGE} sh -c 'cat > {path}'"], input=data, check=True)
        time.sleep(0.5)
        size = self.shell(f"run-as {PACKAGE} stat -c %s {path}")
        if size != str(len(data)):
            raise SystemExit(f"{path} has {size} bytes on the device instead of {len(data)}")

    def feed(self, wav):
        self.write("files/debug/feed.wav", wav.read_bytes())

    def finish(self, wav, x, y):
        time.sleep(wav.stat().st_size / 32_000 + 0.5)
        self.shell(f"input tap {x} {y}")
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline:
            time.sleep(1)
            if any({node.get("content-desc"), node.get("text")} & set(TALK) for node in self.nodes()):
                return
        raise SystemExit("The session did not finish in 90 s")

    def restart_app(self):
        # A force-stop would make Android switch to another keyboard, so kill the process instead.
        self.shell(f"run-as {PACKAGE} sh -c 'kill -9 $(pidof {PACKAGE})'")
        time.sleep(1.5)

    def nodes(self):
        self.shell("uiautomator dump --windows /sdcard/drive.xml")
        text = self.shell("cat /sdcard/drive.xml")
        return list(ET.fromstring(text[text.index("<"):]).iter("node"))

    def center(self, label):
        labels = set(label) if isinstance(label, tuple) else {label}
        for node in self.nodes():
            if labels & {node.get("content-desc"), node.get("text")}:
                left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
                return (left + right) // 2, (top + bottom) // 2
        raise SystemExit(f"Nothing on screen is called {label!r}")


def node_top(node):
    return int(re.findall(r"-?\d+", node.get("bounds"))[1])


def read_settings(device):
    raw = device.shell(f"run-as {PACKAGE} cat {SETTINGS}")
    return json.loads(raw) if raw.startswith("{") else {}


def change_settings(device, changes):
    settings = read_settings(device)
    for path, value in changes.items():
        *parents, leaf = path.split(".")
        node = settings
        for parent in parents:
            node = node.setdefault(parent, {})
        node[leaf] = value
    device.write(SETTINGS, json.dumps(settings).encode())
    device.restart_app()


def parse_value(raw):
    try:
        return json.loads(raw)
    except json.JSONDecodeError:
        return raw


VOICES = {"ko": "Microsoft Heami Desktop", "en": "Microsoft Zira Desktop"}

SAY = """
Add-Type -AssemblyName System.Speech
$synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
$synth.SelectVoice($env:SAY_VOICE)
$format = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(16000, 'Sixteen', 'Mono')
$synth.SetOutputToWaveFile($env:SAY_WAV, $format)
$synth.Speak($env:SAY_TEXT)
$synth.Dispose()
"""


def say(language, text, wav):
    env = {**os.environ, "SAY_VOICE": VOICES[language], "SAY_TEXT": text, "SAY_WAV": str(wav.resolve())}
    subprocess.run(["powershell", "-NoProfile", "-Command", SAY], env=env, check=True)


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--serial", default=os.environ.get("ANDROID_SERIAL", "emulator-5566"))
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("settings").add_argument("pairs", nargs="+")
    commands.add_parser("token", help="type the gateway token into the focused password field, never anywhere else").add_argument(
        "config", type=Path)
    commands.add_parser("feed").add_argument("wav", type=Path, nargs="?")
    saying = commands.add_parser("say", help="render text to a 16 kHz mono WAV with a Windows voice")
    saying.add_argument("language", choices=sorted(VOICES))
    saying.add_argument("text")
    saying.add_argument("wav", type=Path)
    for name in ("tap", "where"):
        commands.add_parser(name).add_argument("label")
    commands.add_parser("speak", help="feed a WAV, tap a control, wait for the WAV to play, finish, wait for idle").add_argument("wav", type=Path)
    holding = commands.add_parser("hold", help="hold a control, slide to a fraction of the width, let go unless --keep")
    holding.add_argument("label")
    holding.add_argument("--x", type=float, required=True)
    holding.add_argument("--keep", action="store_true")
    commands.add_parser("finish").add_argument("wav", type=Path)
    commands.add_parser("fields")
    commands.add_parser("labels")
    commands.add_parser("shot").add_argument("png", type=Path)
    args = parser.parse_args()
    device = Device(args.serial)

    match args.command:
        case "token":
            password = [n for n in device.nodes() if n.get("password") == "true"]
            if not password:
                raise SystemExit("No password field on screen")
            left, top, right, bottom = map(int, re.findall(r"-?\d+", password[0].get("bounds")))
            device.shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")
            time.sleep(0.8)
            if not any(n.get("password") == "true" and n.get("focused") == "true" for n in device.nodes()):
                raise SystemExit("The password field did not take focus, so nothing was typed")
            token = tomllib.loads(args.config.read_text(encoding="utf-8"))["token"]
            device.shell("input keycombination 113 29; input keyevent DEL")
            subprocess.run([*device.base, "shell", "input", "text", token], capture_output=True, check=True)
        case "say":
            say(args.language, args.text, args.wav)
        case "settings":
            change_settings(device, {k: parse_value(v) for k, v in (pair.split("=", 1) for pair in args.pairs)})
        case "feed":
            if args.wav:
                device.feed(args.wav)
            else:
                device.shell(f"run-as {PACKAGE} rm -f files/debug/feed.wav")
        case "tap":
            x, y = device.center(args.label)
            device.shell(f"input tap {x} {y}")
        case "speak":
            device.feed(args.wav)
            x, y = device.center(TALK)
            device.shell(f"input tap {x} {y}")
            device.finish(args.wav, x, y)
        case "hold":
            x, y = device.center(args.label)
            top = min(node_top(n) for n in device.nodes() if args.label in (n.get("content-desc"), n.get("text"))) - 160
            width = int(re.search(r"(\d+)x", device.shell("wm size")).group(1))
            end = f"{int(width * args.x)} {top}"
            device.shell(f"input motionevent DOWN {x} {y}; sleep 0.6; input motionevent MOVE {end}")
            if not args.keep:
                device.shell(f"input motionevent UP {end}")
        case "finish":
            device.finish(args.wav, *device.center(TALK_LIVE))
        case "where":
            print(*device.center(args.label))
        case "fields":
            for node in device.nodes():
                if node.get("class") == "android.widget.EditText":
                    print(json.dumps(node.get("text"), ensure_ascii=False))
        case "labels":
            for node in device.nodes():
                label = node.get("content-desc") or node.get("text")
                if label:
                    print(node.get("bounds"), label)
        case "shot":
            png = subprocess.run([*device.base, "exec-out", "screencap", "-p"], capture_output=True, check=True).stdout
            args.png.write_bytes(png)


if __name__ == "__main__":
    main()
